# Sehatii

Sehatii is an online platform for booking medical consultations with private practitioners in Algeria: in person, by video or at home, by appointment or with a queue ticket. This repository holds the code: a Spring Boot backend (a modular monolith on PostgreSQL) and the React frontend.

**What v1 builds.** The contract (`docs/03-api/openapi.yaml`) describes the whole platform. The backend builds 83 of its operations, the ones listed in `backend/src/test/resources/contract/expected-operations.txt`. In mixed mode the frontend sends those to the backend and every other operation to a mock of the contract, so screens of features that aren't built yet still render with example data.

## What's in this repository

| Folder | What |
|---|---|
| `backend/` | Java 21, Spring Boot 4.1, PostgreSQL 17, Flyway, Spring Modulith. Modules: `identity`, `practitioner`, `scheduling`, `search`, `notification`, `directory`, `audit`, and the shared kernel `shared` |
| `docs/03-api/openapi.yaml` | The API contract (OpenAPI 3.1). The backend is checked against it on every pull request, and the frontend generates its types and its mock server from it. It's a copy: never edit it here. A new version arrives as a pull request that replaces the whole file |
| `.github/workflows/` | CI on GitHub Actions |
| `frontend/` | React 19, TypeScript, Vite, Mantine UI, TanStack Query, i18next (`ar` RTL, `fr`, `en`). See [frontend/README.md](frontend/README.md) |

## Before you start

| | Windows 10 or 11 | Linux |
|---|---|---|
| Git | Git for Windows | `git` from your distribution |
| JDK 21 | Eclipse Temurin 21 (`winget install EclipseAdoptium.Temurin.21.JDK`) | Temurin 21 or OpenJDK 21 |
| Node.js | Node.js 20+ (with `npm`) | Node.js 20+ (with `npm`) |
| Docker | Docker Desktop, running | Docker Engine with the Compose plugin (`docker compose version` must work), and your user in the `docker` group |

**WSL 2 on Windows** works as Linux, with Docker Desktop's WSL integration turned on for your distribution. GitHub refuses passwords over HTTPS, so let Git in WSL use the Windows Git Credential Manager that Git for Windows installed. Depending on your Git for Windows build, it's in `ucrt64/bin` or `mingw64/bin`, so find it first with `ls "/mnt/c/Program Files/Git/"*/bin/git-credential-manager.exe`, then point Git at the path it prints, for example `git config --global credential.helper "/mnt/c/Program\ Files/Git/mingw64/bin/git-credential-manager.exe"`.

You don't need Maven: the project carries its own wrapper (`mvnw`, `mvnw.cmd`), which downloads the right Maven the first time. Four ports must be free for the backend: **5433** (PostgreSQL), **8080** (the backend), **1025** and **8025** (Mailpit, the mail catcher). The frontend adds **5173** (the app) and **4010** (the mock).

The first run downloads Maven, the libraries and the Docker images, so give it a few minutes. Later runs start in under a minute.

## Run the backend

Every command runs from `backend/`.

**Windows (PowerShell)**

```powershell
git clone https://github.com/djainecode/sehatii.git
cd sehatii\backend
java scripts\GenerateDevSecrets.java     # writes backend\.env once: database password, token keys
docker compose up -d                     # PostgreSQL 17 on 5433, Mailpit on 1025 and 8025
.\mvnw.cmd spring-boot:run               # the backend on 8080, in the dev profile
```

**Linux (bash)**

```bash
git clone https://github.com/djainecode/sehatii.git
cd sehatii/backend
java scripts/GenerateDevSecrets.java     # writes backend/.env once: database password, token keys
docker compose up -d                     # PostgreSQL 17 on 5433, Mailpit on 1025 and 8025
./mvnw spring-boot:run                   # the backend on 8080, in the dev profile
```

When the log says `Started SehatiiApplication`, these answer:

| URL | What |
|---|---|
| http://localhost:8080/actuator/health | `{"status":"UP"}` |
| http://localhost:8080/swagger-ui.html | Swagger UI: the API the running code exposes |
| http://localhost:8080/v3/api-docs | The same as JSON |
| http://localhost:8025 | Mailpit: every email the backend sends in dev lands here |
| http://localhost:8080/api/v1/dev/sms-messages | The simulated SMS panel's data (dev and demo only): every SMS the backend "sends", newest first. In dev each SMS is also one line in the backend's log |

