# KK Go 代码签名脚本（自签证书，默认流程无需参数）
# 用法（build.ps1 在打包前后自动调用）:
#   powershell -NoProfile -ExecutionPolicy Bypass -File sign.ps1
# 可选参数（直接命令行调试用）:
#   -Targets "C:\path\a.exe","C:\path\b.exe"   只签指定文件
#   -CertFile "C:\path\cert.pfx" -CertPassword "..."  使用商业/自带 PFX 证书
# 说明：
#   * 默认在当前用户证书库 (Cert:\CurrentUser\My) 查找或创建 CN=KK Go Code Signing 的代码签名证书；
#   * 把公钥证书导入 CurrentUser\Root（用 certutil，无弹窗），让本机 SmartScreen/Authenticode 校验识别；
#   * 用 Set-AuthenticodeSignature (SHA256) 签名；时间戳服务器不可达时回退为不带时间戳签名（仍有效，仅签名长期有效性受限）；
#   * 失败以非零退出码结束；build.ps1 对签名失败按非致命处理。

param(
    [string]$CertFile = "",
    [string]$CertPassword = "",
    [string[]]$Targets = @()
)

$ErrorActionPreference = "Stop"
$ROOT = Split-Path -Parent $MyInvocation.MyCommand.Path
$SUBJECT = "CN=KK Go Code Signing"
$signLog = Join-Path $ROOT "sign.log"
function Write-SignLog([string]$msg) {
    try { Add-Content -Path $signLog -Value ("[" + (Get-Date -Format "HH:mm:ss") + "] " + $msg) -Encoding UTF8 } catch { }
}

function Fail([string]$msg) {
    Write-SignLog "FAIL: $msg"
    Write-Host "    [sign] ERROR: $msg" -ForegroundColor Red
    exit 1
}
Write-SignLog "start args targets=$($Targets.Count) certfile=$CertFile ps=$($PSVersionTable.PSEdition)"
# Windows PowerShell 5.1 在父进程（pwsh 7）继承的 PSModulePath 下可能从 PowerShell 7 目录加载 Security 模块而失败；
# 显式把系统自带 WindowsPowerShell 模块目录放到最前面并导入。
if ($PSVersionTable.PSEdition -eq 'Desktop') {
    $winpsMods = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\Modules'
    $env:PSModulePath = $winpsMods + ';' + (Join-Path $env:ProgramFiles 'WindowsPowerShell\Modules') + ';' + (Join-Path $env:ProgramFiles 'PowerShell\Modules')
    try { Import-Module (Join-Path $winpsMods 'Microsoft.PowerShell.Security\Microsoft.PowerShell.Security.psd1') -Force -ErrorAction Stop; Write-SignLog 'security module imported' }
    catch { Write-SignLog "import security failed: $($_.Exception.Message)" }
}

if (-not $Targets -or $Targets.Count -eq 0) {
    $list = @()
    $appExe = Join-Path $ROOT "app\KK Go.exe"
    if (Test-Path $appExe) { $list += $appExe }
    $distDir = Join-Path $ROOT "dist"
    if (Test-Path $distDir) {
        Get-ChildItem $distDir -Filter *.exe -File | ForEach-Object { $list += $_.FullName }
    }
    $Targets = $list
}
if (-not $Targets -or $Targets.Count -eq 0) {
    Write-Host "    [sign] no targets to sign (skip)" -ForegroundColor DarkGray
    exit 0
}

