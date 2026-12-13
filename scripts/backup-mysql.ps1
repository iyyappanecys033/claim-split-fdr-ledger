param(
  [string]$BackupDir = ".\backups",
  [string]$MysqlHost = "127.0.0.1",
  [int]$MysqlPort = 3306,
  [string]$Database = "fdr_ledger",
  [string]$BackupUser = "root",
  [string]$BackupPassword = $env:MYSQL_BACKUP_PASSWORD,
  [string]$DockerContainer = ""
)
$ErrorActionPreference = "Stop"
if (-not $BackupPassword) { throw "Set MYSQL_BACKUP_PASSWORD or pass -BackupPassword" }

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$stamp = (Get-Date).ToUniversalTime().ToString("yyyyMMdd_HHmmss")
$outFile = Join-Path $BackupDir "${Database}_${stamp}.sql"
$metaFile = "${outFile}.meta.json"
$t0 = Get-Date

if ($DockerContainer) {
  $dump = docker exec -e "MYSQL_PWD=$BackupPassword" $DockerContainer mysqldump -u $BackupUser --single-transaction --routines --triggers --events --set-gtid-purged=OFF $Database
  if ($LASTEXITCODE -ne 0) { throw "mysqldump failed in container $DockerContainer" }
  [System.IO.File]::WriteAllText($outFile, ($dump -join "`n"))
} else {
  $env:MYSQL_PWD = $BackupPassword
  $mysqldump = (Get-Command mysqldump -ErrorAction SilentlyContinue).Source
  if (-not $mysqldump) { $mysqldump = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe" }
  & $mysqldump -h $MysqlHost -P $MysqlPort -u $BackupUser --single-transaction --routines --triggers --events --set-gtid-purged=OFF $Database | Out-File -FilePath $outFile -Encoding utf8
  $env:MYSQL_PWD = $null
  if ($LASTEXITCODE -ne 0) { throw "mysqldump failed" }
}

$ms = [math]::Round(((Get-Date) - $t0).TotalMilliseconds)
$size = (Get-Item $outFile).Length
$sha256 = (Get-FileHash -Path $outFile -Algorithm SHA256).Hash.ToLower()
@{
  database = $Database
  timestampUtc = $stamp
  file = (Split-Path $outFile -Leaf)
  sizeBytes = $size
  sha256 = $sha256
  durationMs = $ms
} | ConvertTo-Json | Set-Content -Path $metaFile

Write-Output "BACKUP_OK file=$outFile size=$size ms=$ms sha256=$sha256"