At its first start on an empty database, the dev profile creates an admin account, `admin@dev.local` with the password `dev-only-admin-password`. It exists only in your local database. To use your own instead, set `SEHATII_FIRST_ADMIN_EMAIL` and `SEHATII_FIRST_ADMIN_PASSWORD` in `backend/.env` before the first start.

The dev profile also seeds four test doctors at startup, if they're missing: `doctor.a@test.local` to `doctor.d@test.local`, password `TestPass-2026`, each with an approved profile, offerings, weekly hours and consultation types. Once they exist the seed never changes them, so your edits survive a restart. If one of these emails already belongs to another account (a patient, say), that doctor is skipped with an error in the log and the others are seeded.

Stop the backend with Ctrl+C. `docker compose stop` stops the database and Mailpit and keeps the data. `docker compose down -v` deletes this project's database, and only this project's: the Compose project is called `sehatii-skeleton`. The next start then rebuilds the database from the migrations.

## Run the frontend

Every command runs from `frontend/`.

**1. Install dependencies (first time, or after `package.json` changes):**

```powershell
cd frontend
npm ci --legacy-peer-deps
```

**2. Start the frontend:**

- **Mixed mode (recommended for development)** — routes implemented endpoints (`REAL_PATHS` in `vite.config.ts`) to the Spring Boot backend on `8080`, and everything else to the Prism mock server on `4010`:
  - **Terminal 1 (Backend):** run the backend as shown above (`.\mvnw.cmd spring-boot:run`).
  - **Terminal 2 (Mock):**
    ```powershell
    cd frontend
    npx @stoplight/prism-cli@5.14.2 mock ../docs/03-api/openapi.yaml -p 4010
    ```
  - **Terminal 3 (Frontend):**
    ```powershell
    cd frontend
    $env:API_TARGET = "mixed"; npm run dev    # Windows PowerShell
    # API_TARGET=mixed npm run dev            # Linux / macOS
    ```
  - **Or, instead of terminals 2 and 3, one terminal:** `$env:API_TARGET = "mixed"; npm run dev:all` starts the mock and the app together (`API_TARGET=mixed npm run dev:all` on Linux). The backend still runs in terminal 1.
- **Mock-only mode** (no backend needed): run Terminal 2 (Prism) and `npm run dev` in Terminal 3.
- **Real-only mode:** `$env:API_TARGET = "real"; npm run dev` (requires all endpoints on the backend).

Open **http://localhost:5173** (always use `localhost`, not `127.0.0.1`, so session cookies and emailed links match). The dev-only simulated SMS panel is at **http://localhost:5173/dev/sms**.

**Frontend checks:**

```powershell
npm run typecheck    # TypeScript check
npm run lint         # ESLint
npm test             # Vitest unit tests
npm run build        # Production build
```

## Run the tests

```powershell
.\mvnw.cmd verify        # Windows
```

```bash
./mvnw verify            # Linux
```

Docker must be running. The tests start their own PostgreSQL 17 and Mailpit containers (Testcontainers), separate from the ones above, so your dev data is never touched. One PostgreSQL container serves the whole run, so a new backend test extends `WebTestBase` (MockMvc and the test helpers) or `DatabaseTestBase`, and deletes the rows it commits. The doctor seed's tests extend `SeedTestBase`, which turns the seed on, so a run starts three Spring contexts on that one container. `verify` runs everything CI runs:
- the unit, integration, database, concurrency, API, permission and job tests;
- Spring Modulith's check that no module reaches into another's internals;
- the **contract check**: every operation the backend exposes must match `docs/03-api/openapi.yaml`, and every operation listed in `backend/src/test/resources/contract/expected-operations.txt` must be exposed. Its report is in `backend/target/contract-check/report.txt`.


## The demo profile

The demo runs the backend in a container next to the database, with JSON logs and the SMS panel behind the admin login:

