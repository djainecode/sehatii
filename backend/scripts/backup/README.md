# Backups of the demo database

NFR-REL-01 (log 16.8): development keeps the Docker volume only; the demo has a nightly `pg_dump` script and a restore tested once. The schema can always be rebuilt from the Flyway migrations. Test T-9011 covers both.

Everything here runs in Windows PowerShell 5.1, from the monorepo's root, with Docker Desktop running and the Compose stack up (`docker compose up -d` from `backend/`, or the demo profile).

## One backup

    powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\backup\backup.ps1

The script:
- dumps the `sehatii` database in `pg_dump`'s custom format;
- checks that `pg_restore` can read the dump back;
- writes `backend\backups\sehatii-<date>-<time>.dump`, a folder git ignores;
- adds one line to `backend\backups\backup-log.txt`.

The dump is consistent even while the backend runs, because `pg_dump` reads one snapshot. The script removes no dump. Old dumps stay until you remove them yourself.

The uploaded files (the `sehatii-files` volume: application documents) aren't in the dump.

## Nightly

Register the script once as a scheduled task for your Windows user:

    $script = (Resolve-Path 'backend\scripts\backup\backup.ps1').Path
    $action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument ('-NoProfile -ExecutionPolicy Bypass -File "' + $script + '"')
    $trigger = New-ScheduledTaskTrigger -Daily -At '02:30'
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable
    Register-ScheduledTask -TaskName 'Sehatii nightly backup' -Action $action -Trigger $trigger -Settings $settings -Description 'pg_dump of the Sehatii demo database (NFR-REL-01, T-9011)'

The task needs Docker Desktop and the Compose stack running when it fires. `-StartWhenAvailable` runs a missed night the next time Windows can.

`backup-log.txt` shows which nights ran. Task Scheduler's history shows the ones that failed.

To stop it: `Unregister-ScheduledTask -TaskName 'Sehatii nightly backup'`.

## The restore check

    cd backend
    docker compose --profile demo stop backend
    cd ..
    powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\backup\backup.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File backend\scripts\backup\restore-check.ps1
    cd backend
    docker compose --profile demo start backend

`restore-check.ps1` restores the newest dump (or `-Dump <file>`) into a new database, `sehatii_restore_check_<time>`, in the same container. It never writes to `sehatii`.

It then compares the two databases:
- every table's row count;
- the constraints by type, including the exclusion constraints that prevent double booking;
- the extensions;
- the number of indexes;
- every sequence's value.

It also checks Flyway's history.

At the end it drops the scratch database it created, and only that one, unless you pass `-KeepDatabase`. It refuses to run while the demo's backend container runs, or while something listens on port 8080, because a write between the dump and the check would show up as a difference. `-Force` overrides that.

**To restore a dump for real** (not needed for T-9011), with the backend stopped:

    docker cp backend\backups\<file>.dump sehatii-skeleton-postgres-1:/tmp/restore.dump
    docker exec sehatii-skeleton-postgres-1 dropdb -U sehatii -p 5433 sehatii
    docker exec sehatii-skeleton-postgres-1 createdb -U sehatii -p 5433 sehatii
    docker exec sehatii-skeleton-postgres-1 pg_restore -U sehatii -p 5433 -d sehatii --no-owner --exit-on-error /tmp/restore.dump

This replaces the whole demo database with the dump.
