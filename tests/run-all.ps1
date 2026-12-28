# 拾光集市 · 一键全链路 QA 测试（PowerShell 7）
#
# 流程：
#   1. 准备临时库 .run/test/qa.db 与临时上传目录 .run/test/qa-uploads（不碰 backend/data/market.db）
#   2. 编译 Java 主后端（backend/src/com/shiguang/*.java → .run/test/java-main-out）与 Java 统计服务
#   3. 启动 Java 主后端(3199) / Python(8199) / Java 统计服务(8299)，日志写入 .run/test/qa-*.log
#      主后端以 -Dsg.paymentTtl=2 启动：支付二维码 TTL 2 秒，供 test-payment.mjs 覆盖过期流程
#   4. 依次运行 smoke-api.mjs、test-payment.mjs、test-py.py、test-asm.ps1，汇总退出码
#   5. finally 强杀所有启动的子进程，确认 3199/8199/8299 无监听；任何步骤失败退出码 1
#
# 从项目根目录运行：
#   pwsh -ExecutionPolicy Bypass -File tests/run-all.ps1

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$ErrorActionPreference = 'Stop'

$root = Split-Path $PSScriptRoot -Parent
$testDir = Join-Path $root '.run/test'
New-Item -ItemType Directory -Force $testDir | Out-Null

$qaDb = Join-Path $testDir 'qa.db'
$qaUploads = Join-Path $testDir 'qa-uploads'
$javaMainOut = Join-Path $testDir 'java-main-out'
$javaStatsOut = Join-Path $testDir 'java-out-qa'
$pidFile = Join-Path $testDir 'qa.pids'

$logBackend = Join-Path $testDir 'qa-backend.log'
$logBackendErr = Join-Path $testDir 'qa-backend.err.log'
$logPy = Join-Path $testDir 'qa-python.log'
$logPyErr = Join-Path $testDir 'qa-python.err.log'
$logJava = Join-Path $testDir 'qa-java.log'
$logJavaErr = Join-Path $testDir 'qa-java.err.log'

$script:trackedPids = @()
$script:results = @()
$script:setupOk = $false

# ---------- 工具解析 ----------
function First-Existing([string[]]$paths) {
    foreach ($p in $paths) {
        if ($p -and (Test-Path -LiteralPath $p)) { return $p }
    }
    return $null
}

$node = First-Existing @(
    $env:SHIGUANG_NODE,
    (Get-Command node.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }),
    'C:\Program Files\nodejs\node.exe'
)
if (-not $node) { throw '未找到 node.exe（设置 SHIGUANG_NODE 或安装 Node.js 20+）' }

$python = First-Existing @(
    $env:SHIGUANG_PYTHON,
    (Get-Command python.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }),
    (Get-Command python3.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }),
    'C:\Users\test\AppData\Local\Doubao\User Data\sandbox_runtime\bases\443d029cf52a32ab98529bf54f395ce1\python\python.exe',
    'C:\Users\test\AppData\Local\Programs\Python\Python315\python.exe'
)
if (-not $python) { throw '未找到 python.exe（设置 SHIGUANG_PYTHON 或安装 Python 3.10+）' }

$java = First-Existing @(
    $env:SHIGUANG_JAVA,
    (Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\java.exe'),
    (Get-Command java.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source })
)
$javac = First-Existing @(
    $env:SHIGUANG_JAVAC,
    (Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\javac.exe'),
    (Get-Command javac.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source })
)
if (-not $java) { throw '未找到 java.exe（设置 SHIGUANG_JAVA 或安装 JDK 17+）' }
if (-not $javac) { throw '未找到 javac.exe（设置 SHIGUANG_JAVAC 或安装 JDK）' }

Write-Host "[tool] node    $node"
Write-Host "[tool] python  $python"
Write-Host "[tool] java    $java"
Write-Host "[tool] javac   $javac"

function Test-PortFree([int]$Port) {
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    return -not $conn
}

function Wait-Healthy([string]$Url, [int]$TimeoutSec = 20) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        try {
            Invoke-RestMethod -Uri $Url -TimeoutSec 3 | Out-Null
            return $true
        } catch {
            Start-Sleep -Milliseconds 300
        }
    }
    return $false
}