```powershell
.\mvnw.cmd -B package -DskipTests
docker compose --profile demo up -d --build
```

On Linux, use `./mvnw` instead of `.\mvnw.cmd`. Package the jar first: the image copies whatever jar is in `backend/target/`.

Before the demo's first start on an empty database, set `SEHATII_FIRST_ADMIN_EMAIL`, `SEHATII_FIRST_ADMIN_PASSWORD` and `SEHATII_SEED_DOCTOR_PASSWORD` in `backend/.env`. The demo has no throwaway admin and no default password for the seeded doctors, and it refuses to start without them. At its first start it also generates demo data: about 60 doctors, 30 patients (their password is `SEHATII_SEED_DOCTOR_PASSWORD` too) and a few weeks of appointments. It never changes them after that.

`Started SehatiiApplication` is logged before the seed runs, so it doesn't mean the demo is ready. Wait for the log line `Seed generator: … patients:`, or for http://localhost:8080/api/v1/reference/specialties to answer 200.

The backend listens on `127.0.0.1:8080` only. Open the app through the frontend in mixed mode, at http://localhost:5173. In the demo the SMS panel needs an admin login. `docker compose --profile demo down` stops it.

**Backups.** `backend/scripts/backup/` holds `backup.ps1`, which makes one `pg_dump` of the demo database into `backend/backups/`, and `restore-check.ps1`, which restores a dump into a new database in the same container and compares the two. Their README says how to register the backup as a nightly task.

## Working on the code

- **Branches and pull requests.** Work on a branch and open a pull request. `main` has no branch protection: this private repository's plan doesn't offer it. So the rule is kept by hand. Merge only when the pull request page shows its checks green. The repository allows squash merges only, and branches aren't deleted after a merge. The `backend` check runs only when the pull request touches `backend/`, the contract or the workflow, and is skipped otherwise. The `frontend` check runs on every pull request.
- **Files are UTF-8 without a byte-order mark.** VS Code and IntelliJ save that way by default. Windows PowerShell 5.1's `Set-Content -Encoding UTF8` adds a BOM, which breaks the Java build. If you write a file from PowerShell, use `[System.IO.File]::WriteAllText($path, $text, (New-Object System.Text.UTF8Encoding($false)))`.
- **Line endings** are set by `.gitattributes`. Don't change them by hand.
- **Never commit `backend/.env`.** It's in `.gitignore`, and it holds your local secrets. `backend/.env.example` lists the variables, without values.
- **Database changes are new Flyway migrations** (`backend/src/main/resources/db/migration/V<next number, three digits>__<module>__<what>.sql`, for example `V015__scheduling__add_something.sql`). A migration that has run anywhere is never edited: Flyway refuses to start when an applied migration's checksum changes.

## When something goes wrong

| Symptom | Fix |
|---|---|
| `docker compose up` says `no backend/.env` | Run `java scripts/GenerateDevSecrets.java` in `backend/` first |
| `port is already allocated` for 5433, 8080, 1025 or 8025 | Something else uses the port: stop it, or stop the other Compose project (`docker compose ls` lists them) |
| The tests fail with `Could not find a valid Docker environment` | Start Docker Desktop (Windows), or check `docker ps` works without `sudo` (Linux) |
| `./mvnw: Permission denied` (Linux) | `chmod +x mvnw` |
| `illegal character '﻿'` when compiling | A file was saved with a BOM: save it again as UTF-8 without BOM |
| The backend refuses to start with `SEHATII_FIRST_ADMIN_EMAIL` in the message | No admin exists yet and the demo profile has no default: set both first-admin variables in `backend/.env` |
| The backend refuses to start with `SEHATII_SEED_DOCTOR_PASSWORD` in the message | A seeded doctor is still missing and the demo profile has no default password: set it in `backend/.env` |
| The backend can't connect: `password authentication failed for user "sehatii"` | `backend/.env` was made again (`--force`, or a second clone) while the old database volume stayed. The volume keeps the first password. Either put the old `.env` back, or delete the local database with `docker compose down -v` |
| The backend refuses to start with `checksum mismatch` | An applied migration was edited: restore the file, and put the change in a new migration |
