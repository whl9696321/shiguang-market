# Shiguang Market - stop all services started by start-all.ps1
# Usage: powershell -ExecutionPolicy Bypass -File .\stop-all.ps1
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$runDir = Join-Path $root '.run'
foreach ($name in 'web','node','java','py') {
  $file = Join-Path $runDir "$name.pid"
  if (Test-Path $file) {
    $procId = (Get-Content $file -Raw).Trim()
    try { Stop-Process -Id ([int]$procId) -Force -ErrorAction Stop; Write-Host "stopped $name (pid $procId)" } catch { Write-Host "$name already stopped" }
    Remove-Item $file -Force -ErrorAction SilentlyContinue
  }
}
Write-Host 'All services stopped.'