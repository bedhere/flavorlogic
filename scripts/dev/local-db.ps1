# Local-only MySQL for FlavorLogic. Does not connect to an installed service.
[CmdletBinding()]
param([switch]$Stop, [switch]$Test)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$dir = Join-Path $root '.runtime/mysql-local'
# MySQL on Windows truncates a Unicode datadir on some code pages.
# Use a per-checkout ASCII alias while keeping all data inside .runtime.
if ($dir -match '[^ -~]') {
    if ($Stop -and !(Test-Path -LiteralPath $dir)) { return }
    [void](New-Item -ItemType Directory -Path $dir -Force)
    $aliasKey = Join-Path $dir 'path.id'
    if (!(Test-Path -LiteralPath $aliasKey)) {
        [Guid]::NewGuid().ToString('N') | Set-Content -LiteralPath $aliasKey -Encoding ascii
    }
    $id = (Get-Content -LiteralPath $aliasKey -First 1).Trim()
    if ($id -notmatch '^[0-9a-f]{32}$') { throw 'Invalid local path alias' }
    $aliasDir = Join-Path $env:LOCALAPPDATA "FlavorLogic-$id"
    if (!(Test-Path -LiteralPath $aliasDir)) {
        [void](New-Item -ItemType Junction -Path $aliasDir -Target $dir)
    }
    if ((Get-Item -LiteralPath $aliasDir).Target -ne $dir) { throw 'Unexpected local path alias' }
    $dir = $aliasDir
}
$port = 13316
$db = if ($Test) { 'flavorlogic_structure_check_20261014' } else { 'flavorlogic_local' }
$mysqld = (Get-Command mysqld.exe -ErrorAction Stop).Source
$bin = Split-Path $mysqld
$key = Join-Path $dir 'root.key'
$data = Join-Path $dir 'data'
$pidFile = Join-Path $dir 'mysql.pid'
$init = Join-Path $dir 'init.sql'
function Test-LocalDbProcess {
    if (!(Test-Path -LiteralPath $pidFile)) { return $false }
    $processId = [int](Get-Content -LiteralPath $pidFile -First 1)
    $p = Get-CimInstance Win32_Process -Filter "ProcessId = $processId"
    return $p -and $p.Name -eq 'mysqld.exe' -and $p.CommandLine.Contains("--port=$port") -and $p.CommandLine.Contains($dir)
}
if ($Stop -and !(Test-LocalDbProcess)) { return }
[void](New-Item -ItemType Directory -Path $dir -Force)
if (!(Test-Path -LiteralPath $key)) {
    if (Test-Path -LiteralPath $data) { throw 'Local data exists without its credential. Restore the local key first.' }
    [Guid]::NewGuid().ToString('N') | Set-Content -LiteralPath $key -Encoding ascii
}
$password = (Get-Content -LiteralPath $key -First 1).Trim()
if ($password -notmatch '^[0-9a-f]{32}$') { throw 'Invalid local key' }
$originalPassword = $env:MYSQL_PWD
$env:MYSQL_PWD = $password
$mysqlArgs = @('--no-defaults','-h','127.0.0.1','-P',"$port",'-u','root','--default-character-set=utf8mb4','--connect-timeout=2')
try {
    if ($Stop) {
        & (Join-Path $bin 'mysqladmin.exe') @mysqlArgs shutdown
        if ($LASTEXITCODE) { throw 'Could not stop local MySQL' }
        return
    }
    if (!(Test-LocalDbProcess)) {
        if (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) { throw "Port $port in use. Won't modify another MySQL instance." }
        $argsDb = @('--no-defaults', ('--datadir="' + $data + '"'), ('--basedir="' + (Split-Path $bin) + '"'), '--innodb-buffer-pool-size=96M','--console')
        if (!(Test-Path -LiteralPath $data)) {
            $install = Start-Process -FilePath $mysqld -ArgumentList ($argsDb + '--initialize-insecure') -WorkingDirectory $dir -WindowStyle Hidden -RedirectStandardError (Join-Path $dir 'install.log') -Wait -PassThru
            if ($install.ExitCode) { throw "See $dir/install.log" }
        }
        "ALTER USER 'root'@'localhost' IDENTIFIED BY '$password';" | Set-Content -LiteralPath $init -Encoding ascii
        $argsDb += @("--port=$port",'--bind-address=127.0.0.1','--mysqlx=OFF',('--pid-file="' + $pidFile + '"'),('--init-file="' + $init + '"'))
        $server = Start-Process -FilePath $mysqld -ArgumentList $argsDb -WorkingDirectory $dir -WindowStyle Hidden -RedirectStandardError (Join-Path $dir 'server.log') -PassThru
        for ($i=0; $i -lt 40; $i++) {
            if ($server.HasExited) { throw "See $dir/server.log" }
            if (Test-Path -LiteralPath $pidFile) {
                & (Join-Path $bin 'mysql.exe') @mysqlArgs -N -e 'SELECT 1' 2>$null | Out-Null
                if ($LASTEXITCODE -eq 0) { break }
            }
            Start-Sleep -Milliseconds 500
        }
        if (!(Test-LocalDbProcess)) { throw 'Local database did not start' }
        Remove-Item -LiteralPath $init -Force
    }
    $env:FLAVORLOGIC_DB_URL = "jdbc:mysql://127.0.0.1:$port/$db" + '?characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
    $env:FLAVORLOGIC_DB_USER = 'root'
    $env:FLAVORLOGIC_DB_PASSWORD = $password
    $env:FLAVORLOGIC_TEST_DB = if ($Test) { $db } else { $null }
    $ready = & (Join-Path $bin 'mysql.exe') @mysqlArgs -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$db' AND table_name='ingredient'"
    if ($LASTEXITCODE) { throw 'Local connection failed' }
    if ($ready -eq 0) {
        & (Join-Path $root 'scripts/data/init-database.ps1') -DatabaseName $db -MySqlCommand (Join-Path $bin 'mysql.exe')
    }
    Write-Host "Local MySQL 127.0.0.1:$port / $db"
} finally {
    $env:MYSQL_PWD = $originalPassword
}