# ---------- 1. 取得代码签名证书 ----------
$cert = $null
$tempPfx = $null
if ($CertFile) {
    if (-not (Test-Path $CertFile)) { Fail "CertFile not found: $CertFile" }
    $flags = [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]"Exportable,PersistKeySet"
    if ($CertPassword) {
        $cert = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($CertFile, $CertPassword, $flags)
    } else {
        $cert = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2($CertFile, "", $flags)
    }
    Write-Host "    [sign] using PFX certificate: $($cert.Subject)" -ForegroundColor DarkGray
} else {
    try {
        # 用 .NET X509Store 直接读证书库，避免子进程（Windows PowerShell 5.1）里 Cert: 驱动器/provider 未加载导致失败
        $store = New-Object System.Security.Cryptography.X509Certificates.X509Store("My", "CurrentUser")
        $store.Open([System.Security.Cryptography.X509Certificates.OpenFlags]::ReadOnly)
        try {
            $cert = $store.Certificates |
                Where-Object { $_.Subject -eq $SUBJECT -and $_.HasPrivateKey -and ($_.EnhancedKeyUsageList | Where-Object { $_.ObjectId -eq "1.3.6.1.5.5.7.3.3" }) } |
                Sort-Object NotAfter -Descending | Select-Object -First 1
        } finally { $store.Close() }
    } catch { $cert = $null }
    if (-not $cert) {
        Write-Host "    [sign] creating self-signed code signing certificate ($SUBJECT)..." -ForegroundColor DarkGray
        try {
            $cert = New-SelfSignedCertificate -Type CodeSigningCert -Subject $SUBJECT `
                -CertStoreLocation "Cert:\CurrentUser\My" -KeyExportPolicy Exportable `
                -KeyUsage DigitalSignature -KeySpec Signature -NotAfter (Get-Date).AddYears(3)
        } catch { Fail "New-SelfSignedCertificate failed: $($_.Exception.Message)" }
    }
    if (-not $cert) { Fail "no code signing certificate available" }
    # 把公钥证书加入当前用户受信任根（certutil 无弹窗）；已存在时返回非零但无影响
    try {
        $cerPath = Join-Path $env:TEMP ("kkgo-codesign-" + [Guid]::NewGuid().ToString("N") + ".cer")
        Export-Certificate -Cert $cert -FilePath $cerPath -Type CERT | Out-Null
        $certutilOut = & certutil.exe -user -addstore Root $cerPath 2>&1
        Remove-Item $cerPath -Force -ErrorAction SilentlyContinue
        if ($LASTEXITCODE -ne 0) {
            Write-Host "    [sign] certutil trust import returned $LASTEXITCODE (continuing)" -ForegroundColor DarkGray
        }
    } catch {
        Write-Host "    [sign] WARN: cannot add cert to CurrentUser\Root: $($_.Exception.Message)" -ForegroundColor Yellow
    }
}

# ---------- 2. 逐个文件签名 ----------
$okCount = 0
foreach ($t in $Targets) {
    if (-not (Test-Path $t)) { Write-Host "    [sign] SKIP (missing): $t" -ForegroundColor Yellow; continue }
    try {
        $sig = Set-AuthenticodeSignature -FilePath $t -Certificate $cert -HashAlgorithm SHA256 -TimestampServer "http://timestamp.digicert.com"
        if ($sig.Status -ne "Valid") {
            # 时间戳服务器不可达或策略问题：退回到无时间戳签名（仍是有效的 Authenticode 签名）
            $sig = Set-AuthenticodeSignature -FilePath $t -Certificate $cert -HashAlgorithm SHA256
        }
        if ($sig.Status -ne "Valid") {
            Write-SignLog ("not valid: " + [IO.Path]::GetFileName($t) + " status=" + $sig.Status + " msg=" + $sig.StatusMessage)
        Write-Host "    [sign] WARN: $([IO.Path]::GetFileName($t)) status=$($sig.Status) $($sig.StatusMessage)" -ForegroundColor Yellow
        } else {
            $okCount++
            Write-Host "    [sign] signed: $([IO.Path]::GetFileName($t)) (SHA256, $($sig.SignerCertificate.Subject))" -ForegroundColor DarkGray
        }
    } catch {
        Write-SignLog ("exception: " + [IO.Path]::GetFileName($t) + " " + $_.Exception.Message)
        Write-Host "    [sign] WARN: sign $([IO.Path]::GetFileName($t)) failed: $($_.Exception.Message)" -ForegroundColor Yellow
    }
}
if ($okCount -eq 0) { Fail "no file was signed" }
Write-SignLog "done ok=$okCount total=$($Targets.Count)"; Write-Host "    [sign] done ($okCount file(s))" -ForegroundColor DarkGray
exit 0