function Start-Tracked([string]$FilePath, [string[]]$ArgList, [string]$WorkDir, [string]$OutLog, [string]$ErrLog) {
    $p = Start-Process -FilePath $FilePath -ArgumentList $ArgList -WorkingDirectory $WorkDir -PassThru -NoNewWindow `
        -RedirectStandardOutput $OutLog -RedirectStandardError $ErrLog
    $script:trackedPids += $p.Id
    return $p
}

try {
    Write-Host '===== 1. 准备临时数据库与上传目录 ====='
    # 清理上一次的临时副本
    foreach ($f in @($qaDb, "$qaDb-wal", "$qaDb-shm", "$qaDb-journal")) {
        if (Test-Path $f) { Remove-Item $f -Force }
    }
    if (Test-Path $qaUploads) { Remove-Item $qaUploads -Recurse -Force }
    New-Item -ItemType Directory -Force $qaUploads | Out-Null

    $baseline = Join-Path $testDir 'baseline.db'
    $marketDb = Join-Path $root 'backend/data/market.db'
    if (Test-Path $baseline) {
        Copy-Item $baseline $qaDb -Force
        foreach ($side in @('-wal', '-shm')) {
            $src = "$baseline$side"
            if (Test-Path $src) { Copy-Item $src "$qaDb$side" -Force }
        }
    } elseif (Test-Path $marketDb) {
        Copy-Item $marketDb $qaDb -Force
        foreach ($side in @('-wal', '-shm')) {
            $src = "$marketDb$side"
            if (Test-Path $src) { Copy-Item $src "$qaDb$side" -Force }
        }
    } else {
        throw "找不到基线库与主库：$baseline / $marketDb"
    }

    # 复制种子图片，保证静态图片在临时上传目录可访问
    $seedSrc = Join-Path $root 'backend/uploads/seed'
    if (Test-Path $seedSrc) {
        Copy-Item $seedSrc (Join-Path $qaUploads 'seed') -Recurse -Force
    }

    Write-Host '===== 2. 编译 Java 主后端与 Java 统计服务 ====='
    # 2.1 Java 主后端
    if (Test-Path $javaMainOut) { Remove-Item $javaMainOut -Recurse -Force }
    New-Item -ItemType Directory -Force $javaMainOut | Out-Null
    $mainSrc = Get-ChildItem (Join-Path $root 'backend/src') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
    if ($mainSrc.Count -eq 0) { throw 'backend/src 下未找到 Java 源码' }
    # backend/lib 提供 gson/jbcrypt/zxing；java-service/lib 提供 sqlite-jdbc/slf4j（后端运行时需要）
    $mainCp = "$javaMainOut;$(Join-Path $root 'backend/lib/*');$(Join-Path $root 'java-service/lib/*')"
    & $javac -encoding UTF-8 -cp "$(Join-Path $root 'backend/lib/*');$(Join-Path $root 'java-service/lib/*')" -d $javaMainOut $mainSrc
    if ($LASTEXITCODE -ne 0) { throw 'Java 主后端编译失败' }

    # 2.2 Java 统计服务
    if (Test-Path $javaStatsOut) { Remove-Item $javaStatsOut -Recurse -Force }
    New-Item -ItemType Directory -Force $javaStatsOut | Out-Null
    $statsSrc = Join-Path $root 'java-service/src/StatsServer.java'
    if (-not (Test-Path $statsSrc)) { throw "未找到统计服务源码：$statsSrc" }
    & $javac -encoding UTF-8 -cp "$(Join-Path $root 'java-service/lib/*')" -d $javaStatsOut $statsSrc
    if ($LASTEXITCODE -ne 0) { throw 'Java 统计服务编译失败' }

    Write-Host '===== 3. 启动辅助服务 ====='
    # 3.1 Python 图像/推荐服务 :8199
    $env:PY_PORT = '8199'
    Start-Tracked $python @('service.py') (Join-Path $root 'py-service') $logPy $logPyErr

    # 3.2 Java 统计服务 :8299（只读临时库）
    $statsCp = "$javaStatsOut;$(Join-Path $root 'java-service/lib/*')"
    Start-Tracked $java @(
        '-Dfile.encoding=UTF-8',
        "-Dport=8299",
        "-Ddb.path=$qaDb",
        '-cp', $statsCp,
        'StatsServer'
    ) (Join-Path $root 'java-service') $logJava $logJavaErr

    # 3.3 Java 主后端 :3199（临时库 + 临时上传目录，支付 TTL=2 秒）
    $mainRuntimeCp = "$javaMainOut;$(Join-Path $root 'backend/lib/*');$(Join-Path $root 'java-service/lib/*')"
    Start-Tracked $java @(
        '-Dfile.encoding=UTF-8',
        '-Dsg.port=3199',
        "-Dsg.db=$qaDb",
        "-Dsg.upload=$qaUploads",
        '-Dsg.pyUrl=http://127.0.0.1:8199',
        '-Dsg.javaUrl=http://127.0.0.1:8299',
        "-Dsg.root=$root",
        '-Dsg.paymentTtl=2',
        '-cp', $mainRuntimeCp,
        'com.shiguang.Main'
    ) (Join-Path $root 'backend') $logBackend $logBackendErr

    Write-Host '等待服务就绪（后端 3199 / Python 8199 / Java 统计 8299）...'
    $okBackend = Wait-Healthy 'http://127.0.0.1:3199/api/health'
    $okPy = Wait-Healthy 'http://127.0.0.1:8199/health'
    $okJava = Wait-Healthy 'http://127.0.0.1:8299/health'
    if (-not ($okBackend -and $okPy -and $okJava)) {
        throw "服务未就绪：backend=$okBackend python=$okPy java=$okJava"
    }
    Write-Host '三个服务均已就绪。'
    $script:setupOk = $true

    Write-Host '===== 4. 运行测试套件 ====='
    $results = $script:results

    $env:BASE_URL = 'http://127.0.0.1:3199'

    Write-Host '--- 4.1 smoke-api.mjs（API 端到端冒烟） ---'
    & $node (Join-Path $root 'tests/smoke-api.mjs')
    $script:results += $LASTEXITCODE

    Write-Host '--- 4.2 test-payment.mjs（微信/支付宝扫码支付专项） ---'
    & $node (Join-Path $root 'tests/test-payment.mjs')
    $script:results += $LASTEXITCODE

    Write-Host '--- 4.3 test-py.py（Python 函数层单元测试） ---'
    & $python (Join-Path $root 'tests/test-py.py') -v
    $script:results += $LASTEXITCODE

    Write-Host '--- 4.4 test-asm.ps1（汇编 verify.exe 命令行用例） ---'
    pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tests/test-asm.ps1')
    $script:results += $LASTEXITCODE

    Write-Host ''
    Write-Host "===== 测试结果退出码：smoke=$($script:results[0]) payment=$($script:results[1]) py=$($script:results[2]) asm=$($script:results[3]) ====="
}
finally {
    Write-Host '===== 5. 清理进程与临时文件 ====='
    if ($script:trackedPids.Count -gt 0) {
        $script:trackedPids | Set-Content $pidFile
        foreach ($id in $script:trackedPids) {
            try { Stop-Process -Id $id -Force -ErrorAction SilentlyContinue } catch { }
        }
        Start-Sleep -Milliseconds 600
    }

    foreach ($port in 3199, 8199, 8299) {
        if (-not (Test-PortFree $port)) {
            Write-Warning "端口 $port 仍被占用，尝试再次结束监听进程"
            Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
                ForEach-Object { try { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue } catch { } }
        }
    }
    Start-Sleep -Milliseconds 400

    foreach ($port in 3199, 8199, 8299) {
        if (-not (Test-PortFree $port)) {
            Write-Warning "端口 $port 清理后仍被占用"
        }
    }

    if (Test-Path $pidFile) { Remove-Item $pidFile -Force -ErrorAction SilentlyContinue }
}

if (-not $script:setupOk -or $script:results -contains 1) {
    Write-Host 'QA 套件存在失败用例或启动失败。'
    exit 1
}
Write-Host 'QA 套件全部通过。'
exit 0
