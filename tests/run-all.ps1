# 拾光集市 · 一键全链路 QA 测试（PowerShell 7）
#
# 流程：
#   1. 准备临时库 .run/test/qa.db（从基线库复制；无基线则对主库 checkpoint 后复制）
#   2. 启动后端 Node(3199) / Python(8199) / Java(8299)，日志写入 .run/test/qa-*.log
#   3. 依次运行 smoke-api.mjs、test-py.py、test-asm.ps1，汇总退出码
#   4. finally 中强杀所有启动的 node/python/java 进程，确认 3199/8199/8299 无监听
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
$javaOut = Join-Path $testDir 'java-out-qa'
$pidFile = Join-Path $testDir 'qa.pids'
$logBackend = Join-Path $testDir 'qa-backend.log'
$logBackendErr = Join-Path $testDir 'qa-backend.err.log'
$logPy = Join-Path $testDir 'qa-python.log'
$logPyErr = Join-Path $testDir 'qa-python.err.log'
$logJava = Join-Path $testDir 'qa-java.log'
$logJavaErr = Join-Path $testDir 'qa-java.err.log'

$script:trackedPids = @()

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
    if (Test-Path $baseline) {
        Copy-Item $baseline $qaDb -Force
    } else {
        $marketDb = Join-Path $root 'backend/data/market.db'
        if (Test-Path $marketDb) {
            # 先 WAL checkpoint(TRUNCATE)，再复制，避免带上未合并的 WAL 内容
            $betterSqlite = Join-Path $root 'backend/node_modules/better-sqlite3'
            $checkpoint = "const Database = require('$($betterSqlite -replace '\\','/')'); const db = new Database('$($marketDb -replace '\\','/')'); db.pragma('wal_checkpoint(TRUNCATE)'); db.close();"
            node -e $checkpoint
            Copy-Item $marketDb $qaDb -Force
        } else {
            throw "找不到基线库与主库：$baseline / $marketDb"
        }
    }

    # 复制种子图片，保证静态图片在临时上传目录可访问
    $seedSrc = Join-Path $root 'backend/uploads/seed'
    if (Test-Path $seedSrc) {
        Copy-Item $seedSrc (Join-Path $qaUploads 'seed') -Recurse -Force
    }

    Write-Host '===== 2. 编译 Java 统计服务 ====='
    if (Test-Path $javaOut) { Remove-Item $javaOut -Recurse -Force }
    New-Item -ItemType Directory -Force $javaOut | Out-Null
    $javaLib = Join-Path $root 'java-service/lib/*'
    $javaSrc = Join-Path $root 'java-service/src/StatsServer.java'
    javac -encoding UTF-8 -cp "$javaLib" -d $javaOut $javaSrc
    if ($LASTEXITCODE -ne 0) { throw 'Java 编译失败' }

    Write-Host '===== 3. 启动辅助服务 ====='
    # 后端 Node
    $env:PORT = '3199'
    $env:SG_DB_FILE = $qaDb
    $env:PY_URL = 'http://127.0.0.1:8199'
    $env:JAVA_URL = 'http://127.0.0.1:8299'
    $env:SG_UPLOAD_DIR = $qaUploads
    Start-Tracked 'node' @('src/index.js') (Join-Path $root 'backend') $logBackend $logBackendErr

    # Python 服务（读取 PY_PORT）
    $env:PY_PORT = '8199'
    Start-Tracked 'python' @('service.py') (Join-Path $root 'py-service') $logPy $logPyErr

    # Java 服务
    $javaCp = "$javaOut;$javaLib"
    Start-Tracked 'java' @("-Dport=8299", "-Ddb.path=$qaDb", "-cp", $javaCp, 'StatsServer') $root $logJava $logJavaErr

    Write-Host '等待服务就绪（后端 3199 / Python 8199 / Java 8299）...'
    $okBackend = Wait-Healthy 'http://127.0.0.1:3199/api/health'
    $okPy = Wait-Healthy 'http://127.0.0.1:8199/health'
    $okJava = Wait-Healthy 'http://127.0.0.1:8299/health'
    if (-not ($okBackend -and $okPy -and $okJava)) {
        throw "服务未就绪：backend=$okBackend python=$okPy java=$okJava"
    }
    Write-Host '三个服务均已就绪。'

    Write-Host '===== 4. 运行测试套件 ====='
    $results = @()

    $env:BASE_URL = 'http://127.0.0.1:3199'
    node (Join-Path $root 'tests/smoke-api.mjs')
    $results += $LASTEXITCODE

    python (Join-Path $root 'tests/test-py.py') -v
    $results += $LASTEXITCODE

    pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tests/test-asm.ps1')
    $results += $LASTEXITCODE

    Write-Host ''
    Write-Host "===== 测试结果退出码：smoke=$($results[0]) py=$($results[1]) asm=$($results[2]) ====="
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

if ($results -contains 1) {
    Write-Host 'QA 套件存在失败用例。'
    exit 1
}
Write-Host 'QA 套件全部通过。'
exit 0
