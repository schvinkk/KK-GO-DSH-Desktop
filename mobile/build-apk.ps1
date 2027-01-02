# KK Go Mobile - offline APK build script (no Gradle / no network required).
# Requires: JDK 17, Android SDK build-tools 34+, platform android-34.
# v2.3.0: 内置应用自更新：启动静默/手动检查 GitHub Release（API + releases.atom 双通道回退），
#         从 APK 资产名解析手机版版本，显示更新说明，DownloadManager 下载 + SHA-256 校验 + 调起系统安装器，
#         支持后台下载恢复/断点续传式进度、安装权限引导；v2.2.0: 参考 dsh-Go 强化安卓本机运行时。
param(
    [string]$Version = '2.12.0',
    [int]$VersionCode = 18,
    [string]$ReleaseTag = 'v3.20.0',
    [switch]$BundleRuntime,
    [switch]$Offline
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
New-Item -ItemType Directory -Force -Path "$out\gen", "$out\classes", "$out\dex", "$out\libstage\lib\arm64-v8a", "$out\assets" | Out-Null

$mainDir = Join-Path $proj 'app\src\main'
$resDir = Join-Path $mainDir 'res'
$manifest = Join-Path $mainDir 'AndroidManifest.xml'
$javaDir = Join-Path $mainDir 'java\com\schvinkk\kkgo\mobile'
$assetsDir = Join-Path $mainDir 'assets'
$jniDir = Join-Path $mainDir 'jniLibs\arm64-v8a'

# 2.9.0 轻量 APK：offline-rootfs.bin / dsh-runtime.bin 不再打进 APK，单独作为 Release 资产按需下载，
# APK 从约 526MB 降到约 35MB；只有 -BundleRuntime 时才保留旧的全量离线打包方式。
$bigAssets = @('offline-rootfs.bin', 'offline-rootfs-slim.bin', 'dsh-runtime.bin')
if (-not (Test-Path $dist)) { New-Item -ItemType Directory -Path $dist | Out-Null }
$rootfsFullSrc = Join-Path $assetsDir 'offline-rootfs.bin'
$rootfsSlimSrc = Join-Path $assetsDir 'offline-rootfs-slim.bin'
# 轻量包使用瘦身 rootfs（移除与独立内核重复的 Node/DSH/node_modules/头文件，压缩包约 304MB → 124MB，
# 解压条目从 7.6 万降到 1.1 万，首装更快更省空间）；旧全量离线打包仍用完整 rootfs。
$rootfsSrc = if (-not $BundleRuntime -and (Test-Path $rootfsSlimSrc)) { $rootfsSlimSrc } else { $rootfsFullSrc }
$runtimeSrc = Join-Path $assetsDir 'dsh-runtime.bin'
$cfg = Get-Content -LiteralPath (Join-Path (Split-Path -Parent $mobileDir) 'build.config.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$dshVer = if ($cfg.dshVer) { [string]$cfg.dshVer } else { '0.2.2-rc.5' }
$nodeVer = if ($cfg.nodeVer) { [string]$cfg.nodeVer } else { 'v24.22.1' }
$kernelId = "dsh-$dshVer-node-$nodeVer"
$rootfsName = 'kkgo-rootfs-arm64.tar.gz'
$runtimeName = "kkgo-runtime-$kernelId.tar.gz"

function Ensure-PayloadCopy([string]$src, [string]$dst) {
    if (-not (Test-Path -LiteralPath $src)) { return }
    $needs = $true
    if (Test-Path -LiteralPath $dst) {
        if ((Get-Item -LiteralPath $dst).Length -eq (Get-Item -LiteralPath $src).Length) { $needs = $false }
    }
    if ($needs) {
        try { New-Item -ItemType HardLink -Path $dst -Target $src -Force | Out-Null }
        catch { Copy-Item -LiteralPath $src -Destination $dst -Force }
    }
}

if (-not $BundleRuntime) {
    foreach ($f in Get-ChildItem -LiteralPath $assetsDir -File) {
        if ($bigAssets -contains $f.Name) { continue }
        Copy-Item -LiteralPath $f.FullName -Destination (Join-Path "$out\assets" $f.Name) -Force
    }
    if ((Test-Path $rootfsSrc) -and (Test-Path $runtimeSrc)) {
        $rootfsDst = Join-Path $dist $rootfsName
        $runtimeDst = Join-Path $dist $runtimeName
        if (Test-Path -LiteralPath $rootfsDst) { Remove-Item -LiteralPath $rootfsDst -Force }
        if (Test-Path -LiteralPath ($rootfsDst + '.sha256')) { Remove-Item -LiteralPath ($rootfsDst + '.sha256') -Force }
        Ensure-PayloadCopy $rootfsSrc $rootfsDst
        Ensure-PayloadCopy $runtimeSrc $runtimeDst
        $rHash = (Get-FileHash -LiteralPath $rootfsSrc -Algorithm SHA256).Hash.ToLower()
        $kHash = (Get-FileHash -LiteralPath $runtimeSrc -Algorithm SHA256).Hash.ToLower()
        $rSize = [long](Get-Item -LiteralPath $rootfsSrc).Length
        $kSize = [long](Get-Item -LiteralPath $runtimeSrc).Length
        $baseUrl = "https://github.com/schvinkk/KK-GO-DSH-Desktop/releases/download/$ReleaseTag"
        $bundle = [ordered]@{
            schema = 1
            release = $ReleaseTag
            rootfs = [ordered]@{
                id = 'rootfs-ubuntu2404-v5'
                name = '基础系统 Ubuntu 24.04 arm64'
                fileName = $rootfsName
                sha256 = $rHash
                size = $rSize
                url = "$baseUrl/$rootfsName"
            }
            kernels = @(
                [ordered]@{
                    id = $kernelId
                    name = "DSH $dshVer / Node $nodeVer"
                    dshVersion = $dshVer
                    nodeVersion = $nodeVer
                    fileName = $runtimeName
                    sha256 = $kHash
                    size = $kSize
                    url = "$baseUrl/$runtimeName"
                    published = '2027-01-01'
                    notes = 'DSH 与桌面端内核同步；Web 界面强制浅色主题；dsha 兼容模块；独立内核目录，支持切换与回退。'
                }
            )
        }
        $json = $bundle | ConvertTo-Json -Depth 6
        [IO.File]::WriteAllText((Join-Path "$out\assets" 'runtime-bundle.json'), $json, (New-Object System.Text.UTF8Encoding($false)))
        Set-Content -LiteralPath ($rootfsDst + '.sha256') -Value "$rHash  $rootfsName" -Encoding ASCII
        Set-Content -LiteralPath ($runtimeDst + '.sha256') -Value "$kHash  $runtimeName" -Encoding ASCII
        Write-Host "LIGHTWEIGHT APK: excluding 490MB engine payload; independent assets staged in dist:"
        Write-Host "  rootfs  $rootfsName  $rSize B  SHA256 $rHash"
        Write-Host "  kernel  $runtimeName  $kSize B  SHA256 $kHash"
        if ($Offline) {
            # 完整离线版：把瘦身 rootfs 与内核 tar.gz 放进 APK assets（以 -0 存储，不再二次压缩）
            $offRootDst = Join-Path "$out\assets" $rootfsName
            $offRunDst = Join-Path "$out\assets" $runtimeName
            Ensure-PayloadCopy $rootfsDst $offRootDst
            Ensure-PayloadCopy $runtimeDst $offRunDst
            if ((Get-Item -LiteralPath $offRootDst).Length -ne $rSize -or (Get-Item -LiteralPath $offRunDst).Length -ne $kSize) {
                throw 'offline payload copy size mismatch'
            }
            Write-Host "OFFLINE APK: bundling $rootfsName ($rSize B) + $runtimeName ($kSize B) inside APK assets; first launch extracts locally with zero network."
        }
    } else {
        Write-Warning 'offline-rootfs.bin or dsh-runtime.bin not found in assets; runtime-bundle.json NOT generated'
    }
}

& (Join-Path $bt 'aapt2.exe') compile --dir $resDir -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

$stageAssets = if ($BundleRuntime) { $assetsDir } else { "$out\assets" }
$linkArgs = @('link', '-I', $androidJar, '--manifest', $manifest, '--java', "$out\gen",
    '-o', "$out\base.apk", "$out\res.zip", '--min-sdk-version', '29', '--target-sdk-version', '34',
    '--version-code', "$VersionCode", '--version-name', $Version, '--auto-add-overlay')
if (Test-Path $stageAssets) {
    $linkArgs += @('-A', $stageAssets, '-0', 'bin', '-0', 'crt', '-0', 'gz')
    if ($Offline) { Write-Host 'Bundling OFFLINE assets (theme + inject + rootfs tar.gz + kernel tar.gz)...' }
    elseif ($BundleRuntime) { Write-Host 'Bundling full engine assets (legacy offline mode)...' }
    else { Write-Host 'Bundling lightweight assets (mobile-inject.js, theme, python/pnpm helper)...' }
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
# 命名约定（手机端自更新只识别 KKGo-Mobile-<版本>.apk）：
#   -Offline 完整离线版（推荐，首装免下载）→ KKGo-Mobile-<版本>.apk
#   默认轻量在线版                       → KKGo-Mobile-<版本>-Lite.apk
#   旧版 -BundleRuntime                   → KKGo-Mobile-<版本>-Legacy.apk
if ($Offline) { $apkName = "KKGo-Mobile-$Version.apk" }
elseif ($BundleRuntime) { $apkName = "KKGo-Mobile-$Version-Legacy.apk" }
else { $apkName = "KKGo-Mobile-$Version-Lite.apk" }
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
