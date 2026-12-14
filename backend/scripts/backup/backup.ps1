<#
.SYNOPSIS
  Sehatii: one pg_dump of the demo database (NFR-REL-01, log 16.8; test T-9011).

.DESCRIPTION
  Dumps the "sehatii" database from the Compose PostgreSQL container in pg_dump's custom format, checks that
  pg_restore can read the dump's table of contents, and copies it to backend/backups/ (git ignores that folder).
  The dump is consistent even while the backend runs: pg_dump reads one snapshot.
  It removes nothing from backend/backups/. Older dumps stay until you remove them yourself.
  Each run adds one line to backend/backups/backup-log.txt.
  Nightly: the README beside this script registers it as a Windows scheduled task.

  Windows PowerShell 5.1 or later, with Docker Desktop running and the Compose stack up:
    powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\backup\backup.ps1
#>
[CmdletBinding()]
param(
    [string]$Container = 'sehatii-skeleton-postgres-1',
    [string]$OutDir = ''
)

$ErrorActionPreference = 'Stop'
# Windows PowerShell 5.1 leaves $PSScriptRoot empty in a param block's default values, so the default folder is set
# here, in the script's body, where both 5.1 and 7 fill it.
if (-not $OutDir) { $OutDir = Join-Path $PSScriptRoot '..\..\backups' }

function Assert-Exit([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)." }
}

$running = & docker inspect -f '{{.State.Running}}' $Container
Assert-Exit "docker inspect $Container"
if ("$running".Trim() -ne 'true') { throw "The container $Container isn't running. Start it from backend/: docker compose up -d" }

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$OutDir = (Resolve-Path -LiteralPath $OutDir).Path
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$name = "sehatii-$stamp.dump"
$inner = "/tmp/$name"
$target = Join-Path $OutDir $name

& docker exec $Container pg_dump -U sehatii -d sehatii -p 5433 -Fc -f $inner
Assert-Exit 'pg_dump'
try {
    $toc = @(& docker exec $Container pg_restore -l $inner)
    Assert-Exit 'pg_restore -l (reading the dump back)'
    $entries = @($toc | Where-Object { $_ -match '^\d+;' }).Count
    if ($entries -eq 0) { throw 'The dump has no entries in its table of contents.' }
    & docker cp "${Container}:$inner" $target
    Assert-Exit 'docker cp'
}
finally {
    # The container's own copy of the dump, made by this run, in its /tmp.
    & docker exec $Container rm -f $inner
}

$size = (Get-Item -LiteralPath $target).Length
if ($size -le 0) { throw "The dump $target is empty." }
$line = '{0}  {1}  {2} bytes  {3} entries' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $name, $size, $entries
Add-Content -LiteralPath (Join-Path $OutDir 'backup-log.txt') -Value $line -Encoding ASCII
Write-Host "Backup written: $target ($size bytes, $entries table-of-contents entries)"
