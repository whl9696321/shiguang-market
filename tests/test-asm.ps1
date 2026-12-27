# 拾光集市 · 汇编校验程序（asm/verify.exe）命令行用例测试（PowerShell 7）
# 从项目根目录运行：
#   pwsh -ExecutionPolicy Bypass -File tests/test-asm.ps1

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$ErrorActionPreference = 'Stop'

$root = Split-Path $PSScriptRoot -Parent
$exe = Join-Path $root 'asm/verify.exe'

$script:pass = 0
$script:fail = 0
$script:failures = @()

function Check-Result([string]$Name, [bool]$Cond, [string]$Detail = '') {
    if ($Cond) {
        $script:pass++
        Write-Host "PASS  $Name"
    } else {
        $script:fail++
        $script:failures += $Name
        Write-Host "FAIL  $Name$(if ($Detail) { "  —— $Detail" })"
    }
}

function Invoke-Verify([string[]]$ArgList) {
    $raw = & $exe @ArgList 2>&1
    $code = $LASTEXITCODE
    $text = ($raw | Out-String).Trim()
    $json = $null
    try { $json = $text | ConvertFrom-Json } catch { $json = $null }
    return [pscustomobject]@{ Code = $code; Text = $text; Json = $json }
}

if (-not (Test-Path $exe)) {
    Write-Host "SKIP  汇编校验程序不存在：$exe（请先运行 asm/build.ps1 编译）"
    exit 0
}

# 1) 价格 199.00 元 → 19900 分 → 校验码 SG-7869
$r1 = Invoke-Verify @('19900')
Check-Result '19900 分返回 code=SG-7869' ($r1.Json -and $r1.Json.code -eq 'SG-7869') "stdout=$($r1.Text)"

# 2) 信用分：completed=3, cancelled=1, listed=5 → 117
$r2 = Invoke-Verify @('--credit', '3', '1', '5')
Check-Result '--credit 3 1 5 → 117' ($r2.Json -and $r2.Json.credit -eq 117) "stdout=$($r2.Text)"

# 3) 信用分：0 成交、100 取消、0 在售 → 0（下限钳制）
$r3 = Invoke-Verify @('--credit', '0', '100', '0')
Check-Result '--credit 0 100 0 → 0' ($r3.Json -and $r3.Json.credit -eq 0) "stdout=$($r3.Text)"

# 4) 信用分：100 成交、0 取消、100 在售 → 150（上限钳制）
$r4 = Invoke-Verify @('--credit', '100', '0', '100')
Check-Result '--credit 100 0 100 → 150' ($r4.Json -and $r4.Json.credit -eq 150) "stdout=$($r4.Text)"

# 5) 无参数：打印用法 JSON，退出码 0，不因错误中断
$r5 = Invoke-Verify @()
Check-Result '无参数输出用法 JSON 且退出码 0' ($r5.Code -eq 0 -and $r5.Json -and $r5.Json.usage) "stdout=$($r5.Text)"

# 6) 非法/缺参：记录但不中断脚本（按当前实现预期退出码 0 或非 0 均视为可容错）
$r6 = Invoke-Verify @('--credit', '1', '2')
Write-Host "INFO  缺参调用退出码=$($r6.Code)，输出=$($r6.Text)"

Write-Host ""
Write-Host "[test-asm] 合计 PASS=$($script:pass)  FAIL=$($script:fail)"
if ($script:fail -gt 0) {
    Write-Host "失败用例：$($script:failures -join '；')"
    exit 1
}
exit 0
