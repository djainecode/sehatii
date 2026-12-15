<#
.SYNOPSIS
  Sehatii: restores a dump into a scratch database and compares it with the live one (T-9011's tested restore).

.DESCRIPTION
  Restores a backup made by backup.ps1 (the newest in backend/backups/ by default) into a new database,
  sehatii_restore_check_<time>, in the same container. It never writes to the "sehatii" database. It then
  compares the two databases:
    - every table's row count;
    - the constraints by type, the exclusion constraints that prevent double booking included;
    - the extensions;
    - the indexes;
    - the sequences' values.
  It also checks that Flyway's history is there.
  At the end it drops the scratch database it created (and only that one), unless you pass -KeepDatabase.

  For an exact match, nothing may write to "sehatii" between the dump and the check, so stop the backend
  first. The script refuses to run while the demo's backend container runs, unless you pass -Force:
    cd backend
    docker compose --profile demo stop backend
    powershell -NoProfile -ExecutionPolicy Bypass -File scripts\backup\backup.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File scripts\backup\restore-check.ps1
    docker compose --profile demo start backend
  A backend run from mvnw also writes: stop it too.
#>
[CmdletBinding()]
param(
    [string]$Dump,
    [string]$Container = 'sehatii-skeleton-postgres-1',
    [switch]$Force,
    [switch]$KeepDatabase
)

$ErrorActionPreference = 'Stop'

function Assert-Exit([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)." }
}

$running = & docker inspect -f '{{.State.Running}}' $Container
Assert-Exit "docker inspect $Container"
if ("$running".Trim() -ne 'true') { throw "The container $Container isn't running. Start it from backend/: docker compose up -d" }

$backend = @(& docker ps --filter 'name=sehatii-skeleton-backend' --format '{{.Names}}')
Assert-Exit 'docker ps'
if ((@($backend | Where-Object { "$_".Trim() -ne '' }).Count -gt 0) -and -not $Force) { throw 'The demo backend is running, so the live database can change during the check. Stop it first (from backend/: docker compose --profile demo stop backend), or pass -Force.' }
if (Get-Command Get-NetTCPConnection -ErrorAction SilentlyContinue) {
    $listening = @(Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)
    if (($listening.Count -gt 0) -and -not $Force) { throw 'Something listens on port 8080 (a backend from mvnw?). Stop it first, or pass -Force.' }
}

if (-not $Dump) {
    $dir = Join-Path $PSScriptRoot '..\..\backups'
    $newest = @(Get-ChildItem -LiteralPath $dir -Filter 'sehatii-*.dump' -ErrorAction SilentlyContinue | Sort-Object Name -Descending)
    if ($newest.Count -eq 0) { throw "No dump in $dir. Run backup.ps1 first." }
    $Dump = $newest[0].FullName
}
$Dump = (Resolve-Path -LiteralPath $Dump).Path

$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$db = "sehatii_restore_check_$stamp"
if ($db -notmatch '^sehatii_restore_check_\d{8}_\d{6}$') { throw "Unexpected scratch database name: $db" }
$innerDump = "/tmp/restore-check-$stamp.dump"
$innerSql = "/tmp/restore-check-$stamp.sql"
$localSql = Join-Path ([IO.Path]::GetTempPath()) "sehatii-restore-check-$stamp.sql"

$sql = @'
select 'table|' || n.nspname || '.' || c.relname || '|' || (xpath('/row/c/text()', query_to_xml(format('select count(*) as c from %I.%I', n.nspname, c.relname), false, true, '')))[1]::text
  from pg_class c join pg_namespace n on n.oid = c.relnamespace
 where c.relkind in ('r', 'p') and n.nspname not in ('pg_catalog', 'information_schema') and n.nspname not like 'pg_toast%'
 order by 1;
select 'constraint|' || c.contype::text || '|' || count(*)::text
  from pg_constraint c join pg_namespace n on n.oid = c.connamespace
 where n.nspname not in ('pg_catalog', 'information_schema')
 group by c.contype order by 1;
select 'extension|' || extname || '|' || extversion from pg_extension order by 1;
select 'index|' || count(*) from pg_indexes where schemaname not in ('pg_catalog', 'information_schema');
select 'sequence|' || schemaname || '.' || sequencename || '|' || coalesce(last_value::text, 'unused')
  from pg_sequences where schemaname not in ('pg_catalog', 'information_schema') order by 1;
'@

$created = $false
try {
    [IO.File]::WriteAllText($localSql, $sql, (New-Object Text.UTF8Encoding($false)))
    & docker cp $localSql "${Container}:$innerSql"
    Assert-Exit 'docker cp (the check query)'
    & docker cp $Dump "${Container}:$innerDump"
    Assert-Exit 'docker cp (the dump)'

    & docker exec $Container createdb -U sehatii -p 5433 $db
    Assert-Exit "createdb $db"
    $created = $true
    & docker exec $Container pg_restore -U sehatii -p 5433 -d $db --no-owner --exit-on-error $innerDump
    Assert-Exit 'pg_restore'

    $live = @(& docker exec $Container psql -U sehatii -p 5433 -d sehatii -v ON_ERROR_STOP=1 -q -At -f $innerSql)
    Assert-Exit 'the check query on sehatii'
    $restored = @(& docker exec $Container psql -U sehatii -p 5433 -d $db -v ON_ERROR_STOP=1 -q -At -f $innerSql)
    Assert-Exit "the check query on $db"
    $flyway = @(& docker exec $Container psql -U sehatii -p 5433 -d $db -v ON_ERROR_STOP=1 -q -At -c 'select count(*) from public.flyway_schema_history where success')
    Assert-Exit 'reading the restored Flyway history'
}
finally {
    # Only what this run made: its two files in the container's /tmp, its local query file, and its scratch database.
    & docker exec $Container rm -f $innerDump $innerSql
    Remove-Item -LiteralPath $localSql -ErrorAction SilentlyContinue
    if ($created -and -not $KeepDatabase) { & docker exec $Container dropdb -U sehatii -p 5433 $db }
}

$tables = @($restored | Where-Object { $_ -like 'table|*' })
$rows = 0
foreach ($t in $tables) { $rows += [long]($t.Split('|')[2]) }
$exclusion = @($restored | Where-Object { $_ -like 'constraint|x|*' })
$diff = @(Compare-Object -CaseSensitive -ReferenceObject $live -DifferenceObject $restored)

Write-Host "Dump:              $Dump"
Write-Host "Scratch database:  $db$(if ($KeepDatabase) { ' (kept)' } else { ' (dropped)' })"
Write-Host "Tables:            $($tables.Count), $rows rows in all"
Write-Host "Exclusion:         $(if ($exclusion.Count -gt 0) { $exclusion[0].Split('|')[2] + ' exclusion constraint(s)' } else { 'none' })"
Write-Host "Flyway history:    $($flyway[0]) successful migration(s)"
Write-Host "Lines compared:    $($live.Count) live, $($restored.Count) restored"

if ($diff.Count -gt 0) {
    $diff | ForEach-Object { Write-Host ("  {0} {1}" -f $(if ($_.SideIndicator -eq '<=') { 'live only:    ' } else { 'restored only:' }), $_.InputObject) }
    throw "RESTORE CHECK FAILED: $($diff.Count) line(s) differ between the live and the restored database."
}
if ($tables.Count -eq 0) { throw 'RESTORE CHECK FAILED: the restored database has no tables.' }
if ($exclusion.Count -eq 0) { throw 'RESTORE CHECK FAILED: no exclusion constraint was restored.' }
if ([int]$flyway[0] -lt 1) { throw 'RESTORE CHECK FAILED: no successful Flyway migration in the restored history.' }
Write-Host 'RESTORE CHECK PASSED: the restored database matches the live one.' -ForegroundColor Green
