param(
  [Parameter(Mandatory=$true)][string]$BackupFile,
  [string]$TargetDatabase = "fdr_ledger_restore_verify",
  [string]$MysqlHost = "127.0.0.1",
  [int]$MysqlPort = 3306,
  [string]$AdminUser = "root",
  [string]$AdminPassword = $env:MYSQL_ADMIN_PASSWORD,
  [string]$DockerContainer = "",
  [switch]$ForceOverwritePrimary
)
$ErrorActionPreference = "Stop"
if (-not $AdminPassword) { throw "Set MYSQL_ADMIN_PASSWORD or pass -AdminPassword" }
if ($TargetDatabase -eq "fdr_ledger" -and -not $ForceOverwritePrimary) {
  throw "Refusing to overwrite primary fdr_ledger without -ForceOverwritePrimary"
}

$t0 = Get-Date
$sqlText = Get-Content -Path $BackupFile -Raw

if ($DockerContainer) {
  docker exec -e "MYSQL_PWD=$AdminPassword" $DockerContainer mysql -u $AdminUser -e "CREATE DATABASE IF NOT EXISTS ``$TargetDatabase`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
  $sqlText | docker exec -i -e "MYSQL_PWD=$AdminPassword" $DockerContainer mysql -u $AdminUser $TargetDatabase
  if ($LASTEXITCODE -ne 0) { throw "Restore failed in container $DockerContainer" }
  $counts = docker exec -e "MYSQL_PWD=$AdminPassword" $DockerContainer mysql -u $AdminUser -N -B $TargetDatabase -e "SELECT (SELECT COUNT(*) FROM flyway_schema_history WHERE success=1), (SELECT COUNT(*) FROM fdr_instruments), (SELECT COUNT(*) FROM fdr_claims), (SELECT COUNT(*) FROM fdr_attestations), (SELECT COUNT(*) FROM decision_ledger), (SELECT COUNT(*) FROM users), (SELECT COUNT(*) FROM roles);"
} else {
  $env:MYSQL_PWD = $AdminPassword
  $mysql = (Get-Command mysql -ErrorAction SilentlyContinue).Source
  if (-not $mysql) { $mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" }
  & $mysql -h $MysqlHost -P $MysqlPort -u $AdminUser -e "CREATE DATABASE IF NOT EXISTS ``$TargetDatabase`` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
  $sqlText | & $mysql -h $MysqlHost -P $MysqlPort -u $AdminUser $TargetDatabase
  if ($LASTEXITCODE -ne 0) { $env:MYSQL_PWD = $null; throw "Restore failed" }
  $counts = & $mysql -h $MysqlHost -P $MysqlPort -u $AdminUser -N -B $TargetDatabase -e "SELECT (SELECT COUNT(*) FROM flyway_schema_history WHERE success=1), (SELECT COUNT(*) FROM fdr_instruments), (SELECT COUNT(*) FROM fdr_claims), (SELECT COUNT(*) FROM fdr_attestations), (SELECT COUNT(*) FROM decision_ledger), (SELECT COUNT(*) FROM users), (SELECT COUNT(*) FROM roles);"
  $env:MYSQL_PWD = $null
}

$ms = [math]::Round(((Get-Date) - $t0).TotalMilliseconds)
Write-Output "RESTORE_OK target=$TargetDatabase ms=$ms counts=[$counts]"
