# KK Go Mobile - offline APK build script (no Gradle / no network required).
# Requires: JDK 17, Android SDK build-tools 34+, platform android-34.
# v2.3.0: 内置应用自更新：启动静默/手动检查 GitHub Release（API + releases.atom 双通道回退），
#         从 APK 资产名解析手机版版本，显示更新说明，DownloadManager 下载 + SHA-256 校验 + 调起系统安装器，
#         支持后台下载恢复/断点续传式进度、安装权限引导；v2.2.0: 参考 dsh-Go 强化安卓本机运行时。
param(
    [string]$Version = '2.6.0',
    [int]$VersionCode = 12
)
$ErrorActionPreference = 'Stop'
$mobileDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$proj = Join-Path $mobileDir 'android'
$out = Join-Path $proj 'build-manual'
$dist = Join-Path $mobileDir 'dist'

function Find-Sdk {
    foreach ($p in @($env:KKGO_ANDROID_SDK, 'D:\android-toolchain\sdk', 'D:\android-sdk', "$env:LOCALAPPDATA\Android\Sdk")) {
        if ($p -and (Test-Path (Join-Path $p 'platforms\android-34\android.jar'))) { return $p }
    }
    throw 'Android SDK (platform android-34) not found. Set KKGO_ANDROID_SDK.'
}
function Find-Jdk {
    foreach ($p in @($env:JAVA_HOME, 'D:\android-toolchain\jdk17\jdk-17.0.21.1+2', 'D:\android-sdk\jdk\jdk-17.0.21.1+2')) {
        if ($p -and (Test-Path (Join-Path $p 'bin\javac.exe'))) { return $p }
    }
    throw 'JDK 17 not found. Set JAVA_HOME.'
}

$sdk = Find-Sdk
$jdk = Find-Jdk
$env:JAVA_HOME = $jdk
$androidJar = Join-Path $sdk 'platforms\android-34\android.jar'
$btDir = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory | Sort-Object Name -Descending |
    Where-Object { Test-Path (Join-Path $_.FullName 'aapt2.exe') } | Select-Object -First 1
if (-not $btDir) { throw 'Android build-tools not found' }
$bt = $btDir.FullName

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$out\gen", "$out\classes", "$out\dex", "$out\libstage\lib\arm64-v8a" | Out-Null

$mainDir = Join-Path $proj 'app\src\main'
$resDir = Join-Path $mainDir 'res'
$manifest = Join-Path $mainDir 'AndroidManifest.xml'
$javaDir = Join-Path $mainDir 'java\com\schvinkk\kkgo\mobile'
$assetsDir = Join-Path $mainDir 'assets'
$jniDir = Join-Path $mainDir 'jniLibs\arm64-v8a'

& (Join-Path $bt 'aapt2.exe') compile --dir $resDir -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

$linkArgs = @('link', '-I', $androidJar, '--manifest', $manifest, '--java', "$out\gen",
    '-o', "$out\base.apk", "$out\res.zip", '--min-sdk-version', '29', '--target-sdk-version', '34',
    '--version-code', "$VersionCode", '--version-name', $Version, '--auto-add-overlay')
if (Test-Path $assetsDir) {
    $linkArgs += @('-A', $assetsDir, '-0', 'bin', '-0', 'crt')
    Write-Host 'Bundling local engine assets (offline-rootfs.bin + dsh-runtime.bin)...'
}
& (Join-Path $bt 'aapt2.exe') @linkArgs
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

$javaFiles = @(Get-ChildItem $javaDir -Filter *.java | ForEach-Object { $_.FullName })
# 本地依赖 jar（Shizuku 官方 api/provider/aidl/shared）：同时参与 javac 与 d8。
$libJars = @()
$libsDir = Join-Path $proj 'libs'
if (Test-Path $libsDir) {
    $libJars = @(Get-ChildItem $libsDir -Filter *.jar | Sort-Object Name | ForEach-Object { $_.FullName })
}
$javacCp = (@($androidJar) + $libJars) -join ';'
Write-Host ("Bundling local jars: " + ($libJars.Count))
& (Join-Path $jdk 'bin\javac.exe') -encoding UTF-8 -source 8 -target 8 -Xlint:-options `
    -classpath $javacCp -d "$out\classes" `
    "$out\gen\com\schvinkk\kkgo\mobile\R.java" @javaFiles
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

$classFiles = @(Get-ChildItem "$out\classes\com\schvinkk\kkgo\mobile" -Filter *.class | ForEach-Object { $_.FullName })
$dexInputs = $classFiles + $libJars
& (Join-Path $bt 'd8.bat') --lib $androidJar --min-api 29 --output "$out\dex" @dexInputs
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Copy-Item "$out\base.apk" "$out\unsigned.apk" -Force
$needEntries = @()
$needEntries += @{ Path = (Join-Path "$out\dex" 'classes.dex'); Name = 'classes.dex' }
if (Test-Path $jniDir) {
    Get-ChildItem $jniDir -Filter *.so | ForEach-Object {
        $needEntries += @{ Path = $_.FullName; Name = ('lib/arm64-v8a/' + $_.Name) }
    }
}
$zip = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    foreach ($e in $needEntries) {
        $existing = $zip.GetEntry($e.Name)
        if ($existing) { $existing.Delete() }
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $e.Path, $e.Name, [System.IO.Compression.CompressionLevel]::Optimal)
    }
} finally {
    $zip.Dispose()
}

& (Join-Path $bt 'zipalign.exe') -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

$ks = Join-Path $proj 'keystore.properties'
if (-not (Test-Path $ks)) { throw 'keystore.properties not found' }
$kv = @{}
Get-Content $ks | ForEach-Object {
    if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)\s*$') { $kv[$Matches[1]] = $Matches[2] }
}
$ksPath = Join-Path $proj $kv['storeFile']
$apkName = "KKGo-Mobile-$Version.apk"
if (-not (Test-Path $dist)) { New-Item -ItemType Directory -Path $dist | Out-Null }
$apkOut = Join-Path $dist $apkName
& (Join-Path $bt 'apksigner.bat') sign --ks $ksPath --ks-key-alias $kv['keyAlias'] `
    --ks-pass ("pass:" + $kv['storePassword']) --key-pass ("pass:" + $kv['keyPassword']) `
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
    --out $apkOut "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }
& (Join-Path $bt 'apksigner.bat') verify --verbose --print-certs $apkOut
if ($LASTEXITCODE -ne 0) { throw 'apksigner verify failed' }

$hash = (Get-FileHash $apkOut -Algorithm SHA256).Hash.ToLower()
Set-Content -Path ($apkOut + '.sha256') -Value "$hash  $apkName" -Encoding ASCII
Write-Host "BUILT $apkOut"
Write-Host "SHA256 $hash"
