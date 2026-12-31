# KK Go — 为内置 Node 运行时添加本机防火墙放行规则（按用途拆分，最小权限）
#
# 背景（已用对照实验证实）：
#   内置 runtime\node.exe 监听的 127.0.0.1 端口在部分机器上会被本机防火墙/安全软件
#   静默丢包 —— 服务端已经在跑并打印了带 token 的访问地址，但界面永远加载不出来，
#   用户看到的现象是"装上了却打不开"。
#   拦截是按【程序路径】生效的：给同一个 exe 路径加一条 Inbound-Allow 规则后，
#   连接立刻恢复（0.01s）；而把它改名成别的文件名照样被拦。
#
# 规则设计（不再对任意来源/任意网络配置放行）：
#   1) 本机回环规则：仅允许 127.0.0.1 / ::1 访问，全部网络配置文件生效；
#   2) 局域网手机访问规则：仅允许本地子网访问，且只在专用/域网络生效（公共 Wi-Fi 不放行）。
#   旧版宽泛的「KK Go 内置运行时」规则（Profile Any + 任意来源）会在升级时移除。
#
# 本脚本由安装器在安装末尾调用（一次 UAC），也可由用户或桌面端自动修复时运行。
#
# 退出码：0 成功 / 2 找不到 node.exe / 3 用户取消 UAC 或提权失败

$ErrorActionPreference = 'Stop'

$legacyName = 'KK Go 内置运行时'
$loopbackName = 'KK Go 内置运行时（本机回环）'
$lanName = 'KK Go 内置运行时（局域网手机访问）'
$appRoot = Split-Path -Parent $PSScriptRoot
$nodeExe = Join-Path $appRoot 'runtime\node.exe'

if (-not (Test-Path -LiteralPath $nodeExe)) {
    Write-Host "kkgo: 内置 node.exe 不存在: $nodeExe"
    exit 2
}

function Test-RuleExists {
    param([string]$Program, [string]$Name)
    $want = $Program.TrimEnd('\')
    try {
        foreach ($r in Get-NetFirewallRule -DisplayName $Name -ErrorAction SilentlyContinue) {
            if ($r.Enabled -ne 'True' -or $r.Action -ne 'Allow') { continue }
            $app = $r | Get-NetFirewallApplicationFilter -ErrorAction SilentlyContinue
            if ($app -and $app.Program -and
                $app.Program.TrimEnd('\').Equals($want, [System.StringComparison]::OrdinalIgnoreCase)) {
                return $true
            }
        }
    } catch { }
    return $false
}

if ((Test-RuleExists -Program $nodeExe -Name $loopbackName) -and
    (Test-RuleExists -Program $nodeExe -Name $lanName)) {
    # 已存在拆分后的规则：顺手清掉可能残留的旧宽泛规则
    try { Get-NetFirewallRule -DisplayName $legacyName -ErrorAction SilentlyContinue | Remove-NetFirewallRule -ErrorAction SilentlyContinue } catch { }
    Write-Host "kkgo: 放行规则已存在，跳过"
    exit 0
}

$inner = @"
`$ErrorActionPreference = 'Stop'
Get-NetFirewallRule -DisplayName '$legacyName' -ErrorAction SilentlyContinue | Remove-NetFirewallRule -ErrorAction SilentlyContinue
Get-NetFirewallRule -DisplayName '$loopbackName' -ErrorAction SilentlyContinue | Remove-NetFirewallRule -ErrorAction SilentlyContinue
Get-NetFirewallRule -DisplayName '$lanName' -ErrorAction SilentlyContinue | Remove-NetFirewallRule -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName '$loopbackName' -Direction Inbound -Program '$nodeExe' -Action Allow -Profile Any -RemoteAddress '127.0.0.1','::1' | Out-Null
New-NetFirewallRule -DisplayName '$lanName' -Direction Inbound -Program '$nodeExe' -Action Allow -Profile Private,Domain -RemoteAddress LocalSubnet | Out-Null
"@

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)

if ($isAdmin) {
    Invoke-Expression $inner
    Write-Host "kkgo: 已添加分场景放行规则（回环 + 专用网络本地子网）"
    exit 0
}

# 需要提权：把真正的加规则动作写进临时脚本，再用 runas 动词拉起，
# 避免 Start-Process -Command 的多层引号在带空格的路径上被解析坏。
$tmp = Join-Path $env:TEMP ('kkgo-fw-' + [guid]::NewGuid().ToString('N') + '.ps1')
try {
    Set-Content -LiteralPath $tmp -Value $inner -Encoding UTF8
    $proc = Start-Process -FilePath 'powershell.exe' -Verb RunAs -WindowStyle Hidden -PassThru `
        -ArgumentList @('-NoProfile', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-File', $tmp)
    # 必须给提权一个上限：UAC 弹窗没人点时，Start-Process -Wait 会一直挂着，
    # 而安装器那边的 [Run] 是 waituntilterminated —— 会把整个安装流程无限期卡住。
    Wait-Process -Id $proc.Id -Timeout 180 -ErrorAction Stop
} catch {
    Write-Host "kkgo: 提权失败、用户取消或等待 UAC 超时: $($_.Exception.Message)"
    Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue
    exit 3
}
Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue

if ((Test-RuleExists -Program $nodeExe -Name $loopbackName) -and
    (Test-RuleExists -Program $nodeExe -Name $lanName)) {
    Write-Host "kkgo: 放行规则已添加"
    exit 0
}
Write-Host "kkgo: 提权后仍未检测到完整规则"
exit 3
