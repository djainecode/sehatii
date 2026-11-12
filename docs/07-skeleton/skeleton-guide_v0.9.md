# Sehatii: the skeleton guide (step 7)

Version 0.9 · 10 November 2026 · step 7, delivery 7 (the end-of-step check) · **DRAFT for review**: sections 0 to 31 (0.1 to 0.8 are kept beside it)

This is plan 1.8's step 7 guide: a step-by-step path to a running skeleton that every slice plugs into, written like the spike's guide. Each section names the row of work-plan 1.2, section 4, that its hours belong to, so your hours log reads against the plan (S6-08, I-2). Each also names the catalog tests it builds or prepares (`test-catalog_v1.1.csv`, slice S7). The choices behind it are in `docs/05-plan/step7-choices_v1.7.md`: S7-01 to S7-25 are decided. The end-of-step check (`docs/05-plan/step7-end-check_v0.1.md`) holds S7-26 to S7-28.

**What changed from 0.8** (D7, the end-of-step check):
- **D6's run is recorded** below ("Evidence so far"), from `d6-result.txt` and CI's tail: 75 tests, one postgres:17 container, two Spring contexts. Pull request 3 is squash-merged into `main` as 4f0ef15. The one FAIL was the script's: it found `@ServiceConnection` in `TestcontainersConfiguration`'s own comment. `tools\step7-d6_v1.1\` strips comments first.
- **S7-24 is A and S7-25 is A** (your choices of 10 November 2026). Sections 28.2 and 28.3 now describe decisions.
- **27.1 is corrected** (your note). Your WSL clone used `mingw64\bin` on Git for Windows 2.55, today's release. GCM's page puts 2.55 and earlier in `mingw64` and 2.56.0 and later in `ucrt64`, and ARM64 builds in `clangarm64`. So my README line, which gave `ucrt64` as the normal path and `mingw64` as the old one, pointed you the wrong way for the current release. The README now says it depends on your build, finds the file with `ls`, and gives `mingw64` as the example.
- **Section 31 is new:** the README's one-line pull request, and what follows (the end-of-step check, then the freeze). The guide becomes 1.0 at the freeze.

**What changed from 0.7 (in 0.8)** (D6):
- **D5's run is recorded** below ("Evidence so far"), from `d5-result.txt` and CI's tail: 46 checks passed, 36 tests. Pull request 2 is squash-merged into `main` as e95515e. D4 v1.1's `d4-result.txt` arrived too, and matches what 0.7 recorded from your message.
- **S7-22 is A and S7-23 is A** (your choices of 10 November 2026). 23.3 and 23.4 now describe decisions.
- **The fresh clone is timed on both systems** (25.2): Windows about 3 minutes, WSL 2 on Ubuntu 26.04 about 2 minutes with an empty Maven cache. The Linux half of the README is no longer unverified. Your WSL note is in the README (27.1).
- **Sections 27 to 30 are new:**
  - 27: the new branch, D6's files, and the README's WSL line;
  - 28: the test setup: one postgres:17 container per run, two base classes and two contexts, and each test cleaning its own rows (S7-24 and S7-25 for your markup);
  - 29: spike checks 7 to 41 as tests (T-2207 to T-2241);
  - 30: D6's evidence run and its pull request.
**What changed from 0.6 (in 0.7)** (D5):
- **D4 v1.1's run is recorded** below ("Evidence so far"), from your message of 10 November 2026 and CI's tail; its `d4-result.txt` didn't arrive. Pull request 1 is squash-merged into `main` as 998a7dd. The one FAIL ("DELETE without X-XSRF-TOKEN → 204") was the evidence script, as you said, and D5's script fixes it (26.1).
- **S7-21 is B** (your choice of 10 November 2026): Spring Modulith stays at 2.1.1, JB-09 keeps its filter, and 2.1.2 is a note for when Boot moves.
- **Sections 23 to 26 are new:**
  - 23: springdoc's settings and the contract check, T-9001 (S7-22 and S7-23 for your markup);
  - 24: CI's last steps;
  - 25: the monorepo README, and a timed fresh-clone check;
  - 26: D5's evidence run and its pull request.
**What changed from 0.5 (in 0.6)** (D4 v1.1, after D4's first run of 10 November 2026; only what that run found):
- **D4's first run is recorded** below ("Evidence so far"). 32 of 34 tests passed. Because `mvnw verify` failed, no new jar was built, and the dev and demo steps ran D3's jar, so none of their results tested D4.
- **T-2103's failure was a Spring Modulith 2.1.1 bug**, not the test (18.3). The JDBC repository's query for failed publications drops the age for `FAILED` rows, because of operator precedence, so JB-09 resubmitted a publication that had failed seconds earlier. Modulith fixed it in 2.1.2 (GH-1942). JB-09 now applies the 10 minutes itself, with a filter on IF-19's clock. S7-21 asks whether to move to 2.1.2.
- **The scheduler was on in tests because of Spring Modulith Moments** (18.1). `spring-modulith-starter-core` brings it, and its auto-configuration carries its own `@EnableScheduling`. Nothing uses it, so `spring.modulith.moments.enabled: false` turns it off in every profile.
- **The evidence script can no longer run an older jar** (`tools\step7-d4_v1.1\`, 22.1). It removes the previous jar before `mvnw verify` and skips the dev and demo steps when verify fails. The demo step also prints the Compose network's gateway next to the trusted list (21).
- **S7-18, S7-19 and S7-20 are A** (your choices of 10 November 2026), and JB-09 is confirmed as C8-10's number.
- Later deliveries move up one version: D5 is guide 0.7, D6 is 0.8.

**What changed from 0.4 (in 0.5).**
- **D3's evidence is recorded** below ("Evidence so far"). Everything passed on the first run, and the review chat accepted D3.
- **S7-17 is A** (your choice of 9 November 2026), so 10.5 now describes a decision, not a proposal. **Your reading of S5-36 is confirmed:** "accepted once more" means accepted again inside the 30 seconds, as S5-36's own "no schema change" implies. No change note (10.6).
- **The demo behind the tunnel and the proxy** (your D4 item) is section 21: `server.forward-headers-strategy: native` in the demo profile, trusting `X-Forwarded-*` only from loopback and Docker's networks, with the backend's port published on 127.0.0.1 only. That gives Secure cookies behind the tunnel and the client's IP for the rate limits. S7-18 sets out the options. Step 10 checks it with the real tunnel and proxy.
- **Sections 16 to 22 are new:**
  - 16: logs and masking (T-9003);
  - 17: the simulated SMS adapter, its panel (EP-021, EP-022) and email to Mailpit;
  - 18: the scheduler foundation and JB-09 (S7-14 B);
  - 19: the reference-data seed check (T-2201 to T-2206) and the first admin (AC-07, T-1203);
  - 20: OP-05 check 6, the checksum refusal (T-2102's second half);
  - 21: the demo behind the tunnel;
  - 22: D4's evidence run, and the pull request leaving draft (S7-11 A).
- **With D4 all six OP-05 checks are built.** The pull request can leave draft once D4's run and CI are green and the review chat has accepted D4 (22.3).

Later deliveries add the next sections in this file's next versions:
- **0.8 (D6):** the test setup: one shared postgres:17 container per run (13.5 has the note), base classes, and spike checks 7 to 41 (T-2207 to T-2241).

The guide becomes 1.0 at the freeze, after D7.

**Two repositories** (CN7-11, plan 1.8 P-18). Code goes into the **code monorepo**: yours, TC-10, with `backend/`, `frontend/`, `search-assistant/` and `docs/03-api/openapi.yaml` only (S7-01). This guide, the choices, the change notes and the evidence scripts stay in **`logs_and_files_sehatii`**, which the teammates never see. The commands below call the monorepo `C:\path\to\sehatii` and the documents repository `C:\path\to\logs_and_files_sehatii`. Put your own paths in the two variables of section 0.4 once, and every later command uses them.

**What's verified.** My session can't build: every Maven repository is blocked there by policy, and Docker has no daemon. Version facts come from your runs and from `check-pins.ps1`. For D4, I read these sources at their release tags:
- Spring Boot 4.1.1:
  - `TomcatWebServerFactoryCustomizer` and `TomcatServerProperties.Remoteip`;
  - `TaskSchedulingProperties`;
  - the Elastic Common Schema log formatter, which puts the MDC in each JSON line;
  - `OutputCaptureExtension`;
  - Logback's default pattern, which has a correlation slot.
- Tomcat 11.0.24, the version Boot 4.1.1 manages: `RemoteIpValve`, which takes CIDR blocks and uses the rightmost untrusted address.
- Spring Framework 7.0.9: `HandlerMethodValidationException`, the codes and arguments method validation builds, and `ScheduledMethodRunnable`.
- Spring Security 7.1.1: `AuthorizationManager.authorize` and `PathPatternRequestMatcher`.
- Spring Modulith 2.1.1: `processFailedPublications` measures the age with the `java.time.Clock` bean.
- pgjdbc 42.7.13: `logServerErrorDetail` drops PostgreSQL's DETAIL line from exception messages.
- Testcontainers 2.0.5: `GenericContainer`'s package.
- Mailpit v1.33.0: its API routes and JSON fields.

I ran the seed check's and the first admin's SQL on PostgreSQL 16 here. I parsed every Java file (86, no diagnostics), every YAML file and both scripts.

Compiling and running are your evidence (section 22), on PostgreSQL 17.

**What's verified for D6.** Still no build here. I read Spring Boot 4.1.1's `TestcontainersLifecycleBeanPostProcessor` and `ImportsContextCustomizer` (an `@Import` on an abstract base class counts for its subclasses), Spring Framework 7.0.9's `DynamicPropertiesContextCustomizer` (every test context runs `DynamicPropertyRegistrar` beans), and Testcontainers 2.0.5's `GenericContainer` (the `Creating container for image: …` line the script counts) at their tags. I ran D6's migrations V001 to V014 and the spike checks' statements on PostgreSQL 16.15 here (29). I checked that every test source parses (`javac` reports only the missing libraries, no syntax error). Nothing ran on 17, and no test ran.

| Section | Work-plan 1.2, section 4 row | Catalog tests | Delivery |
|---|---|---|---|
| 0 Before you start | Section 5's "The TC-10 monorepo with a protected main branch" (not build) | none | D1 |
| 1 The project and the module packages | Spring Boot project, Maven, module packages of the module map | none | D1 |
| 2 The library check | Library check against Boot 4.1.1 (OP-06, TC-16), the phone library on real numbers | none (T-1515 is slice 1's) | D1 |
| 3 Compose, profiles, environment | Docker Compose (PostgreSQL 17, Mailpit), profiles dev, test and demo, environment variables | none | D1 |
| 4 Flyway, V001 to V013 | Flyway: V001 to V011 copied (V011's comment fixed, migrations notes section 8, item 8), V012 and V013 written and applied (item 10) | T-2102 (first half) | D1 |
| 5 CI, first version | CI on GitHub Actions: build, tests, Modulith verification, contract check (part: build and tests) | none yet | D1 |
| 6 D2's files, the clock, the pins | Injectable clock and the zone constant (6.3's pin check: the library check's row) | none (T-3100 sets the time through it) | D2 |
| 7 OP-05 check 1, the event publication table | OP-05: Modulith's event publication table, resubmission settings, a failed listener redelivered (items 2 and 7) | T-2103 | D2 |
| 8 OP-05 check 2, Hibernate `validate` | OP-05: Hibernate 7.4.5 validate across schemas, Flyway settings, the checksum refusal (items 3 and 4), part: item 3 | T-2101 | D2 |
| 9 OP-05 check 3, the 20-thread lock test | OP-05: the 20-thread lock test through a minimal booking service (item 1) | T-3100 | D2 |
| 10 The security foundation | Security foundation: cookies and CSRF (OP-04), RS256 JWT, refresh rotation with the 30-second grace and two parallel refreshes (S5-36), `@PreAuthorize` codes, the ownership pattern | T-2012, T-5009, T-9006, T-9007, T-9008, T-9013 | D3 |
| 11 OP-05 check 4, Modulith verification | OP-05: Modulith verification, constraint names mapped to error codes (items 5 and 6), part: item 5 | T-9002 | D3 |
| 12 OP-05 check 5, constraint names | The same row, part: item 6 | T-2104 | D3 |
| 13 The error handling | Global error handling: RFC 7807, codes, request id | T-9005 | D3 |
| 14 The limiter | Rate limiter (Bucket4j), 429 with Retry-After | T-9004 (the mechanism, C8-06) | D3 |
| 15 D3's evidence | Split across the rows above by what failed, if anything did; a clean run goes under section 10's row | the fourteen of D1 to D3 | D3 |
| 16 Logs and masking | Logging conventions, request id, masking test | T-9003 | D4 |
| 17 SMS, the panel, email | Simulated SMS adapter and email to Mailpit | T-4021, T-4022, T-5010 (catalog slice 1; C8-02) | D4 |
| 18 The scheduler and JB-09 | Scheduler foundation (fixed delay, small pool, "now" as a parameter) | T-2103 (JB-09's half) | D4 |
| 19 Seed check and first admin | Reference-data seed check, the first admin from configuration (FR-ADM-06's first part) | T-2201 to T-2206, T-1203 | D4 |
| 20 OP-05 check 6, the checksum refusal | OP-05: Hibernate 7.4.5 validate across schemas, Flyway settings, the checksum refusal (items 3 and 4), part: item 4 | T-2102 (second half) | D4 |
| 21 The demo behind the tunnel | Docker Compose (PostgreSQL 17, Mailpit), profiles dev, test and demo, environment variables (the demo profile's part) | none (step 10 checks it live) | D4 |
| 22 D4's evidence | Split across the rows above by what failed; a clean run goes under section 16's row | the 25 so far | D4 |
| 23 springdoc and the contract check | springdoc and the check against `openapi.yaml` | T-9001 | D5 |
| 24 CI, complete | CI on GitHub Actions: build, tests, Modulith verification, contract check | none (it runs them all) | D5 |
| 25 The README | README for Windows and Linux | none (the fresh-clone check is by hand) | D5 |
| 26 D5's evidence | Split across the rows above by what failed; a clean run goes under section 23's row | the 26 so far | D5 |
| 27 D6's branch and files | Test setup: Testcontainers 2.0.5, base classes, the spike checks moved in | none | D6 |
| 28 The test setup | The same row | none (it carries them all); `TestSetupTests` has no catalog id | D6 |
| 29 Spike checks 7 to 41 | The same row | T-2207 to T-2241 | D6 |
| 30 D6's evidence | Split across the rows above by what failed; a clean run goes under section 27's row | the 61 so far | D6 |
| 31 After D6: the README line, the end-of-step check | Section 5's "Your review of step 7's deliveries" (not build) | none | D7 |

## Evidence so far

**D1** (`tools/step7-d1_v1.1/d1-result.txt`, `get-wrapper-result.txt` and `initializr-pom.xml`, 6 November 2026; pull request 1's CI run of the same day). Your machine: Windows PowerShell 5.1.22621, Temurin 21.0.12.1, Docker 29.8.2 with Compose v5.6.0, Git 2.55.0.

| What | Result |
|---|---|
| `mvnw verify` on Testcontainers' postgres:17 (T-2102, first half) | PASS: 13 migrations applied, 1 test, 0 failures, BUILD SUCCESS |
| CI on the draft pull request (`backend` job) | Green: 1 test, BUILD SUCCESS in 45 s on GitHub's runner. `backend` is now the required check on `main` (5.2) |
| Library check (OP-06, TC-16) | PASS. The BR-03 shapes are accepted, 057 and 075 refused, and Bucket4j refuses the sixth request (wait 12 s). Resolved versions: Boot 4.1.1, Framework 7.0.9, Hibernate 7.4.5.Final, Flyway 12.4.0, driver 42.7.13, Modulith 2.1.1, springdoc 3.2.0, swagger-models (jakarta) 2.2.55, Bucket4j 8.20.0, libphonenumber 9.0.42, Testcontainers 2.0.5, Jackson 3.1.5 and 2.21.5, JUnit Jupiter 6.0.3. Real numbers not run yet (no `backend\local\phones.txt`) |
| Contract-diff check (S7-07) | PASS in both directions. Contract 1.1 parsed as OpenAPI 3.1.0 (205 paths, 225 operations, 314 schemas, 6.6 s); 1 missing, 1 new, 1 changed, as planted. **S7-07 is A** |
| First-admin configuration (CN7-12) | PASS: throwaway values in dev and test, none in the base file or demo, no value in `.env.example` |
| Dev profile against Compose | Worked, reported FAIL by the script's bug: Flyway applied 13 migrations on PostgreSQL 17.11, health 200 with `{"groups":["liveness","readiness"],"status":"UP"}`, `/v3/api-docs` 200, Swagger UI 200, 8 module schemas and 4 extensions |
| V012 and V013 on PostgreSQL 17 | PASS: 7 of 7 |
| Demo profile in Compose | Worked, reported FAIL by the same bug: started in the demo profile, schema up to date, health 200 and UP |
| Initializr | Offered 4.1.2 and 4.1.3-SNAPSHOT for the 4.1 line, and the script took the snapshot for the wrapper. The wrapper is 3.3.4 with Maven 3.10.0, and our pom stays on 4.1.1 |

Two corrections came out of it: the health check's byte array (fixed in `run-d2-evidence.ps1`), and Bucket4j 8.23.0, which doesn't exist on Central (now 8.20.0). One accident: the fresh-database step removed your spike's container `sehatii-db` and its volume (fixed by the project name in 3.1). The spike's evidence is frozen in `schema/spike_v1.1/spike-result.txt`. Its frozen script, `run-spike_v1.1.ps1`, creates its own container (`sehatii-spike-db`, by `docker run`, not Compose), so it can always be run again. If `sehatii-db` held anything else, tell me.

Your hours for D1: about 1 hour of build (an estimate, covering sections 0 to 5 with the Bucket4j fix and the network retries); review not tracked. Exact logging starts with D2.

**D2** (`tools/step7-d2_v1.0/d2-result.txt`, your second run, 9 November 2026; pull request 1's CI on commit 894d9e3). Same machine and versions as D1, with PowerShell 5.1.22621.6133.

| What | Result |
|---|---|
| `mvnw verify` on Testcontainers' postgres:17 | PASS: 4 tests, 0 failures, BUILD SUCCESS. 14 migrations applied, now at v014 |
| T-2101, Hibernate `validate` on the samples | PASS (21.2 s, most of it the first container's start) |
| T-2102, Flyway on PostgreSQL 17 | PASS, now expecting 14 migrations |
| T-2103, an event survives a failed listener | PASS on the second run, without the class-name line (first run: failed at that setup line, before the test's real checks) |
| T-3100, twenty threads, one slot | PASS: `T-3100 outcomes: 1 success, 19 SLOT_TAKEN, 0 other` |
| Library check | PASS on Bucket4j 8.20.0 |
| First-admin configuration, `.env` in the dev profile only | PASS |
| Dev profile against Compose | PASS: Flyway to v014 on PostgreSQL 17.11, health UP (decoded this time), `/v3/api-docs` and Swagger UI 200 |
| V014's table in the Compose database | PASS: `public.event_publication` with Modulith 2.1.1's v2 columns |
| Demo profile in Compose | PASS: health UP |
| Pins | The six Maven pins and Mailpit v1.33.0 ok on Central and Hub. `postgres:17` printed MISSING because Docker Hub didn't answer, not because the tag is gone (D1's run and this one both pulled it). Fixed in `check-pins.ps1` (6.3) |
| CI | Green on 894d9e3. Commit 2995faf had failed to compile: `illegal character '﻿'`, from a BOM in your local `EventPublicationTests.java` (6.4) |

Your hours for D2: about 1 hour of build (an estimate, sections 6 to 9 with the T-2103 fix and the BOM fix, worked with the review chat); review not tracked.

**D3** (`tools/step7-d3_v1.0/d3-result.txt`, 9 November 2026, first run; pull request 1's CI of the same day, green, `mvnw verify` in 1 min 07 s).

| What | Result |
|---|---|
| `mvnw verify` on Testcontainers' postgres:17 | PASS: 15 tests, 0 failures, BUILD SUCCESS, first time |
| The ten D3 catalog tests | PASS: T-2012 (two methods), T-2104, T-5009, T-9002 (eight modules found), T-9004, T-9005, T-9006, T-9007, T-9008, T-9013 |
| D1 and D2's four | PASS: T-2101, T-2102, T-2103, T-3100 (`1 success, 19 SLOT_TAKEN, 0 other`) |
| The 23P01 fallback | Shown in CI's T-2104 log too: Hibernate's `HHH000247`, SQL state 23P01, `appointment_no_overlap_ex`, for the two lock-skipping inserts |
| Dependencies | `spring-security-*` 7.1.1, `spring-security-oauth2-jose` 7.1.1, `nimbus-jose-jwt` 10.9.1, the driver 42.7.13 at compile scope |
| Dev profile over real HTTP | EP-001 204 with `XSRF-TOKEN` (httpOnly false); EP-004 without the header 403 `CSRF_INVALID`; with it and no refresh cookie 401 `NOT_AUTHENTICATED`, RFC 7807, `requestId` equal to `X-Request-Id`; no generated security password |
| Demo profile in Compose | Health UP |
| Pins | All 8 ok; no BOM in `backend\` |

The review chat accepted D3: every D2 fix landed; the cookies, the three endpoints and the refresh rotation match CV-10, the contract and S5-36; C8-10's JB-09 is the only free number. Your hours for D3: about 20 minutes of build (sections 10 to 15: the copy, the evidence run, the push, CI); review not tracked.

**D4, first run** (`tools/step7-d4_v1.0/d4-result.txt`, 10 November 2026; not committed, not pushed).

| What | Result |
|---|---|
| `mvnw verify` | FAIL: 34 tests, 1 failure, 1 error, so no jar was built |
| Passed | T-1203 (4 methods), T-2102 (2, check 6 included), T-2201 to T-2206, T-4021, T-4022, T-5010, T-9003, the email to Mailpit, and everything from D1 to D3 (T-3100: `1 success, 19 SLOT_TAKEN, 0 other`). Every log line in the test output was ECS JSON |
| T-2103 | ERROR at line 118: JB-09 resubmitted a publication younger than 10 minutes. The cause is a Spring Modulith 2.1.1 bug (18.3) |
| Scheduler foundation | FAIL: `@EnableScheduling` was on in the test profile, because of Spring Modulith Moments (18.1) |
| Dev and demo steps | They ran D3's jar (the image's `COPY` step was cached, and `/v3/api-docs` had D3's 869 characters), so their D4 FAILs (SMS panel 401 in dev, no first admin, no JB-09 line, not Secure behind `X-Forwarded-Proto`, no JSON lines) tested nothing of D4. The script now refuses to do that (22.1) |
| Pins, BOM | All 8 ok; no BOM. `backend\.env` sets both first-admin variables |

Your hours for D4 so far: 25 minutes of build; review not tracked.

**D4 v1.1** (your message of 10 November 2026; its `d4-result.txt` didn't arrive with it. CI on the pull request: 34 tests, 0 failures, BUILD SUCCESS in 1 min 15 s, 11:37 UTC).

| What | Result |
|---|---|
| `mvnw verify` | PASS: 34 tests, 0 failures. Every catalog test passed: T-1203, T-2012, T-2101 to T-2104, T-2201 to T-2206, T-3100, T-4021, T-4022, T-5010, T-5009, T-9002 to T-9008, T-9013. The Mailpit test and the scheduler foundation passed too |
| Dev profile | First admin created: one ADMIN, ACTIVE, `en`, set up, verified, bcrypt 12, the channels row, no link. The password isn't in the log. JB-09 is scheduled every PT10M. SMS panel 200 |
| One FAIL | "DELETE /dev/sms-messages without X-XSRF-TOKEN → 204": the script, not the code (T-4022 proves the 403). Windows PowerShell 5.1 kept the header from the call before in the session. Fixed in D5's script (26.1) |
| Demo profile | Panel 401 without a session; 32 of 32 log lines JSON; no SMS text; port on 127.0.0.1 only; `XSRF-TOKEN` Secure only with `X-Forwarded-Proto: https`. The gateway is 172.20.0.1, inside the default trusted range, so S7-18 A stands as is |
| Pull request 1 | Squash-merged into `main` as 998a7dd (S7-11 A: all six OP-05 checks passed) |

The review chat accepted D4 v1.1. Your hours for D4 and v1.1: 25 minutes of build (guide sections 16 to 22); review not tracked. Its `d4-result.txt` arrived with your D5 message and matches the table above.

**D5** (`tools/step7-d5_v1.0/d5-result.txt`, 10 November 2026; pull request 2's CI green at 13:46 UTC).

| What | Result |
|---|---|
| Summary | 46 of 46 checks PASS |
| `mvnw verify` | PASS: 36 tests, 0 failures. Every catalog test passed, 26 of them: T-1203, T-2012, T-2101 to T-2104, T-2201 to T-2206, T-3100 (`1 success, 19 SLOT_TAKEN, 0 other`), T-4021, T-4022, T-5010, T-5009, T-9001 to T-9008, T-9013. The Mailpit test and the scheduler foundation passed too |
| T-9001 | No problem. Contract 1.1: 225 operations; the code: the five of S7-06; all five listed. The six in-memory changes were each caught (7 problem lines) |
| The contract copy | Byte for byte `openapi_v1.1.yaml`, line endings ignored |
| The swagger classpath | 0 javax `io.swagger.core.v3` artifacts next to springdoc's Jakarta ones. **S7-23 is A** |
| Dev profile | `/v3/api-docs` describes exactly the five operations; CSRF 403, the sample 401 with its request id; the SMS panel 200, 403 without the header (D4 v1.1's false FAIL is gone), 204 with it; first admin created; JB-09 every PT10M |
| Demo profile | Health UP; panel 401 without a session; `XSRF-TOKEN` Secure only with `X-Forwarded-Proto: https`; port on 127.0.0.1 only; JSON logs |
| Pins, BOM, library check | All PASS |
| Fresh clone (25.2) | Windows about 3 minutes. WSL 2 (Ubuntu 26.04, OpenJDK 21.0.13, Docker Desktop's WSL integration) about 2 minutes with an empty Maven cache. No step failed. On WSL the clone needed the Windows Git Credential Manager (27.1) |
| Pull request 2 | Squash-merged into `main` as e95515e |

The review chat accepted D5. Your hours for D5: 1 hour of build (guide sections 23 to 25); review not tracked.

**D6** (`tools/step7-d6_v1.0/d6-result.txt`, 10 November 2026; pull request 3's CI green at 16:49 UTC, 1 min 04 s).

| What | Result |
|---|---|
| Summary | 84 of 85 checks PASS. The one FAIL, "TestcontainersConfiguration still declares a @ServiceConnection bean: True", is the script's false positive: the word is in the class's comment, and the container count proves there's no bean (fixed in `tools/step7-d6_v1.1`) |
| `mvnw verify` | PASS in 1.9 minutes: 75 tests, 0 failures. Every catalog test passed, 61 of them: D5's 26, plus T-2207 to T-2241 on postgres:17. The Mailpit test, the scheduler foundation and the test setup (`TestSetupTests`, 3) passed too |
| One container, two contexts | Testcontainers created 1 postgres:17 container during verify; Spring started 2 contexts (by `ContractCheckTests` and `FirstAdminTests`, the first test of each base class). **S7-24 A, S7-25 A** |
| T-3100, T-9001, T-9002 | `1 success, 19 SLOT_TAKEN, 0 other`; the contract check "no problem" and its six mutations caught; eight modules |
| Library check, swagger classpath, pins | PASS; 0 javax swagger artifacts; all 8 pins OK |
| Dev profile | The five operations in `/v3/api-docs`; CSRF 403; EP-004's 401 with its request id; the SMS panel 200, 403, 204; the first admin created; JB-09 scheduled |
| Demo profile | Health UP; panel 401 without a session; `XSRF-TOKEN` Secure only with `X-Forwarded-Proto: https`; port on 127.0.0.1 only; 32 of 32 log lines JSON, none with an SMS text |
| Pull request 3 | Squash-merged into `main` as 4f0ef15 (26 files: 22 changed tests, 4 new) |

The review chat accepted D6. It also ran `spike_dryrun.py` on PostgreSQL 16 with D6's V001 to V014: 30 of 30, nothing left, all 30 outcomes the same as the frozen `spike-result.txt` (PostgreSQL 17.11), and `spike_genjava.py` regenerates exactly the 30 methods in `SpikeChecksTests`. Your hours for D6: 30 minutes of build (guide sections 27 to 30); review not tracked.

---

## 0. Before you start

*Hours: work-plan 1.2, section 5, "The TC-10 monorepo with a protected main branch" (1, 2 and 3 hours; not divided by the speed factor), for 0.2 only. Sections 0.1, 0.3 and 0.4 take minutes, logged under section 1's row.*

### 0.1 Tools

You need JDK 21, Docker Desktop (running) and Git. Maven doesn't need installing, because the project carries the Maven wrapper (section 1.2). Check in Windows PowerShell 5.1:

```powershell
java -version
docker version --format 'client {{.Client.Version}}, server {{.Server.Version}}'
docker compose version
git --version
```

`java -version` must say 21. If it says something else, put JDK 21 first on your `PATH`, or set `JAVA_HOME` to it.

### 0.2 The monorepo

You created it on 5 November 2026 with `docs/03-api/openapi.yaml`, a README, `.gitignore`, `.gitattributes` and `.editorconfig`, and nothing else (CN7-11, S6-06, P-06). TC-10 also asks for a protected `main` and a GitHub Projects board with one issue per slice step. `main` is protected, with `backend` as its required check (you, 6 November 2026, after section 5.2). I have no confirmation of the Projects board yet, so check the Projects tab. Log the time under the monorepo row above.

The kickoff package (`frontend-kickoff_v1.1`) can go to the frontend lead now that the monorepo exists, on the date you choose. That isn't step 7's work, but one thing from section 5.1 goes with it: the lead's own CI workflow needs the same job-level filter as the backend's.

### 0.3 The hours log

Keep logging from the first hour of step 7 (I-2), in the log you started. Two columns make it readable at calibration 1:
- **Work-plan row:** copy the row name shown at the top of each section of this guide. A section that spans two rows says which part is which (here, section 5).
- **Kind:** `build` for following the guide (reading, typing, running and debugging included), `review` for reading and marking up my deliveries and the review chat's findings.

Review hours have their own row in work-plan 1.2, section 5: "Your review of step 7's deliveries: reading the guide and its markup rounds" (3, 5 and 9 hours). They aren't divided by the speed factor. Calibration 1 measures your speed f1 as the planned hours of step 7 and slice 1's first pass (at speed 1.0, buffer included) divided by the build hours you logged on them (work-plan-choices 1.2, S6-10 C, "the rule at calibration 1"). So the two kinds must not mix, and `calibration_check.py --done S7,1` runs on the day.

### 0.4 The branch, and two variables

Open Windows PowerShell 5.1 and set your two paths. Every later command uses them.

```powershell
$repo = 'C:\path\to\sehatii'                    # the code monorepo
$docs = 'C:\path\to\logs_and_files_sehatii'      # the documents repository
cd $repo
git switch main
git pull
git switch -c feature/s7-skeleton
```

`feature/s7-skeleton` follows TC-10's `feature/<slice>-<name>`. Under S7-11 A, this one branch carries step 7 until OP-05's six checks pass (D4), in one draft pull request (section 5.3).

---

## 1. The Spring Boot project and the module packages

*Hours: "Spring Boot project, Maven, module packages of the module map" (2, 4 and 6 hours).*

### 1.1 Copy D1's files in

D1 v1.1's zip has two folders: `monorepo\`, which goes into the code monorepo, and `logs_and_files_sehatii\`, which goes into the documents repository. Copy only v1.1: D1 v1.0 was never built or run, and its zip stays as the record. The documents side carries v1.0's tools folder and the 0.1 documents as kept versions. From the folder where you unzipped it:

```powershell
$d1 = 'C:\path\to\the\unzipped\D1_v1.1'          # the folder that holds monorepo\ and logs_and_files_sehatii\
Copy-Item -Path "$d1\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d1\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\.github\workflows\backend.yml", "$repo\backend\pom.xml", "$docs\tools\step7-d1_v1.1\run-d1-evidence.ps1"
```

The last line must print `True` three times. On Windows, `*` also matches names that start with a dot, so `.github` comes along. D1 adds nothing at the monorepo's root, so your README, `.gitignore`, `.gitattributes` and `.editorconfig` stay as they are. Afterwards, `$repo\backend\` holds:

```
backend\
  .dockerignore  .env.example  .gitattributes  .gitignore  Dockerfile  compose.yaml  pom.xml
  scripts\GenerateDevSecrets.java
  src\main\java\com\sehatii\SehatiiApplication.java
  src\main\java\com\sehatii\{shared,directory,audit,identity,practitioner,scheduling,search,notification}\package-info.java
  src\main\resources\application.yml, application-dev.yml, application-test.yml, application-demo.yml
  src\main\resources\db\migration\V001__... to V013__...
  src\test\java\com\sehatii\TestcontainersConfiguration.java, SehatiiApplicationTests.java, Op06LibraryCheck.java
```

And `$repo\.github\workflows\backend.yml`.

### 1.2 The Maven wrapper, from Initializr

The wrapper (`mvnw`, `mvnw.cmd`, `.mvn\`) is what lets anyone build without installing Maven. It comes from Spring Initializr, together with Initializr's own pom for the same dependencies, which is the reference for the library check (TC-16: "use the classes that Initializr generates").

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d1_v1.1\get-wrapper.ps1" -Repo $repo
```

It asks Initializr which Boot 4.1.x it offers. Initializr lists only the latest patch of each line, so it may offer 4.1.2 or later rather than 4.1.1. That doesn't matter for the wrapper, and our pom stays pinned to 4.1.1. It then copies the wrapper into `backend\` and writes `initializr-pom.xml` and `get-wrapper-result.txt` next to the script. Every dependency id it asks for exists in Initializr's configuration (read on 6 November).

### 1.3 Git: the files, and the wrapper's execute bit

Windows has no execute bit, so Git records `mvnw` as non-executable unless you say so, and the Linux CI runner then can't start it. `backend\.gitattributes` keeps `mvnw` in LF line endings for the same runner.

```powershell
cd $repo
git add backend .github
git update-index --chmod=+x backend/mvnw
git ls-files --stage backend/mvnw          # must start with 100755
git status --short
```

`.env`, `local\` and `target\` aren't listed, because `backend\.gitignore` keeps them out. Don't commit yet: section 5.3 commits after the first build.

### 1.4 What's in the project

**`pom.xml`.** The parent is `spring-boot-starter-parent` 4.1.1. Boot's own dependency file (re-read at tag `v4.1.1` on 6 November) manages these versions:
- Spring Framework 7.0.9 and Spring Security 7.1.1;
- Hibernate 7.4.5.Final, Flyway 12.4.0 and the PostgreSQL driver 42.7.13;
- Testcontainers 2.0.5 and JUnit Jupiter 6.0.3.

Boot 4 splits its starters by technology, so the names are those of 4.1.1. Each one exists at the tag.

| Dependency | Why | From |
|---|---|---|
| `spring-boot-starter-webmvc` | REST under `/api/v1` (log 17.5) | Boot |
| `spring-boot-starter-data-jpa` | Hibernate 7.4.5 | Boot |
| `spring-boot-starter-flyway`, `flyway-database-postgresql` | Boot 4 runs Flyway only with its starter; Flyway 12 needs the PostgreSQL module | Boot |
| `postgresql` (runtime) | The driver | Boot |
| `spring-boot-starter-validation`, `-actuator`, `-mail` | Bean Validation (log 16.5), the health endpoint (log 16.9), Mailpit (log 17.6) | Boot |
| `spring-modulith-starter-core` | The module model and, from D3, its verification (log 17.3, T-9002) | `spring-modulith-bom` 2.1.1, imported |
| `springdoc-openapi-starter-webmvc-ui` 3.2.0 | Swagger UI and the generated description (plan 1.8, P-19) | Initializr's mapping for Boot 4.1.x |
| `bucket4j_jdk17-core` 8.20.0 | Rate limits (log 16.4), used from D3 | Maven Central: D1's run resolved it. The README's 8.23.0 isn't on Central. `check-pins.ps1` prints the newest release |
| `libphonenumber` 9.0.42, pinned | Phones (log 4.8, BR-03), used from slice 1 | the project's README |
| Test: `spring-boot-starter-test`, `-webmvc-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`, `spring-modulith-starter-test` | JUnit Jupiter 6.0.3 (test plan 1.1 says "JUnit 5": CN-8 candidate C8-09), MockMvc (S6-14), Testcontainers 2 (TC-16), Modulith's test support | Boot, Modulith BOM |

What joins later, and when:
- **D2 (done):** `spring-modulith-starter-jdbc`, with V014 (S7-04, section 7).
- **D3:** Spring Security and `spring-boot-starter-security-oauth2-resource-server` (S7-12). Without them, Boot doesn't lock anything yet; with Security and no configuration, it would lock every endpoint behind a generated password, so they arrive together with the configuration.
- **D5:** openapi-diff, if S7-07's evidence holds.

The Spring Boot plugin starts the `dev` profile for `mvnw spring-boot:run`. `java -jar` has no default profile, on purpose: the demo always names its profile.

**The packages** (log 17.3, TC-03; S7-13). Each direct sub-package of `com.sehatii` is one Spring Modulith module. Its root package is its public API: the interfaces IF-xx, their DTOs as records, and its events EV-xx. Everything else goes under `internal\`, in `web` (controllers), `application` (services), `domain` (entities and rules) and `persistence` (repositories), created as code arrives. The modules, in module map 1.2's order (section 2.1: every arrow points to an earlier one):

| Package | Module | Owns (module map 1.2, section 1) | Interfaces |
|---|---|---|---|
| `com.sehatii.shared` | Shared kernel | No tables: ids, the clock and the zone, error types | IF-17 `SmsGateway`, IF-18 `FileStore`, IF-19 `Clock` |
| `com.sehatii.directory` | Directory | Reference data, platform settings | IF-12, IF-13 (owns IF-14, IF-15) |
| `com.sehatii.audit` | Audit | Audit entries | IF-16 |
| `com.sehatii.identity` | Identity | Accounts, roles and permissions, profiles, tokens, OTP, links, channel choices | IF-01 to IF-06 |
| `com.sehatii.practitioner` | Practitioner | Applications, doctors, offerings, windows, days off, types, policies, files | IF-07, IF-22 (implements IF-14, IF-15) |
| `com.sehatii.scheduling` | Scheduling | Appointments, history, links, the doctor snapshot | IF-09 to IF-11 (implements IF-08) |
| `com.sehatii.search` | Search | The read model | none |
| `com.sehatii.notification` | Notification | Messages, deliveries, the simulated SMS list | implements IF-17 |

In D1 each package holds only its `package-info.java` with `@ApplicationModule(displayName = ...)`, checked in Modulith 2.1.1's API. Spring Modulith lists a module once it holds a type. Its verification (OP-05 check 4, T-9002) therefore comes in D3, after the security foundation (work-plan 1.2, section 4), by which point the modules have classes.

### 1.5 The first build

Docker Desktop must be running, because the test starts a postgres:17 container.

```powershell
cd "$repo\backend"
.\mvnw.cmd -B verify
```

The first run downloads Maven, the dependencies and postgres:17, which takes several minutes. It should end with:

```
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

The one test is `SehatiiApplicationTests` (section 4.4). The log also shows Testcontainers starting `postgres:17` and Flyway applying 13 migrations.

---

## 2. The library check (OP-06, TC-16)

*Hours: "Library check against Boot 4.1.1 (OP-06, TC-16), the phone library on real numbers" (1.5, 3 and 5 hours).*

OP-06 asks that every backend library be checked against Spring Boot 4.1.1 before the skeleton depends on it (TC-16). Libraries Boot manages are checked by construction: their versions are Boot's own. The check is for the ones Boot doesn't manage, and for the phone library's metadata, which is half of BR-03's rule.

| Library | Version | Where the version comes from | How it's checked |
|---|---|---|---|
| Spring Modulith | 2.1.1 | Initializr's mapping for Boot [4.1.0-M1, 4.2.0-M1), re-read on 6 November | It resolves, the context starts (section 4.4), and the classpath report |
| springdoc | 3.2.0 | Initializr's mapping for Boot 4.1.x, re-read on 6 November | The context starts, and `/v3/api-docs` and Swagger UI answer (section 3.5) |
| Bucket4j | 8.20.0 | Maven Central (D1's run; 8.23.0, the README's, isn't there) | `Op06LibraryCheck`: five requests in a minute pass, the sixth is refused with a wait (the future Retry-After). Passed in D1 |
| libphonenumber | 9.0.42 (pinned, log 4.8) | The project's README | `Op06LibraryCheck`: BR-03's shapes, and its examples 057 and 075 refused |
| openapi-diff | 2.1.7 | Its release tag (swagger-parser 2.1.31) | `contract-diff-check`, apart from the backend (S7-07) |
| Testcontainers | 2.0.5 | Boot | The postgres:17 container of section 1.5, with Initializr's classes (TC-16) |

### 2.1 Run it

`Op06LibraryCheck` is evidence, not a catalog test. Its name keeps it out of Surefire's default patterns, so CI never runs it, and you run it on purpose. Keep the quotes: Windows PowerShell 5.1 splits an unquoted `-Dname.with.dots=value` at the dots.

```powershell
cd "$repo\backend"
.\mvnw.cmd -B test '-Dtest=Op06LibraryCheck' '-Dsurefire.failIfNoSpecifiedTests=false'
```

It prints `OP-06 ...` lines: the classpath report (each library's version and jar), the phone results and Bucket4j's refusal, ending with `Tests run: 4, Failures: 0`. I re-ran the phone half on 9.0.42's metadata through the library's Python port on 6 November. 0550…, 0661…, 0770…, +213550… and 00213550… are accepted mobiles, and the 055 forms all become +213550123456. 057… and 075… are refused, as BR-03 says. Your run confirms it on the Java library itself.

### 2.2 Real numbers (TC-16; S7-08 A)

Put the teammates' numbers in `backend\local\phones.txt`, one per line, in any of BR-03's shapes. Git ignores the `local\` folder. Then run 2.1 again. The check prints only each number's first three digits and whether it was accepted, then the counts. Copy the counts into the evidence. A real number the library refuses isn't a bug to fix in code: it's log 4.8's known limitation, and the guide's final version lists it.

### 2.3 The contract-diff candidate (S6-15 A, S7-07)

openapi-diff is checked in its own small Maven project, `tools\step7-d1_v1.1\contract-diff-check\`, because its swagger-parser brings a second copy of the `io.swagger.v3.oas.models` package, which could disturb springdoc on the backend's test classpath. The evidence script of section 5.3 runs it. By hand:

```powershell
$tool = "$docs\tools\step7-d1_v1.1\contract-diff-check"
New-Item -ItemType Directory -Force -Path "$tool\target" | Out-Null
& "$repo\backend\mvnw.cmd" -B -q -f "$tool\pom.xml" dependency:build-classpath "-Dmdep.outputFile=$tool\target\cp.txt"
java -cp (Get-Content "$tool\target\cp.txt" -Raw).Trim() "$tool\ContractDiffCheck.java" "$repo\docs\03-api\openapi.yaml"
```

The contract check runs in both directions (plan 1.8, P-19; T-9001): an operation the code exposes that's missing from `openapi.yaml` or differs from it fails, and an operation in the expected-operations file that the code doesn't expose fails. So the candidate must report all three kinds. The program prints the contract's size (openapi 3.1.0, its paths and operations), then four results:
1. a self-diff with nothing new, missing or changed;
2. one operation taken away from the code's side, reported **missing** (listed, not exposed): `GET /api/v1/auth/csrf`;
3. one operation added to the code's side, reported **new** (exposed, not in the contract): `GET /api/v1/dev/not-in-contract`;
4. one changed response code, reported as one **changed** operation (exposed, differs).

Then `CONTRACT-DIFF PASS`. That makes S7-07's final choice A. A failure here, or a parse error on OpenAPI 3.1, makes it C (S6-15's fallback B).

### 2.4 When something fails

A library that doesn't resolve, doesn't start with Boot 4.1.1, or behaves against a decided rule is R-07's trigger. Send the output. The fix is a version change I propose, with its reason, never a quiet edit. If it contradicts a decided document (for example BR-03's examples), it becomes a CN-8 candidate.

---

## 3. Docker Compose, profiles and environment variables

*Hours: "Docker Compose (PostgreSQL 17, Mailpit), profiles dev, test and demo, environment variables" (2, 3 and 5 hours).*

### 3.1 The Compose file (S7-02 A)

`backend\compose.yaml` runs:
- **PostgreSQL 17 on 5433,** with the volume `sehatii-pgdata`. It listens on 5433 inside the container as well, so every URL says 5433, and 5432 stays free for a local PostgreSQL.
- **Mailpit,** catching every email (log 17.6): SMTP on 1025, its web page on http://localhost:8025.
- **The backend, only under the Compose profile `demo`** (section 3.6).

Mailpit is pinned to `axllent/mailpit:v1.33.0`, the version D1 pulled. The project name is `sehatii-skeleton` (since D2; D1 used `sehatii`, the name your spike's container also had), so the containers are `sehatii-skeleton-postgres-1` and `sehatii-skeleton-mailpit-1`, and the volume is `sehatii-skeleton_sehatii-pgdata`. Compose only ever touches its own project, so `docker compose down -v` here can't remove anything another project made.

### 3.2 The secrets (S7-03 A; S5-42 c; security summary 1.2, section 6; log 16.6)

```powershell
cd "$repo\backend"
java scripts/GenerateDevSecrets.java
```

It writes `backend\.env` with six variables: the database password, the RS256 key pair (PEM), the OTP HMAC key, and Mailpit's host and port. It prints no value, and it refuses to overwrite an existing `.env`. `--force` replaces it, and then every token issued with the old keys stops working.

`.env.example` lists the same names with no value, for the repository (S5-42 c). Spring imports `.env` as a properties file, through `spring.config.import` in `application-dev.yml` (since D2; D1 had it in `application.yml`, which made the tests on your machine read it while CI couldn't). Each PEM sits on one line with `\n` escapes. Compose reads the same file for `${SPRING_DATASOURCE_PASSWORD}`. Nothing uses the keys before D3.

### 3.3 The first admin's values (CN7-12; AC-07; security summary 1.2)

The first admin is created at startup from `SEHATII_FIRST_ADMIN_EMAIL` and `SEHATII_FIRST_ADMIN_PASSWORD`, only if no account with role ADMIN exists. It's created set up, with no link, no EV-06 and no email. If no admin exists and either value is missing, startup fails with a clear message. D4 builds that, with T-1203. D1 only puts the values where CN7-12 says:

| Where | Email | Password | Why |
|---|---|---|---|
| `application.yml` | `${SEHATII_FIRST_ADMIN_EMAIL:}` | `${SEHATII_FIRST_ADMIN_PASSWORD:}` | No default: blank unless a profile or the environment gives one |
| `application-dev.yml` | `admin@dev.local` | `dev-only-admin-password` | Throwaway, so a fresh clone starts. A variable in `.env` or the shell overrides it |
| `application-test.yml` | `admin@test.local` | `test-only-admin-password` | Throwaway, so CI starts with no secret (test plan 1.1, section 6: `@test.local`) |
| `application-demo.yml` | none | none | The demo and any real environment take both from the environment |

The generator doesn't write them, so it's never the only source. To use your own admin in dev, add both lines to `.env`. Don't add a line with an empty value: it overrides the dev profile's value with nothing, and from D4 on the backend then refuses to start while no admin exists. That's why `.env.example` shows the two names commented out. The password is hashed with bcrypt at creation, never logged, and not read once an admin exists (D4).

### 3.4 Start it

```powershell
cd "$repo\backend"
docker compose up -d
docker compose ps                        # postgres "healthy", mailpit "running"
docker exec sehatii-skeleton-postgres-1 psql -U sehatii -d sehatii -p 5433 -Atc "select version()"
```

The last line prints `PostgreSQL 17.x`. `docker compose down` stops both and keeps the data. `docker compose down -v` deletes the database too.

### 3.5 The profiles (plan 1.8; log 9.7, 17.6), and the backend in dev

| Profile | Where | Database | What it sets now | What it changes later |
|---|---|---|---|---|
| `dev` | Your machine, `mvnw spring-boot:run` | Compose, `localhost:5433` | The import of `backend\.env`; the throwaway first admin (3.3) | The simulated SMS panel open (EP-021, EP-022) and the SMS log line, dev only (log 9.7); a readable log pattern (S7-09) |
| `test` | The automated tests | Testcontainers' postgres:17, never 5433 | Mail health off (no Mailpit in tests); the throwaway first admin (3.3) | JSON logs, where T-9003 looks for leaks |
| `demo` | The laptop demo, all in Compose | Compose, `postgres:5433` | Database and mail hosts are Compose services; no first admin values (3.3) | The SMS panel behind the admin login (log 9.7); cookies Secure behind the tunnel (CV-10) |

`application.yml` holds what all profiles share:
- the datasource from `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` (S5-42 c), with `ddl-auto: validate`;
- Flyway's location;
- the mail host from `SPRING_MAIL_HOST` and `SPRING_MAIL_PORT`;
- port 8080, the health endpoint and Swagger UI's path;
- Spring Modulith's event settings of section 7.2;
- the first admin's two placeholders of 3.3.

Run the backend in dev:

```powershell
cd "$repo\backend"
.\mvnw.cmd spring-boot:run
```

Wait for `Started SehatiiApplication`, then open:
- http://localhost:8080/actuator/health, which shows `{"status":"UP"}` (the database and Mailpit included);
- http://localhost:8080/swagger-ui.html, which shows Swagger UI with no operations yet;
- http://localhost:8080/v3/api-docs, springdoc's description, empty for now.

Stop the backend with Ctrl+C. The port and base path agree with what the frontend expects: log 17.7.3's dev proxy and the kickoff package's `01-setup.md` send `/api` to `http://localhost:8080` (or Prism on 4010), and contract 1.1's servers and paths say the same (`/api/v1/...`). The actuator stays at `/actuator`, outside the proxied `/api`.

### 3.6 Run the demo profile

```powershell
cd "$repo\backend"
.\mvnw.cmd -B package -DskipTests
docker compose --profile demo up -d --build
```

The backend container starts in the `demo` profile and finds the database as `postgres:5433`. Flyway reports the schema up to date if dev already migrated it. Check http://localhost:8080/actuator/health, then remove the container with `docker compose --profile demo rm -s -f backend`.

In D1 the demo starts without first-admin values, because nothing reads them yet. Compose passes `SEHATII_FIRST_ADMIN_EMAIL` and `SEHATII_FIRST_ADMIN_PASSWORD` from `backend\.env` or your shell, and passes them empty when they're unset, so `docker compose up` for dev never needs them. From D4 on, set both before a demo, or the backend stops with D4's clear message on a database with no admin. The tunnel and the reverse proxy of deployment 1.0 come in step 10.

---

## 4. Flyway, V001 to V013

*Hours: "Flyway: V001 to V011 copied (V011's comment fixed, migrations notes section 8, item 8), V012 and V013 written and applied (item 10)" (2, 4 and 6 hours). Builds T-2102's first half.*

### 4.1 The files

`backend\src\main\resources\db\migration\` holds:
- **V001 to V010,** copied unchanged from `docs/04-design/schema/migrations_v1.0/` (byte for byte the step 6 freeze's files, compared by script).
- **V011,** with its header corrected (item 8). Only line 2 changes:

```
- -- of log 3 and permissions 1.7 (v1 rows). The codes are S5-27 (a PROPOSAL of 2b's notes): mark them up there.
+ -- of log 3 and permissions 1.7 (v1 rows). The codes are S5-27, DECIDED A (migrations notes 1.3, section 9).
```

- **V012 and V013** (item 10), byte for byte the content migrations notes 1.3 records in section 11 (compared by script). V012 allows four delivery attempts (S5-32 B, CN6-10) and the recipient kind APPLICANT (S5-43 A). V013 adds the applicant's language.

I applied V001 to V013 in order on PostgreSQL 16.15 here, with no error. Your run on 17 is the evidence (4.4).

### 4.2 The numbering rule (S5-13 A)

One sequence for the whole monolith, `V<nnn>__<module>__<what>.sql`, one module per file, numbered in order of writing. V014 is D2's event publication table (S7-04 A, module `shared`, section 7.1). A slice's first migration takes the next free number, V015.

**A migration that has run anywhere is never edited:** a change is a new migration. Flyway refuses to start when an applied file's checksum changes, and D4 proves that refusal (OP-05 check 6). `backend\.gitattributes` keeps `.sql` files in LF, so Windows and the CI runner see the same bytes.

### 4.3 Boot's Flyway settings

`spring.flyway.locations: classpath:db/migration`, and nothing else. As in the spike, V001 creates the module schemas, and Flyway's history table stays in its default schema, `public` (S5-14). Validate-on-migrate stays on. The formal check of these settings is OP-05 check 6, in D4, in the risk order of work-plan 1.2, section 4 (P-15). D1 only runs them.

### 4.4 The evidence for V012 and V013 (T-2102, first half)

There are two runs, both on PostgreSQL 17.

**In the test.** `SehatiiApplicationTests.t2102_flywayAppliesEveryMigrationOnPostgres17` (named `..._flywayAppliesV001ToV013OnPostgres17` in D1) starts the context on Testcontainers' postgres:17. It checks that the history holds versions 1 to 13, and every later one (1 to 14 since D2: its `LAST_MIGRATION` constant goes up with each migration), all successful, in `public`, on server 17.x. T-2102's second half, "and refuses a checksum mismatch", joins in D4. The method's name carries its ID, so a CI report reads against the catalog (test plan 1.1, section 3).

**On the Compose database.** The evidence script runs the dev profile against Compose's PostgreSQL 17, then runs `v012-v013-check.sql`. It repeats step 5's dry run (done on 16.15) on 17, all rolled back:
- a FAILED delivery with 4 attempts and recipient APPLICANT is accepted;
- 3 attempts are refused by `delivery_state_ck`;
- 5 attempts are refused by `delivery_attempts_ck`;
- an unknown recipient kind is refused;
- `recipient_kind` is `varchar(12)`;
- `application.language` is a nullable `varchar(2)` whose CHECK allows ar, fr and en.

I ran the same file on 16.15 here after V001 to V013: `V012-V013: ALL 7 PASS`.

### 4.5 When the migrations reach main (S7-11 A)

They stay on `feature/s7-skeleton` until OP-05's six checks pass (D4), as plan 1.8 says ("before the first migration is merged", CN6-03). The draft pull request of section 5.3 runs CI on every push in the meantime.

---

## 5. CI, first version

*Hours: "CI on GitHub Actions: build, tests, Modulith verification, contract check" (2, 3 and 6 hours). About a third of it now: the workflow, its first run and the required check. The rest comes in D3 and D5, when Modulith's verification and the contract check join the same build. Log 5.1 and 5.2 under this row as "CI (part 1)".*

### 5.1 The workflow

`.github/workflows/backend.yml` runs on every pull request and every push to `main` (log 17.6, TC-10, NFR-TST-01; plan 1.8, P-10). It has two jobs:
- **`changes`** looks at the files the pull request changes;
- **`backend`** runs only when they include `backend/**`, the contract `docs/03-api/openapi.yaml` (which the contract check T-9001 reads), or the workflow itself. It sets up Temurin 21 with Maven's cache, makes `mvnw` executable in case Git lost the bit, and runs `./mvnw -B -ntp verify`. When something fails, it keeps the test reports as an artifact.

The filter is a job condition and not a workflow-level `paths:` filter because of required checks. With `paths:`, a pull request that touches only `frontend/` never starts this workflow at all. A required `backend` check would then wait forever and block the frontend lead's merge. A skipped job counts as passing for a required check, so the condition gives the same filter without that trap. The earlier chat tested the filter's script on a scratch Git repository:
- frontend only: skipped;
- backend: runs;
- contract only: runs;
- a first push or a manual run: runs.

The frontend lead's own workflow (the kickoff package's `01-setup.md` asks for lint, type-check, Vitest and build on every pull request) needs the same pattern for the same reason. Tell the lead when you send the package.

Later deliveries add to the same `mvnw verify`:
- the 20-thread test (T-3100), the event redelivery (T-2103) and Hibernate's `validate` (T-2101), in D2 (done);
- Modulith's verification (T-9002), in D3;
- the contract check (T-9001), in D5;
- the 41 spike checks (T-2201 to T-2241), in D6.

### 5.2 The required check on main

Once the workflow has run once (5.3), GitHub knows its check names. In the repository's settings, open the rule that protects `main` (a branch protection rule or a ruleset, whichever you created in 0.2). Require status checks to pass before merging, and add **`backend`**, the job's name. Keep "require a pull request before merging". TC-10 requires no approval on backend pull requests: CI is the gate, and you read the diff. **Done on 6 November 2026:** `backend` is the only required check on `main`. The frontend lead's workflow uses the same job-level filter (5.1), so a backend-only pull request skips their job, which then counts as passing, and a frontend-only one skips `backend`. When their workflow exists, its job name joins the required checks the same way.

### 5.3 Commit, push, the draft pull request, and D1's evidence

**First, on your machine** (Docker Desktop running, sections 1.2 and 3.2 done):

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d1_v1.1\run-d1-evidence.ps1" -Repo $repo
```

It takes about 5 to 10 minutes, more on the first run. It starts Compose on a **fresh** database volume (add `-KeepData` to keep yours), then runs, in order:
1. `mvnw verify`;
2. the library check, and the resolved versions;
3. the contract-diff check, in both directions;
4. the first-admin configuration, read from the files (3.3);
5. the backend in the dev profile, with Flyway's log, the health, `/v3/api-docs` and Swagger UI;
6. Flyway's history and the schemas;
7. the V012 and V013 check;
8. the demo profile's container (skip it with `-SkipDemo`).

It ends with a PASS or FAIL summary and writes `tools\step7-d1_v1.1\d1-result.txt`. PostgreSQL and Mailpit stay up afterwards.

**Then commit and push:**

```powershell
cd $repo
git add backend .github
git update-index --chmod=+x backend/mvnw
git commit -m "Step 7 D1: project, module packages, Compose, profiles, Flyway V001-V013, CI"
git push -u origin feature/s7-skeleton
```

Open a **draft** pull request from `feature/s7-skeleton` to `main` on GitHub, titled "Step 7: skeleton". If you use the GitHub CLI, `gh pr create --draft --fill` does it. CI starts on it, and when the `backend` job is green, do 5.2.

This was D1's run. From D2 on, `tools\step7-d2_v1.0\run-d2-evidence.ps1` replaces it (section 9.4).

**What D1 sent back:**
1. `tools\step7-d1_v1.1\d1-result.txt`;
2. `tools\step7-d1_v1.1\get-wrapper-result.txt` and `initializr-pom.xml`;
3. the pull request's link, and the last 30 lines of the `backend` job's "Build and test" step, if they show `Tests run:` and `BUILD SUCCESS`;
4. if you ran 2.2, the counts line `OP-06 real numbers: …` (it's also in `d1-result.txt`);
5. your hours for sections 0 to 5, by row and kind.

If anything fails, send the same files: the failure is the finding.

---

## 6. D2's files, the clock (IF-19) and the pins

*Hours: "Injectable clock and the zone constant" (0.5, 1 and 1.5 hours) for 6.2. Sections 6.1 and 6.3 take minutes: log 6.1 under the same row, and 6.3 under "Library check against Boot 4.1.1 (OP-06, TC-16), the phone library on real numbers".*

### 6.1 Copy D2's files in, and retire D1's containers

D2's zip has the same two folders as D1's. `monorepo\` holds the whole `backend\` again, with D2's files added and changed (the delivery message lists them). In the documents repository, D2 adds this guide, `step7-choices_v1.1.md`, `CN-008_v0.3.md` and `tools\step7-d2_v1.0\`.

D1's containers still run under the old project name `sehatii` and hold ports 5433, 1025 and 8025, so the new project can't start until they're gone. They're D1's own (`sehatii-postgres-1`, `sehatii-mailpit-1`) and so is the volume (`sehatii_sehatii-pgdata`), and the dev database it holds is rebuilt by Flyway on the next start. Nothing else is touched: the commands name those three things only.

```powershell
$repo = 'C:\path\to\sehatii'
$docs = 'C:\path\to\logs_and_files_sehatii'
$d2   = 'C:\path\to\the\unzipped\D2'                # the folder that holds monorepo\ and logs_and_files_sehatii\
docker ps -a --filter "label=com.docker.compose.project=sehatii" --format "{{.Names}}  ({{.Image}})"
docker rm -f sehatii-postgres-1 sehatii-mailpit-1
docker volume rm sehatii_sehatii-pgdata
cd $repo; git switch feature/s7-skeleton; git pull
Copy-Item -Path "$d2\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d2\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\backend\src\main\resources\db\migration\V014__shared__event_publication.sql", "$docs\tools\step7-d2_v1.0\run-d2-evidence.ps1"
```

The `docker ps` line shows what the old project still holds, before anything is removed. If it lists anything other than those two containers, stop and send me the list. The last line must print `True` twice.

### 6.2 The clock and the zone (IF-19; scheduling note 1.1, section 1; S7-16)

"Now" and "today" always come from IF-19, never from `Instant.now()`, `LocalDate.now()` or the database's `now()` in a rule (log 15.6). That's how a test sets the time.

| Piece | Where | What it is |
|---|---|---|
| `Clock` | `com.sehatii.shared` (the shared kernel's public API) | IF-19: `Instant now()`; the zone constant `ZONE = Africa/Algiers`; `LocalDate today()`, the Algeria date of `now()` |
| `SystemClock` | `com.sehatii.shared.internal` | IF-19's implementation, reading the `java.time.Clock` bean |
| `TimeConfiguration` | `com.sehatii.shared.internal` | The one `java.time.Clock` bean (UTC). Spring Modulith's event registry uses it too, for publication dates |

A module asks for `com.sehatii.shared.Clock` in its constructor. A test that needs a fixed or moving time declares its own `java.time.Clock` bean marked `@Primary`, and the whole application follows it; T-3100 does this. Instants are stored and compared in UTC (`hibernate.jdbc.time_zone: UTC`), and the zone is used only to turn an instant into an Algeria date or time and back. `today()` is the one addition to IF-19's method list (the scheduling note's definition of "today"), so S7-16 asks you to confirm the shape.

### 6.3 Every pin, checked where it's downloaded from

Your rule since D1: a version is real when Maven Central (or Docker Hub, for an image) has it, not when a tag or a README names it. `check-pins.ps1` reads the pins from `backend\pom.xml` (the parent, Spring Modulith, springdoc, Bucket4j, libphonenumber), adds openapi-diff 2.1.7 from the contract check, and reads the images from `backend\compose.yaml`. The evidence script runs it (15). By hand:

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d3_v1.0\check-pins.ps1" -Repo $repo
```

Since D3 (`tools\step7-d3_v1.0\`), each lookup that fails is tried once more after 5 seconds, and the answer is one of three:
- `ok`: Central lists the version, or Docker Hub returns the image's manifest. The newest release on Central is printed beside it;
- `MISSING`: Central answered and doesn't list the version, or Docker Hub answered "no such manifest". The pin is wrong;
- `UNREACHABLE`: no answer twice (a timeout, a proxy, a DNS failure). It says nothing about the pin. Run it again later.

It ends with `PINS: ALL 8 OK` (exit code 0), `PINS: m MISSING, u UNREACHABLE OF 8` (exit code 1: something is missing), or `PINS: u UNREACHABLE OF 8` (exit code 2: nothing missing, but not everything could be checked). The evidence script prints the last one as `RETRY`, not `FAIL`. A newer release beside a pin isn't a reason to move: a version changes only through a proposal with its reason, and a run of the library check.

### 6.4 Writing a source file from PowerShell: never with a BOM

Windows PowerShell 5.1's `Set-Content -Encoding UTF8` and `Out-File -Encoding UTF8` write UTF-8 *with* a byte-order mark (EF BB BF) at the start of the file. `javac` reads that mark as the character `﻿` and refuses the file (`illegal character '﻿'`), which is how commit 2995faf failed in CI. Maven reads a pom with a BOM, but other tools don't, so the rule is the same for every file in `backend\`.

The safest edit is in an editor that saves UTF-8 without a BOM (VS Code and IntelliJ do by default; Notepad's "UTF-8" is without, "UTF-8 with BOM" is with). If you edit from PowerShell, write through .NET with an encoding that has no BOM:

```powershell
$path = "$repo\backend\src\test\java\com\sehatii\shared\EventPublicationTests.java"
$text = [System.IO.File]::ReadAllText($path)
$text = $text.Replace('old text', 'new text')
[System.IO.File]::WriteAllText($path, $text, (New-Object System.Text.UTF8Encoding($false)))
```

`UTF8Encoding($false)` means "no BOM". To check a file, or all of them:

```powershell
$bytes = [System.IO.File]::ReadAllBytes($path); ($bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)   # True means a BOM
```

D3's evidence script checks every source file of `backend\` this way and names any file with a BOM (15). None of my scripts writes a source file: they write only their own transcript and Maven's logs.

---

## 7. OP-05 check 1: the event publication table and its resubmission

*Hours: "OP-05: Modulith's event publication table, resubmission settings, a failed listener redelivered (items 2 and 7)" (2, 4 and 8 hours). Builds T-2103. First in work-plan 1.2's risk order (P-15).*

Migrations notes 1.3, section 8, asks three things: where the table goes and who creates it (item 2), the resubmission property names for the Modulith version we run (item 7), and that an event whose listener failed is delivered again (items 2 and 7). S7-04 A answered the first part on paper. D2 builds it, and reads the rest from Spring Modulith 2.1.1's sources (cloned at tag 2.1.1, 6 November 2026).

### 7.1 V014: the table, by our migration (S7-04 A, S5-14)

`V014__shared__event_publication.sql` creates `public.event_publication` with Modulith 2.1.1's v2 structure: `id` (uuid, primary key), `listener_id`, `event_type`, `serialized_event` (text), `publication_date` and `completion_date` (timestamptz), `status` (text), `completion_attempts` (int), `last_resubmission_date` (timestamptz). It also creates upstream's two indexes, a hash index on `serialized_event` and one on `completion_date`.

The DDL is upstream's own file (`spring-modulith-events-jdbc/.../schemas/v2/schema-postgresql.sql`), with the schema written out and without `IF NOT EXISTS`, so a second creation fails loudly. I applied V001 to V014 to PostgreSQL 16.15 here, applied Modulith's file to an empty database beside it, and the two tables have the same columns, nullability and indexes. There's no archive table: S5-19 g deletes completed publications (7.2). The pom gains `spring-modulith-starter-jdbc` (the JDBC registry and Jackson 3's serializer, which Modulith 2.1.1 supports).

### 7.2 The settings (`application.yml`)

| Property (Modulith 2.1.1) | Value | Why |
|---|---|---|
| `spring.modulith.events.republish-outstanding-events-on-restart` | `true` | Log 9.6: incomplete publications are submitted again at startup. Default false. The 1.x name `spring.modulith.republish-outstanding-events-on-restart` is still read as a fallback, so the guess in migrations notes 1.3 was close |
| `spring.modulith.events.completion-mode` | `delete` | S5-19 g: completed publications go at completion, by Modulith's own setting. The values are `update` (the default), `delete` and `archive` |
| `spring.modulith.events.jdbc.schema-initialization.enabled` | `false` | Flyway owns all DDL (S7-04 A). It's already the default; stating it keeps anyone from turning it on by accident |
| `spring.modulith.events.jdbc.schema` | `public` | S5-14. Modulith writes the table name unquoted (`public.EVENT_PUBLICATION`), so PostgreSQL resolves it to V014's table without relying on the search path |

### 7.3 Periodic resubmission (S7-14 B)

The restart covers a crash, but not a listener that fails while the application keeps running. S7-14 is B (your choice of 9 November 2026): D4 adds, on the scheduler foundation (S5-41: fixed delay, the small pool), a call every 10 minutes that resubmits `FAILED` publications older than 10 minutes, through `IncompleteEventPublications.resubmitIncompletePublications(...)`. That makes it our own scheduled code, so job catalog 1.1, section 5's "it has no JB row" no longer holds: CN-008 0.4 carries candidate C8-10 for a JB row. D4 builds it: JB-09, section 18.3.

### 7.4 T-2103: an event survives a failed listener and is redelivered

`EventPublicationTests` (test package `com.sehatii.shared`) uses a test-only event and a test-only `@ApplicationModuleListener`, the kind every module uses (asynchronous, after the commit, in its own transaction). The listener fails the first time and succeeds after that. The test:
1. checks the settings of 7.2 as Modulith reads them, and that the table is in `public`. (0.3 also asserted that the registry bean's class name contains "Jdbc". The bean is a JDK proxy, so that line failed in your first D2 run, and it's gone: steps 3 and 5 already prove the JDBC registry, because they find the publication as a row of `public.event_publication`, then see it deleted.)
2. publishes the event in a transaction;
3. waits for the failed first attempt, then finds the publication still in `public.event_publication` with status `FAILED` and no completion date;
4. calls `IncompleteEventPublications.resubmitIncompletePublications(...)` for that event. That's the same method Modulith calls at startup when the restart setting is true (`PersistentApplicationEventMulticaster.afterSingletonsInstantiated`), so the test exercises the restart's own path without restarting;
5. waits for the second attempt, then finds the row gone, deleted at completion.

---

## 8. OP-05 check 2: Hibernate 7.4.5 `validate` on sample entities

*Hours: "OP-05: Hibernate 7.4.5 validate across schemas, Flyway settings, the checksum refusal (items 3 and 4)" (2, 3 and 6 hours), for item 3. Items 4 and the checksum refusal are OP-05 check 6, in D4, under the same row. Builds T-2101.*

### 8.1 One entity per mapping pattern, not all 40 tables (P-15)

`spring.jpa.hibernate.ddl-auto: validate` makes Hibernate compare every mapped entity with the schema at startup, and refuse to start on a mismatch. D2 maps two entities, which between them carry every pattern migrations notes 1.3 (section 8, item 3) and work-plan 1.2 list:

| Pattern | Where | Java side |
|---|---|---|
| A varchar-plus-CHECK enum | `scheduling.appointment.status` (and `origin`, `offering_type`) | `@Enumerated(EnumType.STRING)`, enum constants spelled as the CHECK lists them |
| A `bytea` hash | `identity.refresh_token.token_hash` (32 bytes, S5-21) | `byte[]` |
| The appointment's start and end, the `tstzrange` unmapped | `scheduling.appointment.start_at`, `end_at` | two `Instant` fields. The range exists only inside `appointment_no_overlap_ex`, so nothing maps it |
| A version column | `scheduling.appointment.version` | `int` with `@Version` |
| An identity key | both (`GENERATED ALWAYS AS IDENTITY`) | `@GeneratedValue(strategy = GenerationType.IDENTITY)`, so Hibernate never sends the id |
| Two schemas | `scheduling` and `identity` | `@Table(schema = ..., name = ...)` |

`Appointment` (`scheduling.internal.domain`) maps what the minimal booking needs (S7-05 A), and slice 7 maps the rest. `RefreshToken` (`identity.internal.domain`) is D3's refresh rotation entity, started early. In D2 neither mapped `created_at` or `updated_at`: both have a database default, and an unmapped column with a default is fine for `validate` and for inserts. Since D3, `RefreshToken` maps `created_at`, set from IF-19, because the refresh grace is measured from it (10.6).

### 8.2 The Java type for each column type (for every slice)

`validate` compares types, so a slice's entity must use these:

| Column | Java |
|---|---|
| `bigint` | `long` (or `Long` when nullable) |
| `integer` | `int` (or `Integer`) |
| `smallint` | `short` (or `Short`): an `int` field on a `smallint` column fails `validate` |
| `varchar(n)` with a CHECK of names | an enum with `@Enumerated(EnumType.STRING)` |
| `varchar(n)`, `text` | `String` |
| `timestamptz` | `Instant` |
| `date` | `LocalDate` |
| `time(0)` | `LocalTime` |
| `uuid` | `UUID` |
| `bytea` | `byte[]` |
| `boolean` | `boolean` (or `Boolean`) |

Each slice runs `validate` on its own entities simply by starting: any test that starts the context checks them.

### 8.3 T-2101

`HibernateValidateTests` (test package `com.sehatii`) passes only if the context started under `validate`, which is the check itself. It then asserts:
- the mode is `validate`, and both samples are in Hibernate's metamodel, in `scheduling` and `identity`;
- a round trip through each mapping, because `validate` alone doesn't prove the values survive. A refresh token's 32-byte hash is written and read back equal, and found by its hash. An appointment's enums are stored as their names (`CONFIRMED`, `ACCOUNT`, `CABINET`), its version starts at 0, its end is 30 minutes after its start, and it reads back equal.

It cleans up the rows it wrote.

---

## 9. OP-05 check 3: the 20-thread lock test

*Hours: "OP-05: the 20-thread lock test through a minimal booking service (item 1)" (3, 5 and 8 hours). Builds T-3100 (NFR-PERF-03, in CI).*

### 9.1 The minimal booking service (S7-05 A; SQ-01; rule L-1)

`BookingService` (`scheduling.internal.application`) books in SQ-01's order, in one transaction at READ COMMITTED:
1. **the doctor's advisory lock**, `pg_advisory_xact_lock(1, doctorId)`, the spike's call (`concurrency-lock-a.sql`), before anything is read. It goes through `JdbcTemplate`, which Spring's JPA transaction manager hands the transaction's own connection, so the lock holds until the commit;
2. **the rules, every read after the lock:** the start is in the future, by IF-19 (otherwise SLOT_NOT_AVAILABLE), and no occupying appointment of the doctor overlaps `[start, end)` (otherwise SLOT_TAKEN). The overlap read is a count, so nothing enters Hibernate's persistence context before the lock (L-1);
3. **the insert.**

A loser waits on the lock, then reads the winner's committed row and gets SLOT_TAKEN: never a 500. Slice 7 grows the same class into SQ-01's engine (the idempotency key, IF-01, IF-07's reads, the slot calculator, the history row, EV-13).

### 9.2 The constraint stays the guarantee, and a Hibernate finding

If a path ever skipped the lock, the exclusion constraint would refuse the insert with SQL state 23P01, and the service answers SLOT_TAKEN from the constraint's name (log 6.4). The finding: **Hibernate 7.4.5's PostgreSQL dialect extracts constraint names for 23505, 23514 and 23503 only, not for 23P01** (`PostgreSQLDialect` at tag 7.4.5). So `ConstraintViolationException.getConstraintName()` is null for exactly the constraint SLOT_TAKEN needs. 0.3's `ViolatedConstraint` read the name from the message's English text instead. That depends on the server's `lc_messages`, as you pointed out, so D3 reads the driver's own field, which is language-independent (section 12). T-2104 proves both halves on PostgreSQL 17: the no-lock insert gets 23P01 on `appointment_no_overlap_ex`, and Hibernate's exception has a null name.

The refusals are `SlotTakenException` and `SlotNotAvailableException`, which pass error codes 1.7's codes to `com.sehatii.shared.CodedException` (S7-15 A, section 13).

### 9.3 T-3100

`BookingConcurrencyTests` (test package `com.sehatii.scheduling.internal.application`) fixes the clock at 4 January 2027, 08:00 UTC, through a `@Primary` `java.time.Clock` (6.2). It then starts twenty threads behind a latch, all booking doctor 3100's slot of 5 January, 09:00 to 09:30, each with its own patient and idempotency key. It asserts:
- exactly one success;
- nineteen `SlotTakenException` with the code `SLOT_TAKEN`;
- no other outcome of any kind (nothing that could become a 500);
- one row for the doctor.

It prints `T-3100 outcomes: 1 success, 19 SLOT_TAKEN, 0 other`. Hikari's pool has 10 connections, so half the threads wait for a connection before they wait for the lock; the test allows for that.

### 9.4 D2's evidence, the commit, and CI

Kept as D2's record; D3's run is section 15, and its script replaces this one.

**On your machine** (Docker Desktop running, 6.1 done):

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d2_v1.0\run-d2-evidence.ps1" -Repo $repo
```

It first checks that ports 5433, 1025 and 8025 are free or held by `sehatii-skeleton`, and stops without removing anything if they're not. Then it starts Compose on a fresh volume of this project only, printing what it removes first, and runs, in order:
1. `check-pins.ps1`;
2. `mvnw verify`, with one PASS or FAIL line per catalog test: T-2101, T-2102, T-2103 and T-3100, read from Surefire's reports;
3. the library check on the pom's Bucket4j 8.20.0;
4. the first-admin configuration, and the `.env` import in the dev profile only;
5. the dev profile against Compose: Flyway to v014, health UP (decoded this time), `/v3/api-docs` and Swagger UI;
6. V014's table in the Compose database, compared column by column with Modulith's v2 structure;
7. the demo container's health.

It writes `tools\step7-d2_v1.0\d2-result.txt`.

**Then commit and push** to the same draft pull request (S7-11 A: it stays a draft until OP-05's six checks pass, in D4):

```powershell
cd $repo
git add backend
git status --short
git commit -m "Step 7 D2: clock (IF-19), OP-05 checks 1-3: V014 and event redelivery, Hibernate validate, 20-thread lock test"
git push
```

CI runs the same `mvnw verify`, so T-2101, T-2103 and T-3100 run on GitHub's runner too, and T-3100 is in CI from now on (NFR-PERF-03, plan 1.8 P-10).

**What to send back:**
1. `tools\step7-d2_v1.0\d2-result.txt`;
2. the last 30 lines of the `backend` job's "Build and test" step, if they show `Tests run:` and `BUILD SUCCESS` (or the failure);
3. your hours for sections 6 to 9, by row and kind (build or review);
4. your final choices for S7-14, S7-15 and S7-16 (step7-choices 1.1), whenever you've read them; D3 needs S7-15.

If anything fails, send the same files: the failure is the finding.

---

## 10. The security foundation

*Hours: "Security foundation: cookies and CSRF (OP-04), RS256 JWT, refresh rotation with the 30-second grace and two parallel refreshes (S5-36), `@PreAuthorize` codes, the ownership pattern" (6, 10 and 16 hours). Log 10.1 under it too. Builds T-2012, T-5009, T-9006, T-9007, T-9008 and T-9013.*

Work-plan 1.2 puts this right after OP-05 checks 1 to 3, before the rest of step 7, because slice 1 (authentication) sits on it (OP-04, R-06). It's security summary 1.2, section 9, items 1 to 3: the cookie and CSRF setup, the RS256 keys, and the two-tab refresh. Login, registration and the OTP are slice 1's; D3 builds what they plug into, plus three of EP-001, EP-004 and EP-005 (S7-06 A).

### 10.1 Copy D3's files in

D3's zip has the same two folders as D2's. `monorepo\` holds the whole `backend\` again, with D3's files added and changed (the delivery message lists them). Nothing is removed. In the documents repository, D3 adds this guide, `step7-choices_v1.2.md`, `CN-008_v0.4.md` and `tools\step7-d3_v1.0\`. The Compose project is still `sehatii-skeleton`, so nothing needs retiring.

```powershell
$repo = 'C:\path\to\sehatii'
$docs = 'C:\path\to\logs_and_files_sehatii'
$d3   = 'C:\path\to\the\unzipped\D3'                # the folder that holds monorepo\ and logs_and_files_sehatii\
cd $repo; git switch feature/s7-skeleton; git pull
git status --short                                   # must print nothing: commit or stash any local edit first
Copy-Item -Path "$d3\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d3\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\backend\src\main\java\com\sehatii\identity\internal\security\SecurityConfiguration.java", "$docs\tools\step7-d3_v1.0\run-d3-evidence.ps1"
```

The last line must print `True` twice. D3's `EventPublicationTests.java` is your 894d9e3 version's content (the line removed), and D3's `pom.xml` adds the security dependencies to the one you rewrote without a BOM. Neither file has a BOM; the evidence script checks.

Your `backend\.env` already holds the RS256 pair: `GenerateDevSecrets.java` has written `SEHATII_JWT_PRIVATE_KEY` and `SEHATII_JWT_PUBLIC_KEY` since D1. If you ever lose it, run `java scripts\GenerateDevSecrets.java --force` in `backend\`.

### 10.2 The pieces, and where they live

Everything is in the identity module's `internal` packages, except what every module needs, which is in the shared kernel.

| Piece | Where | What it does |
|---|---|---|
| `SecurityConfiguration` | `identity.internal.security` | The filter chain: CSRF, stateless sessions, the cookie filter, the prefix rules, deny by default; the CSRF token repository; the 401 and 403 writers; bcrypt 12 |
| `AccessCookieFilter` | `identity.internal.security` | Reads `SEHATII_AT`, verifies it, and sets the caller (10.5) |
| `JwtConfiguration` | `identity.internal.security` | The RS256 key pair from the environment, Nimbus's encoder and decoder (S7-12 A) |
| `AccessTokens` | `identity.internal.security` | Issues the 15-minute access JWT |
| `SessionCookies` | `identity.internal.security` | Writes and clears `SEHATII_AT` and `SEHATII_RT` as CV-10.1 says |
| `PermissionCatalog` | `identity.internal.security` | The 22 permission codes per role, from `identity.role_permission` (S5-27 A) |
| `SessionService` | `identity.internal.application` | Starts a session, rotates refresh tokens (S5-36 A, SQ-12), logs out |
| `AuthController` | `identity.internal.web` | EP-001 `GET /api/v1/auth/csrf`, EP-004 `POST /api/v1/auth/refresh`, EP-005 `POST /api/v1/auth/logout` |
| `Account`, `Role`, `AccountStatus` | `identity.internal.domain` | The account, mapped for what sessions need (status, role); slice 1 maps the rest |
| `RefreshToken` | `identity.internal.domain` | D2's sample entity, now with `created_at` mapped (the grace is measured from it) |
| `Caller` | `com.sehatii.shared` | The signed-in account (id and role), and the ownership check (10.8) |

EP-021 and EP-022 (the simulated SMS panel) come with D4's SMS adapter.

### 10.3 CSRF (OP-04, S-4, CV-10.3; T-9006)

Spring Security 7's `csrf.spa()`, with our own `CookieCsrfTokenRepository`. The `XSRF-TOKEN` cookie is readable by the app (not httpOnly, so the frontend can copy it), path `/`, SameSite Lax, and Secure under HTTPS. The frontend sends its raw value in the `X-XSRF-TOKEN` header on every unsafe request. A missing or wrong header answers **403 CSRF_INVALID**, and the client fetches a new token once (CV-10.3).

Nothing is exempt: not the refresh, not the logout, not the future login. A safe request (GET, HEAD, OPTIONS) never needs the header. EP-001 (`GET /api/v1/auth/csrf`) answers 204 and sets the cookie; the frontend calls it once at start. At logout, EP-005 replaces the token, because CV-10.3 says the token is replaced at login and logout, and with stateless sessions nothing does it automatically. Slice 1's login does the same.

T-9006 (`CsrfTests`) gets a token from EP-001, then sends an unsafe call with a session cookie: without the header it gets 403 with code `CSRF_INVALID`, with a wrong header the same, and with the right one it passes.

### 10.4 The cookies (CV-10.1; T-9007)

| Cookie | Holds | Path | Max-Age | httpOnly |
|---|---|---|---|---|
| `SEHATII_AT` | the access JWT (it expires in 15 minutes inside) | `/api` | 7 days | yes |
| `SEHATII_RT` | the raw refresh token | `/api/v1/auth` | 7 days | yes |
| `XSRF-TOKEN` | the CSRF token | `/` | session | no |

All three are SameSite Lax, and Secure only when the request came over HTTPS (`request.isSecure()`). The access cookie lives 7 days while its JWT lives 15 minutes on purpose: when the JWT expires, the browser still sends the cookie, the backend answers 401, and the client refreshes once (CV-10.2). A cookie that vanished at 15 minutes would look like "no session" instead. Clearing a cookie means the same name and path with Max-Age 0.

T-9007 (`CookieTests`) runs EP-001 and a refresh twice, over HTTP and over HTTPS, and checks each `Set-Cookie` header: httpOnly, SameSite Lax, the path and Max-Age above, and `Secure` exactly under HTTPS.

### 10.5 The access token, and a finding about Spring Security (S5-42 a; S7-12 A; S7-17; T-9013)

**The token.** RS256, signed with the private key in the monolith, verified with the public key, which a gateway can later hold alone (deployment 1.0, section 2). Claims: `sub` (the account id), `role`, `iss` = `sehatii`, `iat` and `exp` (15 minutes, BR-06). Spring Security's `NimbusJwtEncoder.withKeyPair(...)` signs; `NimbusJwtDecoder.withPublicKey(...)` checks the signature, the algorithm (RS256 only), the expiry with no clock skew against IF-19's clock, and the issuer. That's S7-12 A.

**The keys** come from `SEHATII_JWT_PRIVATE_KEY` and `SEHATII_JWT_PUBLIC_KEY` (S5-42 c; security summary 1.2, section 6), as PEM, with `\n` escapes allowed because `.env` holds each key on one line. At startup the backend signs and verifies a probe with the pair, and refuses to start, with a message that names the fix, if either is missing or they don't match. The test profile sets `sehatii.jwt.ephemeral-keys: true`, which generates a fresh pair per run, so CI needs no secret. The demo container gets both from `backend\.env` through Compose.

**The finding.** S7-12 A named Boot's resource-server starter, which is how Spring Security usually reads a JWT. Reading Spring Security 7.1.1 at its tag: the resource server's configurer registers a CSRF override that exempts from CSRF *every request on which its bearer-token resolver finds a token*. That's right for a token in an `Authorization` header, which a browser never sends by itself. But CV-10 puts the token in a cookie, which the browser does send by itself, so a cookie resolver would make every signed-in request skip CSRF. That's exactly the attack OP-04's CSRF check exists for.

So D3 keeps Spring Security's Nimbus encoder and decoder, but not the resource server: the pom has `spring-boot-starter-security` and `spring-security-oauth2-jose`, not the resource-server starter. `AccessCookieFilter` sits right after Spring's `CsrfFilter`, so CSRF has always run first, and for any path outside `/api/v1/auth/**` it:
- does nothing when there's no `SEHATII_AT` cookie, so the request goes on anonymous and the path's rule decides (401 on a protected path);
- answers **401 NOT_AUTHENTICATED** when the cookie holds a token that's expired, tampered with or signed by another key, even on an open path, so the client refreshes once. That's CV-10.3's rule for `GET /me` (no cookie: `authenticated: false`; a valid token: the account; an expired or invalid one: 401), applied to every path outside `/auth`;
- otherwise sets the caller (a `Caller` with the account id and role) with the authorities `ROLE_<role>` plus the role's permission codes.

It skips `/api/v1/auth/**`, so a refresh with an expired access cookie still reaches EP-004. The cost is about 60 lines of our code instead of a starter. **S7-17 is A** (your choice of 9 November 2026).

T-9013 (`JwtTests`) sends four tokens to a protected probe: one signed by a key the backend doesn't know, one with its payload edited, one that isn't a JWT at all, and a good one after IF-19's clock moves 16 minutes. All four answer 401 `NOT_AUTHENTICATED`; the good one before the move answers 200 with the right account id.

### 10.6 Refresh rotation and two tabs (S5-36 A, SQ-12, BR-06; T-2012)

A refresh token is 32 random bytes, base64url in the cookie, stored as the SHA-256 of those bytes (S5-21 a), with a family id, for 7 days. EP-004 locks the presented token's row (`SELECT … FOR UPDATE`), so two refreshes of the same token run one after the other (SQ-12), then:

| The presented token | What happens | EP-004 answers |
|---|---|---|
| live | a new token in the same family replaces it (`replaced_by`), and a new access token is issued | 204, both cookies set |
| replaced less than 30 seconds ago (by the replacing token's `created_at`) | a sibling in the same family, for the second tab | 204, both cookies set |
| replaced longer ago | reuse: the whole family is revoked, and the revocation commits | 401, both cookies cleared, a warning in the log |
| unknown, revoked, expired, or the account suspended or gone | refused, nothing changes | 401, both cookies cleared |

**The reading of "accepted once more" (confirmed).** S5-36 says a token inside the grace is "accepted once more". The schema has nothing to count siblings with, and S5-36 says "no schema change", so it means "accepted again within the 30 seconds": a third tab inside the same 30 seconds also gets a sibling. Every replay after 30 seconds is still treated as theft. You confirmed this reading on 9 November 2026, so there's no change note. `SessionService`'s comment records it.

T-2012 (`RefreshRotationTests`) is the two-tab test. Two threads present the same token at once: one gets `ROTATED` and the other `GRACE_SIBLING`, and the family holds three tokens. Then IF-19's clock moves 31 seconds, the original token is presented again, and the answer is `REUSE_FAMILY_REVOKED` with no live token left in the family; the siblings are refused after that. The same test runs EP-004 over HTTP: 204 with both cookies, then a refused refresh with the full 401 problem body (its `requestId` equal to the `X-Request-Id` header) and both cookies at Max-Age 0.

### 10.7 Roles and permission codes (S5-27 A, permissions 1.8; T-5009)

Two layers, in permissions 1.8's order of checks:
- **the path's role**, in the filter chain: `/api/v1/me/**` any signed-in account, `/patient/**` PATIENT, `/practice/**` DOCTOR, `/admin/**` ADMIN. A wrong role answers 403 FORBIDDEN; no session answers 401;
- **the permission code**, on the service method: `@PreAuthorize("hasAuthority('AGENDA_VIEW')")`. `PermissionCatalog` loads `identity.role_permission` once (the 22 codes of S5-27 A), and the cookie filter gives each request its role's codes as authorities.

**Deny by default** (log 16.2): a path no rule names is refused, 401 without a session and 403 with one. Every slice that adds a public endpoint adds its pattern to `SecurityConfiguration.PUBLIC_PATHS` in the same pull request. Today the list is `/api/v1/auth/**`, `GET /api/v1/me` (it answers "not signed in" without a session, CV-10.3), `/api/v1/guest/**`, health, the API description, Swagger UI and `/error`. Slice 3 adds the guest session on `/api/v1/guest/appointments/**`.

T-5009 (`PermissionTests`) checks the 22 rows, then a probe of each layer: a doctor's `/practice/` call 200, an admin's 403; a patient's own resource 200; and a patient calling a method that needs `AGENDA_VIEW` from a path any account may use: 403 from the method's check, which proves the second layer works on its own.

### 10.8 The ownership pattern (permissions 1.8, section 3; one sample resource)

Ownership is the service's check, after role and permission, and its refusal is **404 NOT_FOUND**, never 403, so a caller can't learn that someone else's resource exists. The pattern every slice copies:

```java
@PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
public Note note(long id) {
    Note note = notes.findById(id).orElseThrow(NotFoundException::new);
    Caller.require().requireOwner(note.ownerAccountId());   // another account: NotFoundException, so 404
    return note;
}
```

`Caller.require()` answers 401 if there's no caller (it can't happen behind the filter chain, but a service called from a job must not assume one). Admins don't get a shortcut here: where an admin may read another account's resource, the slice says so explicitly with its own check. The sample resource is a test probe's note (`WebTestSupport`), because no real owned resource exists before slice 1; T-5009 runs it with the owner (200), another patient (404) and no session (401).

### 10.9 bcrypt 12 (S5-42 b, NFR-SEC-01; T-9008)

The `PasswordEncoder` bean is `BCryptPasswordEncoder(12)`. Slice 1 hashes with it. Because a `JwtDecoder` bean exists, Boot 4.1.1's default user setup backs off, so the log never shows "Using generated security password" (the evidence script checks). T-9008 (`PasswordEncoderTests`) hashes a password and checks that the hash matches `$2a$12$` (or `$2b$`, `$2y$`) followed by 53 characters, and that it verifies.

---

## 11. OP-05 check 4: Modulith verification (T-9002)

*Hours: "OP-05: Modulith verification, constraint names mapped to error codes (items 5 and 6)" (2, 4 and 7 hours), for item 5. Builds T-9002 (NFR-MNT-01, in CI).*

Migrations notes 1.3, section 8, item 5, asks that Spring Modulith's verification passes on the module map. D1 had empty modules, which verify trivially. D3 has real code in identity, scheduling and the shared kernel, so this is the first verification that means something.

**The allowed dependencies are declared in code**, in each module's `package-info.java`, from module map 1.2:

| Module | May use (besides the shared kernel) |
|---|---|
| `shared`, `directory`, `audit` | nothing |
| `identity` | audit |
| `practitioner` | identity, directory, audit |
| `scheduling` | practitioner, identity, directory, audit |
| `search` | scheduling, practitioner, identity, directory |
| `notification` | scheduling, practitioner, identity, directory |

`@ApplicationModule(allowedDependencies = {})` means "none", and `@Modulithic(sharedModules = "shared")` on `SehatiiApplication` lets every module use the shared kernel. Modulith also refuses any use of another module's `internal` package and any cycle, whatever the list says. A slice that needs an arrow the table doesn't have needs a module-map change first, not an edit to `package-info.java`.

T-9002 (`ModulithVerificationTests`, test package `com.sehatii`) is plain `ApplicationModules.of(SehatiiApplication.class).verify()`, with no Spring context, so it takes seconds. It prints the modules it found (`T-9002 modules: …`), so the evidence shows all eight. Modulith reads production classes only, so test helpers can reach into any module.

---

## 12. OP-05 check 5: constraint names mapped to error codes (T-2104)

*Hours: the same row as section 11, for item 6. Builds T-2104.*

Migrations notes 1.3, section 8, item 6: the database's named constraints come back as error codes 1.7's codes, by the constraint's name. Four are mapped in `com.sehatii.shared.ConstraintCodes`:

| Constraint | SQL state | Code |
|---|---|---|
| `appointment_no_overlap_ex` | 23P01 | SLOT_TAKEN (409) |
| `appointment_guest_active_uq` | 23505 | GUEST_ACTIVE_APPOINTMENT_EXISTS (409) |
| `account_email_uq` | 23505 | EMAIL_TAKEN (409) |
| `account_phone_uq` | 23505 | PHONE_TAKEN (409) |

Any other violated constraint is a bug, not a user error: the handler logs it and answers 500 INTERNAL_ERROR (section 13). Each slice that wants another constraint to speak adds a row here, with a test.

**Where the name comes from** (your D3 item 1). `ViolatedConstraint.nameOf(...)` walks the exception's causes to the PostgreSQL driver's `PSQLException` and reads `getServerErrorMessage().getConstraint()`. That's the `n` field of PostgreSQL's error message, sent as a separate field in every language, so `lc_messages` can't change it. It needs the driver at compile scope, so the pom's `postgresql` dependency has lost its `runtime` scope. Hibernate's own `getConstraintName()` isn't used, because Hibernate 7.4.5 doesn't fill it for 23P01 (9.2).

**T-2104** (`ConstraintCodesTests`) proves it on PostgreSQL 17:
1. every mapped name exists in the schema, so a renamed constraint fails the test instead of silently becoming a 500;
2. **the no-lock path** (your D3 item 2): two overlapping appointments for one doctor are saved through the repository, with no advisory lock, the second in its own transaction. The insert fails with SQL state 23P01, the driver names `appointment_no_overlap_ex`, `ConstraintCodes` returns SLOT_TAKEN, and **Hibernate's `ConstraintViolationException` has a null constraint name**, which is the 7.4.5 finding, now proved rather than read;
3. the same no-lock insert through HTTP (a test probe) answers 409 with code `SLOT_TAKEN`;
4. a duplicate email gives `EMAIL_TAKEN` (23505);
5. a violated constraint that isn't mapped (`account_language_ck`) gives no code.

T-3100 still covers the lock path; T-2104 covers the path that skipped it. Between them, the constraint is shown to be the guarantee.

---

## 13. The error handling (CV-09, error codes 1.7; T-9005)

*Hours: "Global error handling: RFC 7807, codes, request id" (2, 3 and 5 hours). Builds T-9005 (NFR-ERR-01).*

### 13.1 Every error is one body

Every error answer, from a controller, the filter chain or Spring MVC itself, is CV-09's problem body with content type `application/problem+json`:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "this slot was just taken",
  "instance": "/api/v1/patient/appointments",
  "code": "SLOT_TAKEN",
  "requestId": "6f1c…",
  "fieldErrors": [],
  "params": {}
}
```

`code` is always one of error codes 1.7's codes, which is what the frontend translates. `detail` is for developers and never carries a stack trace, an SQL statement, a token or contact data.

### 13.2 The request id

`RequestIdFilter` runs first of all filters. It makes a UUID per request, puts it in the `X-Request-Id` response header, in the problem body's `requestId`, and in the log's MDC as `requestId` (D4's log format prints it). A user's screenshot of an error then finds its log lines.

### 13.3 The codes, generated (S7-15 A)

`com.sehatii.shared.ErrorCode` is generated from error codes 1.7 by `tools\step7-d3_v1.0\gen_error_codes.py`: the 78 catalog codes plus the 6 generic field codes (REQUIRED, TOO_LONG, TOO_SHORT, INVALID_FORMAT, OUT_OF_RANGE, NOT_ALLOWED), 84 in all. Each carries its kind (a top-level code, a field code, or both) and its HTTP status. Nobody edits it by hand: when error codes changes, rerun the script and commit the result.

```powershell
cd $docs
python -I tools\step7-d3_v1.0\gen_error_codes.py docs\03-api\error-codes_v1.7.md "$repo\backend\src\main\java\com\sehatii\shared\ErrorCode.java"
```

It refuses to write if section 2 of the catalog doesn't have 78 codes, so a changed catalog is noticed, not half-generated. (If `python` isn't on your path, `py -3` is the Windows launcher's name for it.)

A service refuses by throwing a `CodedException` with a top-level code (S7-15 A): a module's own subclass, like `SlotTakenException`, or `CodedException.of(ErrorCode.VERSION_CONFLICT, "…")` where a subclass adds nothing. The constructor refuses a field-only code, so a refusal can't carry a code the frontend only expects inside `fieldErrors`. `NotFoundException` (404) and `RateLimitedException` (429) are the two shared ones.

### 13.4 What maps to what (`ApiExceptionHandler`)

| Thrown | Status and code |
|---|---|
| `CodedException` | the code's status (error codes 1.7); `RateLimitedException` adds `Retry-After` |
| Bean Validation on a request body | 400 VALIDATION_FAILED, one `fieldErrors` entry per field: `@NotNull`, `@NotBlank`, `@NotEmpty` → REQUIRED; `@Size` → TOO_LONG with `{max, unit: CHARACTERS}` or TOO_SHORT with `{min}`; `@Email`, `@Pattern` → INVALID_FORMAT; `@Min`, `@Max` and the other range checks → OUT_OF_RANGE; anything else → NOT_ALLOWED |
| An unreadable body (bad JSON, a wrong type) | 400 VALIDATION_FAILED |
| A path or query value of the wrong type | 400 VALIDATION_FAILED, the parameter marked INVALID_FORMAT |
| A database constraint (section 12) | its mapped code, or 500 INTERNAL_ERROR logged with the constraint's name |
| No session on a protected path | 401 NOT_AUTHENTICATED (the filter chain's entry point) |
| A wrong role, or a failed `@PreAuthorize` | 403 FORBIDDEN (401 if there's no session at all) |
| A missing or wrong CSRF header | 403 CSRF_INVALID |
| An unknown path | 404 NOT_FOUND |
| A wrong method, an unsupported media type, an unacceptable `Accept` | 405, 415 or 406 REQUEST_NOT_SUPPORTED |
| Anything else | 500 INTERNAL_ERROR; the exception is logged with the request id, and the body says nothing about it |

T-9005 (`ProblemDetailsTests`) checks one of each against test probes: a body with three invalid fields (three field codes with their params), an unreadable body, a coded 409, an unknown path, a DELETE where only GET exists, and an exception that must become a plain 500. Each body has every CV-09 field, the problem content type, and a `requestId` equal to the header.

### 13.5 The test probes, and two notes for D5 and D6

The web tests share one helper, `WebTestSupport` (test package `com.sehatii`): a `@Primary` clock the tests can move, accounts created through JDBC, session cookies for them, and probe endpoints under `/api/v1/me/t-…`, `/patient/t-…` and `/practice/t-…` that exist only in tests. They're how step 7 tests security and errors before any real endpoint exists. Every web test imports the same two configurations, so Spring reuses one context, and one postgres:17 container, across all of them.

- **For D5 (done, 23.6):** the contract check (T-9001) compares the running backend's operations with the contract, so its test must not import `WebTestSupport`, or the probes would appear as operations outside the contract.
- **For D6 (done, 28)** (your D3 item 3): a test class with a different `@Import` set gets its own Spring context, and until D5 each context started its own postgres:17 container (T-2101, T-2103 and T-3100 each did). Test plan 1.1, section 5, asks for one container per run. D6's base classes hold the container in one static place shared by every context, so a run starts it once.

---

## 14. The limiter (log 16.4, security summary 1.2, section 5; T-9004)

*Hours: "Rate limiter (Bucket4j), 429 with Retry-After" (1.5, 2.5 and 4 hours). Builds T-9004's mechanism (C8-06).*

`RateLimit` (shared kernel) lists the limits of security summary 1.2, section 5, each as token-bucket bandwidths: login 5 per minute per IP and per account; the OTP 1 per 60 seconds and 5 per hour per phone; guest booking 3 per hour per phone and 10 per hour per IP; search 60 per minute per IP; password reset 3 per hour per email; password change 5 per minute per account; the doctor application 3 per hour per IP; email verification 1 per 60 seconds and 5 per hour; the assistant 10 per minute per IP. The refill is gradual (Bucket4j's greedy refill: 5 per minute is one more every 12 seconds), which is what the library check showed in D1.

`RateLimiter.consume(limit, key)` takes one token from that limit's bucket for that key, and throws `RateLimitedException` with the wait in seconds (at least 1) when it's empty. The handler answers **429 RATE_LIMITED with `Retry-After`**. The key is the caller's choice: an IP, an account id, a phone in E.164, an email in lower case. The buckets live in memory, in one map of at most 10,000 entries that drops the least recently used. That fits one backend instance (log 16.4's monolith); a restart forgets them, which costs nothing worse than a fresh allowance.

Each endpoint calls its limit in its own slice: work-plan 1.2, section 2.2, keeps "the nine limits' configuration and their tests" in slice 1, and C8-06 proposes splitting T-9004 into this mechanism test plus per-slice cases. T-9004 here (`RateLimitTests`) calls a probe limited by `LOGIN_PER_IP` five times (204 each), then a sixth: 429, code `RATE_LIMITED`, and `Retry-After` between 1 and 60. A seventh call with another key still passes.

---

## 15. D3's evidence, the commit, and CI

*Hours: a clean run goes under section 10's row; time spent fixing a failure goes under the row of the section that failed.*

**On your machine** (Docker Desktop running, 10.1 done):

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d3_v1.0\run-d3-evidence.ps1" -Repo $repo
```

It replaces D2's script and runs, in order:
1. the versions, the files D3 needs, and **the BOM check** on every source file of `backend\`;
2. the ports, then Compose (`sehatii-skeleton`) on a fresh volume of this project only, printing what it removes first;
3. `check-pins.ps1`, with `RETRY` (not `FAIL`) if a registry didn't answer;
4. `mvnw verify`, with one PASS or FAIL line per catalog test: T-2101, T-2102, T-2103, T-3100 from D1 and D2, and T-2012, T-2104, T-5009, T-9002, T-9004, T-9005, T-9006, T-9007, T-9008, T-9013 from D3 (fourteen);
5. the library check, and the resolved security jars (`spring-security-*`, `nimbus-jose-jwt`, the driver at compile scope);
6. the dev profile against Compose: health, `/v3/api-docs`, Swagger UI, then over real HTTP: EP-001 answers 204 and sets `XSRF-TOKEN`; EP-004 without the CSRF header answers 403 `CSRF_INVALID`; EP-004 with the header but no refresh cookie answers 401 `NOT_AUTHENTICATED` with a `requestId` equal to the `X-Request-Id` header; and the log has no "generated security password";
7. Flyway's history in the Compose database (still v014: D3 adds no migration);
8. the demo container's health, with the RS256 keys from `backend\.env` (skip with `-SkipDemo`).

It writes `tools\step7-d3_v1.0\d3-result.txt`.

**Then commit and push** to the same draft pull request (S7-11 A):

```powershell
cd $repo
git add backend
git status --short
git commit -m "Step 7 D3: security foundation (CSRF, cookies, RS256, refresh rotation, permissions, ownership), Modulith verification, constraint codes, RFC 7807 errors, rate limiter"
git push
```

CI runs the same `mvnw verify`, so all fourteen tests run on GitHub's runner, T-9002 among them (NFR-MNT-01: Modulith verification in CI).

**What to send back:**
1. `tools\step7-d3_v1.0\d3-result.txt`;
2. the last 30 lines of the `backend` job's "Build and test" step (`Tests run:` and `BUILD SUCCESS`, or the failure);
3. your hours for sections 10 to 15, by row and kind (build or review);
4. your final choice for S7-17 (step7-choices 1.2), and whether 10.6's reading of "accepted once more" is right.

If anything fails, send the same files: the failure is the finding. A compile error is the likeliest first failure, because my session couldn't compile; the error's file and line are enough for me to fix it.

---

## 16. D4's files, logs and masking (S7-09 A; T-9003)

*Hours: "Logging conventions, request id, masking test" (1.5, 2.5 and 4 hours). Log 16.1 here too. Builds T-9003 (NFR-LOG-01, NFR-SEC-06).*

### 16.1 Copy D4's files in

D4's zip has the same two folders as before. `monorepo\` holds the whole `backend\` again, with D4's files added and changed (the delivery message lists them). Nothing is removed. In the documents repository, D4 adds this guide, `step7-choices_v1.3.md` and `tools\step7-d4_v1.0\`. CN-008 stays at 0.4: D4 found no new candidate (the delivery message says what I checked).

**D4 v1.1** holds only what changed after D4's first run: three backend files (`EventResubmissionJob.java`, `application.yml`, `SchedulerFoundationTests.java`), this guide (0.6), `step7-choices_v1.4.md`, `CN-008_v0.5.md` and `tools\step7-d4_v1.1\`. Copy it over D4 with the same two `Copy-Item` lines, using v1.1's unzipped folder as `$d4`.

```powershell
$repo = 'C:\path\to\sehatii'
$docs = 'C:\path\to\logs_and_files_sehatii'
$d4   = 'C:\path\to\the\unzipped\D4'                # the folder that holds monorepo\ and logs_and_files_sehatii\
cd $repo; git switch feature/s7-skeleton; git pull
git status --short                                   # must print nothing: commit or stash any local edit first
Copy-Item -Path "$d4\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d4\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\backend\src\main\java\com\sehatii\identity\internal\application\FirstAdmin.java", "$docs\tools\step7-d4_v1.1\run-d4-evidence.ps1"
```

The last line must print `True` twice. **For the demo profile**, put your own first admin in `backend\.env` now, if it isn't there yet (`SEHATII_FIRST_ADMIN_EMAIL=` and `SEHATII_FIRST_ADMIN_PASSWORD=`, at least 8 characters). The demo refuses to start on an empty database without them (19.2). The evidence script prints whether both are set, never their values. Its own run still passes without them, because the dev run before it creates the dev profile's throwaway admin in the same database.

### 16.2 Two formats: readable in dev, JSON everywhere else

| Profile | Console format | The request id |
|---|---|---|
| dev | Boot's readable pattern | In brackets after the thread name, from `logging.pattern.correlation: "[%X{requestId:-}] "` (empty outside a request) |
| test, demo | JSON, one object per line: Boot 4.1.1's Elastic Common Schema format (`logging.structured.format.console: ecs`) | A field of every line logged inside a request: `"requestId":"…"`, because the ECS format writes the whole MDC |

`RequestIdFilter` (D3, 13.2) puts the id in the MDC. So one id ties together a user's screenshot of an error (the problem body's `requestId`), the response's `X-Request-Id`, and every log line of that request. A JSON line looks like this, shortened:

```json
{"@timestamp":"2026-11-09T22:31:25.4Z","log":{"level":"WARN","logger":"…AuthController"},"process":{"pid":1,"thread":{"name":"http-nio-8080-exec-3"}},"service":{"name":"sehatii-backend"},"message":"Refresh token reuse: family revoked (…)","requestId":"aa99b8d2-…","ecs":{"version":"8.11"}}
```

### 16.3 Masking means the value is never logged (S7-09 A)

Log 16.6 and 16.9 forbid tokens, OTPs, passwords and personal data in the logs, except log 9.7's one SMS line in dev. S7-09 A rules out a masking filter that rewrites messages. The values are simply never passed to a logger, and T-9003 catches any that slip through. Three rules for every slice:
1. **Log ids, never values.** An account id, an appointment id, a row id: yes. An email, a phone, a name, a token, a code, a password, a reason text: never, not even at DEBUG.
2. **An exception's message can carry values,** so code that logs a caught exception for later reading logs its type, not its message. The job runner does this (18.2). The global handler's "Unexpected error" line keeps the stack trace, because that's what debugging needs. Rule 3 makes that safe for database errors.
3. **The driver drops PostgreSQL's DETAIL line** (`spring.datasource.hikari.data-source-properties."[logServerErrorDetail]": false`, pgjdbc 42.7.13). PostgreSQL's DETAIL quotes the row's values: "Key (lower((email)::text))=(someone@…) already exists". Hibernate logs the driver's message whenever a statement fails, so without this setting every duplicate email would put an email in the log. The constraint's name still comes through, because `ViolatedConstraint` reads the driver's own field (12). T-2104 shows it.

### 16.4 T-9003

`LogMaskingTests` (test package `com.sehatii.shared`) captures everything printed while it runs (Boot's `OutputCaptureExtension`). Security summary 1.2, section 9, item 5, asks for "a login, an OTP and a booking". Login and the OTP are slice 1's, so step 7 runs what exists (C8-06), and slice 1 adds its two:
- a session started and refreshed over HTTP;
- the old refresh token replayed 31 seconds later, which logs the reuse warning;
- a simulated SMS with a six-digit code;
- a booking, and one that skips the lock and is refused by the constraint;
- a duplicate email refused by the database;
- an unexpected 500.

The test then looks for every secret in the captured output:
- the patient's email (both cases) and phone;
- the four tokens;
- the SMS phone and code;
- the test admin's password;
- any `Detail: Key` line.

It also checks the format. Every log line must be one JSON object. The reuse warning and the 500's line must carry the `requestId` of their request, and the SMS line must say "stored" without the text.

---

## 17. The simulated SMS adapter, its panel, and email (log 9.7; S5-20 A; IF-17)

*Hours: "Simulated SMS adapter and email to Mailpit" (1.5, 2.5 and 4 hours). Builds T-4021, T-4022 and T-5010. The catalog has them in slice 1, and CN-8 candidate C8-02 moves them to S7, where S7-06 A put the two endpoints.*

### 17.1 IF-17 and the adapter

`com.sehatii.shared.SmsGateway` is IF-17: `void send(String phoneE164, String text)`, outbound only. It's in the shared kernel, so identity (the OTP, slice 1) calls it without depending on notification (rule N-1). Notification's `SimulatedSmsGateway` implements it as S5-20 A decided:
- every message goes into a list in memory: the newest first, the last 500 kept (security summary 1.2, section 7);
- each message gets an id from a counter, so EP-021's `afterId` polling works;
- the time is IF-19's clock, truncated to seconds (CV-05);
- nothing goes to the database, and a restart empties the list.

The phone must be E.164 and the text 1 to 500 characters (contract 1.1's `SimulatedSms`). Otherwise the adapter refuses with `IllegalArgumentException`, which is a caller's bug. BR-03's normalization happens before IF-17 (slice 1, libphonenumber).

**The log line** (log 9.7). The dev profile sets `sehatii.sms.log-text: true`, so each SMS is one INFO line with its phone and text. That's how you read an OTP in dev without opening the panel. Every other profile logs `Simulated SMS 42 stored (54 characters)`, and the demo script checks that no SMS text is in the demo's log.

### 17.2 The panel: EP-021 and EP-022

`SimulatedSmsController` (notification, internal) answers both, as contract 1.1 says:
- **EP-021** `GET /api/v1/dev/sms-messages` returns `{"items": [{id, at, phone, text}, …]}`, newest first and at most 200 (the contract's `maxItems`). `afterId` returns only newer messages, for SHR-13's polling (S4-60). `phone` returns only that exact E.164 number. `afterId=-1` answers 400 VALIDATION_FAILED with `afterId` / OUT_OF_RANGE, and `afterId=abc` with `afterId` / INVALID_FORMAT. D4 adds the handling of Spring MVC 7's parameter validation to the global handler for that, so it works for every slice's query parameters.
- **EP-022** `DELETE /api/v1/dev/sms-messages` empties the list and answers 204. The counter goes on, so a client polling with `afterId` misses nothing new.

### 17.3 Who may call it, per profile (permissions 1.8)

| Profile | `sehatii.dev-tools` | `/api/v1/dev/**` |
|---|---|---|
| test, and any profile but dev and demo | `OFF` | 404 NOT_FOUND for everyone, before CSRF and the session (permissions 1.8, section 1, check 1: "the path exists in this profile") |
| dev | `OPEN` | Anyone, a visitor included ("dev: anyone"). The DELETE still needs the CSRF header |
| demo | `ADMIN` | The `SIMULATED_SMS_VIEW` code, which only the admin role holds: 401 NOT_AUTHENTICATED without a session (SHR-13 then sends the visitor to log in), 403 FORBIDDEN for a patient or a doctor ("demo: admin", log 9.7: the demo runs through a public tunnel) |

The setting is read at each request through `com.sehatii.shared.DevTools`. The filter chain has two pieces for it: `DevPathsFilter`, before the CSRF filter, answers the 404 when the tools are OFF; and an authorization rule on `/api/v1/dev/**` decides OPEN or ADMIN. The controller is registered in every profile, so the API description lists both operations everywhere, and D5's contract check sees them. In a profile where the tools are OFF, the chain answers before the controller is ever reached.

The tests switch the mode on the shared test context (`WebTestSupport.MutableDevTools`), so the three modes cost no extra container:
- **T-5010** shows the three modes;
- **T-4021** covers newest first, `afterId`, `phone`, the two 400s, the 500 kept and 200 returned, and the permission per role in the demo mode;
- **T-4022** covers the clear, its CSRF header, and its permission per role.

### 17.4 Email to Mailpit

`EmailSender` (notification, internal) sends one message to one recipient through Spring's `JavaMailSender`, as UTF-8 plain text plus HTML in a `multipart/alternative` part. That's log 9.5's "a subject and a body, plain text plus a simple HTML version"; S5-38's templates and their shared HTML layout are slice 9's. The sender address is `sehatii.mail.from`, which defaults to `Sehatii <no-reply@sehatii.local>`; you can set your own with `SEHATII_MAIL_FROM` in `.env`. In dev and the demo the server is Mailpit (Compose, SMTP 1025, web UI on http://localhost:8025). Later, a real server needs only the `SPRING_MAIL_*` settings (security summary 1.2, section 6).

The class only sends, or throws `MailException`. The retries at 1, 5 and 30 minutes belong to the dispatcher (JB-01, slice 9; FR-NTF-08, S5-32 B), and nothing here logs an address or a body.

`EmailSenderTests` (no catalog row: the catalog's email tests come with slice 9) starts its own Mailpit container, the same v1.33.0 Compose pins, and sends a message with an Arabic and French subject. It then asks Mailpit's API what arrived: the sender, the recipient, the exact UTF-8 subject, and both the text and the HTML part with the right-to-left paragraph. It needs no Spring context, so it costs only Mailpit's start.

---

## 18. The scheduler foundation and JB-09 (S5-41; S7-14 B)

*Hours: "Scheduler foundation (fixed delay, small pool, "now" as a parameter)" (1.5, 2.5 and 4 hours), JB-09 included (S7-14 B: "about half an hour of work inside D4's scheduler row").*

### 18.1 The settings (S5-41; job catalog 1.1, section 1)

`SchedulingConfiguration` (shared kernel, internal) turns on Spring's `@Scheduled`. Every job follows job catalog 1.1's rules:

| Rule | How |
|---|---|
| A job never overlaps itself (rule 5) | Each job uses `fixedDelay` (or `fixedDelayString`), never `fixedRate` |
| A slow job doesn't hold up the dispatcher | A pool of 3 threads, `spring.task.scheduling.pool.size: 3` |
| Cron times are Algeria's | `zone = "Africa/Algiers"` on every cron job (IF-19's `Clock.ZONE`) |
| One backend, no distributed lock (rule 6) | Nothing to configure |
| "Now" is a parameter (rule 3) | The job reads `clock.now()` once and passes it to its query; never the database's `now()` |
| No job runs behind a test's back | `sehatii.scheduling.enabled: false` in the test profile turns `@EnableScheduling` off. A job test calls the job's method with the clock it set (the T-6xxx rows, "fixed Clock") |
| Nothing else turns the scheduler on | `spring.modulith.moments.enabled: false` in every profile (D4 v1.1). `spring-modulith-starter-core` brings Spring Modulith Moments, whose auto-configuration carries its own `@EnableScheduling` and publishes hourly and daily "time passed" events. Nothing in Sehatii uses them (IF-19 is the time source, S5-41 the scheduler), and D4's first run found the scheduler on in the test profile because of it |

At startup the backend logs one line with every scheduled job, for example `Scheduler: 1 job(s): [EventResubmissionJob.run every PT10M]`. The evidence script reads it.

### 18.2 `Jobs`: one transaction per row (rules 2 and 4)

`com.sehatii.shared.Jobs` is what every slice's job uses. The job selects the ids of its due rows, at most `Jobs.BATCH` (100), then calls `jobs.forEachRow("JB-02", ids, id -> …)`. Each row runs in its own new transaction. A row that throws rolls back alone and is logged with the job name, the row id and the exception's type (not its message, 16.3); the job goes on with the next row, and the row, still due, is tried again on the next run. The row's own update repeats the selection's condition (S5-37 A), so a row someone else changed first touches zero rows. That's what makes every job idempotent.

`SchedulerFoundationTests` (no catalog row: each job's test comes with its slice) runs three rows where the second fails, and finds the first and third committed and the second rolled back. It also checks the settings, both switches (ours and Moments'), that nothing is scheduled in the test profile, and JB-09's schedule.

### 18.3 JB-09: failed event publications, every 10 minutes (S7-14 B; C8-10)

`EventResubmissionJob` (shared kernel, which owns V014's table) runs every 10 minutes with a fixed delay, the first time 10 minutes after startup. It calls Spring Modulith's `resubmitIncompletePublications(...)`, which reads only `FAILED` publications, never one still in flight. The restart keeps covering a crash (7.2); JB-09 covers a listener that failed while the application kept running. Its job catalog row is CN-8 candidate C8-10, and its number, JB-09, is confirmed (10 November 2026).

**The 10 minutes are applied by JB-09 itself** (D4 v1.1). D4's first run showed JB-09 resubmitting a publication that had failed seconds earlier. Reading Modulith 2.1.1's source explains it. `withMinAge` becomes a `PUBLICATION_DATE < now - 10 minutes` condition (measured on the `java.time.Clock` bean, which is IF-19's, so the clock wasn't the cause), and the JDBC repository builds the query like this:

```sql
SELECT ... FROM event_publication
 WHERE STATUS = 'FAILED' OR (STATUS IS NULL AND COMPLETION_DATE IS NULL)
   AND PUBLICATION_DATE < ?
```

AND binds tighter than OR, so the date limits only the second branch, and every `FAILED` publication comes back, however young. Modulith 2.1.2 (tag of 16 October 2026) adds the parentheses: GH-1942, "Apply the publication date reference to failed publications in the JDBC and JPA repositories". Until the version moves (S7-21), JB-09 passes a filter as well: keep only publications whose `publication_date` is before IF-19's `now - 10 minutes`. Modulith applies the filter before it marks a publication resubmitted, so a young one stays `FAILED` and untouched until a later run. On 2.1.2 the filter changes nothing. "Older than 10 minutes" is counted from the publication, as Modulith counts it, not from the last failure. With a run every 10 minutes, that difference is at most one run.

The shared test clock wasn't the cause either, as the review chat asked. Every test class that moves it resets it in `@AfterEach` (RefreshRotationTests, JwtTests, LogMaskingTests, EventPublicationTests). In any case, an offset moves the stored `publication_date` and JB-09's "now" together, so it can't make a seconds-old publication look 10 minutes old.

T-2103 gains a second half. A second event's listener fails while the application keeps running. JB-09 leaves the publication alone while it's younger than 10 minutes; after IF-19's clock moves 11 minutes, JB-09 submits it again, and it's delivered and deleted. T-2103 now shares the web tests' context (the movable clock is there), so it no longer starts its own container.

---

## 19. The seed check and the first admin

*Hours: "Reference-data seed check, the first admin from configuration (FR-ADM-06's first part)" (0.5, 1 and 2 hours). Builds T-2201 to T-2206 and T-1203.*

### 19.1 The seed check: spike checks 1 to 6 (S7-20 A)

Work-plan 1.2 names a "reference-data seed check" and doesn't say what it is. S7-20 is A (10 November 2026): spike 1.1's checks 1 to 6, which are exactly the seed checks, become JUnit tests now (T-2201 to T-2206, catalog slice S7), with the spike's numbers:

| Test | What V009 to V011 must have seeded |
|---|---|
| T-2201 | 69 wilayas, 5 with a centre |
| T-2202 | 152 communes, each inside its wilaya (the spike only counted; the test also joins) |
| T-2203 | 24 specialties, 70 services, 9 spoken languages |
| T-2204 | 324 labels in each of ar, en and fr |
| T-2205 | 882 synonyms |
| T-2206 | 11 platform settings, 22 role permissions |

They're `SeedChecksTests` (test package `com.sehatii`). A change to a seed CSV that changes a count fails here first. The other 35 spike checks (T-2207 to T-2241) moved in with D6's test setup (29). The spike's own script stays frozen as step 5's evidence.

### 19.2 The first admin (AC-07; CN7-12)

`FirstAdmin` (identity, application layer) runs once at startup, after Flyway. If an account with role ADMIN exists, it does nothing and doesn't read the two values at all, so the demo can drop them once its admin exists. Otherwise it:
1. checks `SEHATII_FIRST_ADMIN_EMAIL` and `SEHATII_FIRST_ADMIN_PASSWORD`. Both must be set, the email must look like one and be unused (BR-02), and the password must have 8 characters to 72 bytes (log 4.7). If anything is wrong, **the start fails** with a message that names the variable, never its value;
2. creates the account in one transaction, as AC-07 lists:
   - role ADMIN, status ACTIVE;
   - the password hashed with bcrypt 12;
   - `setup_completed_at` and `email_verified_at` set;
   - no names, no phone;
   - the `channel_preference` row with both channels on (S5-28 A);
   - no setup link, no EV-06, no email;
3. logs `First admin (AC-07): admin account 7 created from configuration, set up, no link`, with the id only.

The account's language: AC-07 doesn't name one, and the column is required. D4 uses `en` (S7-19 A, 10 November 2026), and the admin changes it with EP-015 (`PUT /me/language`).

The values per profile are CN7-12's:
- dev and test carry throwaway ones (`admin@dev.local`, `admin@test.local`);
- the demo takes both from `backend\.env` through Compose;
- the base file has none.

T-1203 (`FirstAdminTests`, test package `com.sehatii.identity.internal.application`) has two parts. The integration part reads what the test context's start created and checks every column above, then runs the initializer again and finds still one admin and no link. The unit part uses mocks for what a running application can't reach twice. With no admin, each missing or invalid value stops the start with the right message, and an already used email does too, all without writing anything. With an admin, blank values are fine.

---

## 20. OP-05 check 6: Flyway's settings and the checksum refusal (T-2102)

*Hours: "OP-05: Hibernate 7.4.5 validate across schemas, Flyway settings, the checksum refusal (items 3 and 4)" (2, 3 and 6 hours), for item 4. Item 3 was D2's (section 8). Builds T-2102's second half.*

Migrations notes 1.3, section 8, item 4 asks three things: `spring.flyway.locations`, the history table in `public`, and that the app refuses to start on a checksum mismatch. The first two have been checked since D1 (T-2102's first half: 14 migrations, the history in `public`). The third is new.

Boot starts the application by calling `migrate()` on the Flyway it configured, and validate-on-migrate is on (Boot's default, which `application.yml` keeps). So T-2102's second method:
1. takes that same configuration and migrates a fresh database on the same PostgreSQL 17 (14 migrations);
2. changes the checksum of V014's row in its history, as an edited migration file would;
3. calls `migrate()` again, as the next start would.

Flyway refuses with "checksum mismatch … 014", so the application doesn't start. The test then drops its database.

The rule this protects (S5-13 A, 4.2): **a migration that has run anywhere is never edited.** A change is a new migration with the next number.

**With this, all six OP-05 checks are built**, in work-plan 1.2's risk order:

| Check | Section |
|---|---|
| 1. The event publication table and its redelivery | 7 |
| 2. Hibernate `validate` | 8 |
| 3. The lock test | 9 |
| 4. Modulith verification | 11 |
| 5. Constraint names | 12 |
| 6. Flyway's settings and the checksum refusal | 20 |

---

## 21. The demo behind the tunnel and the proxy (deployment 1.0; S7-18 A)

*Hours: "Docker Compose (PostgreSQL 17, Mailpit), profiles dev, test and demo, environment variables" (2, 3 and 5 hours), the demo profile's part.*

**Why it's needed.** In the demo, the browser talks HTTPS to the tunnel, the tunnel's agent on the laptop talks HTTP to the reverse proxy, and the proxy talks HTTP to the backend (deployment 1.0, section 1; log 16.6: TLS ends at the tunnel). So the backend sees plain HTTP from a local address. That causes two problems:
- `request.isSecure()` is false, so the cookies lose `Secure` (CV-10.1, T-9007);
- `request.getRemoteAddr()` is the proxy's address, so every visitor would share one rate-limit bucket (log 16.4) and one audit IP (log 11.3).

The proxy sends the truth in `X-Forwarded-Proto` and `X-Forwarded-For`, and deployment 1.0 says "the backend trusts that header only from the proxy".

**How** (`application-demo.yml` and `compose.yaml`; S7-18 A, 10 November 2026):
- `server.forward-headers-strategy: native` makes Boot add Tomcat's `RemoteIpValve`.
- `server.tomcat.remoteip.internal-proxies` is the list of addresses whose headers are believed. The default is `127.0.0.0/8, ::1/128, 172.16.0.0/12`: loopback, which covers the proxy and the tunnel's agent on the laptop, and Docker's own networks, which is how the laptop reaches a container. You can override it with `SEHATII_TRUSTED_PROXIES`.
- From a trusted peer, the valve takes the scheme from `X-Forwarded-Proto` and the client's address from the rightmost entry of `X-Forwarded-For` that isn't a trusted proxy. So an address a visitor puts in their own `X-Forwarded-For` doesn't count, as long as the tunnel appends the real one. A peer that isn't trusted has its headers ignored.
- **The backend's port is published on 127.0.0.1 only** (`"127.0.0.1:8080:8080"`), so nothing on the network can reach it to send headers. Only processes on the laptop can.

Then `isSecure()` is true behind the tunnel, cookies are Secure, and the rate limits and the audit see the visitor's address. A slice that rate-limits per IP uses `request.getRemoteAddr()`, nothing else.

**What D4 checks, and what it can't.** The demo part of the evidence script sends `GET /api/v1/auth/csrf` from the laptop twice. Plain, `XSRF-TOKEN` must not be Secure. With `X-Forwarded-Proto: https` (as the proxy will send), it must be Secure. The script also checks that the port is bound to 127.0.0.1 only. That proves the valve is on and trusts the local path. It can't prove anything about the real tunnel and proxy, whose products deployment 1.0 leaves to step 10. Since v1.1 the script also prints the Compose network's gateway, which is how the laptop usually appears to the backend. If the Secure check fails and the gateway is outside the trusted list (Docker Desktop's 192.168.65.x, say), the list in `application-demo.yml` gets that range, as you said with S7-18 A. **Step 10 checks it live**: through the tunnel, the cookies must be Secure, and two visitors must land in different rate-limit buckets. If the proxy ends up inside Compose, step 10 narrows `SEHATII_TRUSTED_PROXIES` to its address. Dev needs none of this: Vite's proxy keeps one origin, and everyone is 127.0.0.1 there.

---

## 22. D4's evidence, the commit, CI, and the pull request

*Hours: a clean run goes under section 16's row; time spent fixing a failure goes under the row of the section that failed.*

### 22.1 Run it

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d4_v1.1\run-d4-evidence.ps1" -Repo $repo
```

It replaces D3's script and runs, in order:
1. the files, the two first-admin variables (set or not), the BOM check;
2. Compose on a fresh volume (`sehatii-skeleton` only);
3. the pins;
4. `mvnw verify`, with one line per catalog test: 25 of them (22 S7 rows, plus T-4021, T-4022 and T-5010). Six come from one class (T-2201 to T-2206) and three from another, so those lines are read per test method. Two more lines have no catalog id: the email to Mailpit, and the scheduler foundation;
5. the library check and the resolved jars;
6. the dev profile:
   - D3's security checks;
   - the SMS panel open (200; DELETE without the header 403 `CSRF_INVALID`; with it 204);
   - the first admin's line, the scheduler's line with JB-09, and no admin password in the log;
7. the Compose database: Flyway at v014, and exactly one admin (ACTIVE, set up, verified, bcrypt 12, both channels on, no link);
8. the demo container:
   - health;
   - the panel 401 without a session;
   - `Secure` only with `X-Forwarded-Proto: https`;
   - the port on 127.0.0.1;
   - JSON log lines, with no SMS text in them.

It writes `tools\step7-d4_v1.1\d4-result.txt`. Since v1.1 it removes the previous build's jar before `mvnw verify` and skips the dev and demo steps when verify fails, so they can't run an older build again. The `TerminatingError(Invoke-WebRequest)` lines while the backend starts are the script polling health; they're expected.

### 22.2 Commit and push

```powershell
cd $repo
git add backend
git status --short
git commit -m "Step 7 D4: logs and masking, simulated SMS and panel, email, scheduler and JB-09, seed check, first admin, OP-05 check 6, demo forwarded headers"
git push
```

### 22.3 The pull request leaves draft (S7-11 A)

S7-11 A keeps the migrations off `main` until all six OP-05 checks pass. With D4 they're all built. When `d4-result.txt` shows every line PASS, CI is green on the push, and the review chat has accepted D4:
1. mark pull request 1 **Ready for review** on GitHub;
2. merge it with your usual method once `backend` is green. A merge commit keeps D1 to D4 as separate commits on `main`, which helps the report;
3. start D5 on a fresh branch:

```powershell
cd $repo
git switch main
git pull
git switch -c feature/s7-contract-check
```

**Done** (your message of 10 November 2026): pull request 1 squash-merged into `main` as 998a7dd. D5 starts on `feature/s7-contract-check` (23.1).

### 22.4 What to send back

1. `tools\step7-d4_v1.1\d4-result.txt`;
2. the last 30 lines of the `backend` job's "Build and test" step;
3. your hours for sections 16 to 22, by row and kind;
4. your final choice for S7-21 (step7-choices 1.4);
5. whether the pull request was merged, and the merge commit, if it was.

If anything fails, send the same files: the failure is the finding.

---

## 23. springdoc and the contract check (T-9001)

*Hours: "springdoc and the check against `openapi.yaml`" (2, 4 and 8 hours). Builds T-9001 (NFR-TST-01, NFR-DOC-01).*

### 23.1 A new branch, then D5's files

D4 is on `main` (pull request 1, squash-merged as 998a7dd). D5 starts a new branch from `main`, as 22.3 said:

```powershell
$repo = 'C:\path\to\sehatii'
$docs = 'C:\path\to\logs_and_files_sehatii'
$d5   = 'C:\path\to\the\unzipped\D5'                # the folder that holds monorepo\ and logs_and_files_sehatii\
cd $repo
git switch main
git pull
git switch -c feature/s7-contract-check
Copy-Item -Path "$d5\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d5\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\backend\src\test\java\com\sehatii\ContractCheckTests.java", "$repo\README.md", "$docs\tools\step7-d5_v1.0\run-d5-evidence.ps1"
```

The last line must print `True` three times. D5's `monorepo\` holds the whole `backend\` again, plus `.github\workflows\backend.yml` and the root `README.md`. That README **replaces the placeholder** you created with the monorepo on 5 November: read the diff before you commit it.

### 23.2 springdoc says what the code does

springdoc builds `/v3/api-docs` (and Swagger UI) from the controllers. Two things make that description honest enough to compare with the contract.

**The produced media type.** Without a setting, springdoc writes `*/*` for every response body. `springdoc.default-produces-media-type: application/json` in `application.yml` makes it `application/json`, as the contract says.

**The success status.** springdoc reads it from `@ResponseStatus`, else from an `@ApiResponse`, else it assumes 200. A `ResponseEntity.noContent()` in the method body is invisible to it. So D5 adds:
- `@ResponseStatus(NO_CONTENT)` on EP-001 `getCsrfToken` and EP-005 `logout`, which now return `void`, because their answer is always 204;
- `@ApiResponse(responseCode = "204", content = @Content)` on EP-004 `refreshSession`, whose answer is 204 or a 401 problem;
- `@Parameter(hidden = true)` on EP-001's `CsrfToken` argument, which Spring Security supplies, not the client.

EP-022 already had `@ResponseStatus(NO_CONTENT)`, and EP-021 answers 200 by default.

**The rule for every slice:** an endpoint says its success status in one of those two ways, and its method's name is the contract's `operationId`, because springdoc uses the method's name. T-9001 catches a slice that forgets either.

### 23.3 What the check compares (S7-22 A)

The three directions are plan 1.8's (P-19) and test plan 1.1's (section 5):

| An operation that is | Result |
|---|---|
| exposed by the code and not in the contract (by method and path) | **fails**: "exposed, not in the contract" |
| listed in `expected-operations.txt` and not exposed | **fails**: "listed, not exposed" (and a listed id that isn't in the contract fails as "listed, not in the contract", so a typo can't pass) |
| exposed, in the contract, but different | **fails**: "differs" |
| neither listed nor exposed | is filtered out of both sides first, so it fails nothing |

"Different" means the operation's **surface** (S7-22 A, which D5 builds):
- method and path, and operationId;
- the parameters in the path, the query and headers: name, place, required, type and format;
- the request body: required, media types, schema type and schema name;
- the success responses: the 2xx codes, their media types, schema type and schema name. A 204 has no body.

Left out, because something else checks each:
- security: the permission tests T-50xx, and T-5009 for the foundation;
- error responses: every 4xx and 5xx is the one problem body (T-9005), and each API test checks its codes;
- schema contents: the API tests check bodies field by field;
- descriptions, examples, tags and `x-` extensions.

### 23.4 How it works (S7-23 A)

`com.sehatii.contract.ContractCheck` (test sources) is the rule as a plain function of three inputs:
1. the contract: the monorepo's `docs/03-api/openapi.yaml`, which the test reads as `../docs/03-api/openapi.yaml` because Maven runs it from `backend/`;
2. springdoc's description of the running code: `/v3/api-docs`, read through MockMvc;
3. the expected-operations file.

The function returns every problem, one line each, and works in four steps:
1. It checks the listed ids by id: each must be in the contract and exposed.
2. It filters the contract to what's listed plus whatever the code exposes at the same method and path.
3. It cuts both sides down to the surface of 23.3, as two small plain OpenAPI 3.0 documents. springdoc writes 3.1 and the contract is 3.1.0, but the version of the cut-down documents can't cause a difference.
4. **openapi-diff 2.1.7** (S7-07 A) compares them: new, missing and changed operations. For a changed one, the report shows both cut-down operations as JSON. Schema names are compared directly, because openapi-diff compares a referenced schema's contents, not its name.

**The classpath** (S7-23 A). openapi-diff brings swagger-parser, which depends on the javax variants of `io.swagger.core.v3`, while springdoc brings the Jakarta variants of the same packages. The pom excludes the javax ones from openapi-diff (test scope), so swagger-parser runs on springdoc's copies. The evidence script checks that the dependency tree holds none of the javax ones. Every other `@SpringBootTest` passing shows springdoc wasn't disturbed. If either fails, S7-23's fallback B (a separate small project) is the next step.

### 23.5 The expected-operations file

`backend/src/test/resources/contract/expected-operations.txt` holds one operationId per line, with its EP number as a comment. From D5 on it holds the five operations step 7 exposes (S7-06 A; T-9001's catalog row): `getCsrfToken` (EP-001), `refreshSession` (EP-004), `logout` (EP-005), `listSimulatedSms` (EP-021) and `clearSimulatedSms` (EP-022).

**How an operation joins** (test plan 1.1, section 5):
- an operation of tier v1 joins in the pull request that finishes its slice's first pass;
- a v1-at-risk operation joins when it's built;
- a V1-D operation never joins unless restored;
- stretch operations never join.

The line is added in the same pull request as the endpoint, so CI checks both together. An endpoint pushed before its line isn't missed either: being exposed already makes the check compare it with the contract.

### 23.6 T-9001

`ContractCheckTests` (test package `com.sehatii`) shares the plain test context with `SehatiiApplicationTests` (`TestcontainersConfiguration` only), so it starts no container of its own. It never imports `WebTestSupport`, because that adds test-only probe endpoints, which would show as operations outside the contract (13.5's note for D5). It has two methods:
1. **The check itself.** It checks that the file lists the five, compares, and fails with every problem at once. It writes `target/contract-check/report.txt` (a summary line, then the problems or "no problem") and `target/contract-check/code-openapi.json` (what springdoc described).
2. **The check catches each kind of problem.** The real description is changed in memory six ways, and each must be caught:
   - EP-005 removed (listed, not exposed);
   - an extra GET (exposed, not in the contract);
   - EP-021 answering 201 (differs);
   - EP-022 with a required parameter (differs);
   - EP-021's body as another schema (differs in schema names);
   - a typo in the list (listed, not in the contract).

   And with nothing listed, the 220 other operations of the contract fail nothing. This method is what stops the check from passing because it compares nothing.

**Reading a failure.** Open `backend\target\contract-check\report.txt`. Each problem line says what and where. A "differs" line shows the contract's and the code's cut-down operation side by side, and the difference is usually one field. In CI the same report is in the job's summary and in the `contract-check` artifact (24).

---

## 24. CI, complete

*Hours: "CI on GitHub Actions: build, tests, Modulith verification, contract check" (2, 3 and 6 hours).*

With T-9001 in, the `backend` job's one `mvnw verify` runs everything test plan 1.1, section 5, gives the backend job:
- the build;
- the unit, integration, database, concurrency, API, permission and job tests on Testcontainers;
- Modulith's verification (T-9002);
- the contract check (T-9001).

D5 adds two steps after the build, which run whatever the result:
- the `contract-check` artifact: `report.txt` and the code's `code-openapi.json`, kept with the run;
- the report in the job's **summary**, so a failing contract check reads on the run's page without downloading anything.

The workflow's trigger already includes `docs/03-api/openapi.yaml`, so a new contract version runs the check. `backend` stays the one required check on `main`. The frontend job (lint, type-check, Vitest, build) and the on-demand Playwright job belong to the frontend's own workflow, with the same job-level filter (your D1 note); that's step 8's.

---

## 25. The README

*Hours: "README for Windows and Linux" (1, 2 and 3 hours).*

### 25.1 What it covers

The monorepo's root `README.md` is written for anyone with access to the monorepo, the frontend developers included. So it has commands and rules, and no decisions, plans or change history (CN7-11; log 18.1). It covers:
- what is where;
- what to install on Windows and Linux;
- the four free ports;
- running the backend in four commands;
- the URLs that answer, and the dev admin;
- the tests, and what the contract check means for a pull request;
- the demo profile;
- the working rules: protected `main`, UTF-8 without BOM, line endings, `.env` never committed, migrations never edited;
- a table of the usual failures.

It replaces the placeholder README of 5 November.

### 25.2 The fresh-clone check (plan 1.8: "a fresh clone runs in a few minutes by following the README")

This one is by hand, because the README is the script. Do it after the push of 26.2, so the clone has D5:
1. **Delete your dev database first.** A second clone uses the same Compose project, `sehatii-skeleton`, and so the same volume, whose password is your current `.env`'s. The clone's new `.env` wouldn't match (the README's troubleshooting table has this case). It's dev data only, and the evidence script recreates it at every run anyway:
   ```powershell
   cd $repo\backend
   docker compose down -v
   ```
2. **Time it:** from the `git clone` to `Started SehatiiApplication`. In a new folder, follow the README's Windows block exactly, with the branch named:
   ```powershell
   cd $env:TEMP
   git clone --branch feature/s7-contract-check https://github.com/djainecode/sehatii.git sehatii-fresh
   cd sehatii-fresh\backend
   java scripts\GenerateDevSecrets.java
   docker compose up -d
   .\mvnw.cmd spring-boot:run
   ```
3. Open the README's five URLs, and stop with Ctrl+C.
4. Clean up, and give your own checkout its database back:
   ```powershell
   docker compose down -v
   cd $env:TEMP
   Remove-Item -Recurse -Force sehatii-fresh
   cd $repo\backend
   docker compose up -d
   ```

Send the minutes, and anything in the README you had to guess. **D5's result:** Windows about 3 minutes; WSL 2 on Ubuntu 26.04 about 2 minutes, following the README's Linux block, with the Windows Git Credential Manager for the clone (27.1). Both halves are verified.

---

## 26. D5's evidence, the commit, CI, and the pull request

*Hours: a clean run goes under section 23's row; time spent fixing a failure goes under the row of the section that failed.*

### 26.1 Run it

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d5_v1.0\run-d5-evidence.ps1" -Repo $repo
```

It's D4 v1.1's run plus D5's checks:
1. the contract copy: the monorepo's `docs\03-api\openapi.yaml` must be byte for byte this repository's `openapi_v1.1.yaml`, line endings ignored;
2. T-9001's line and its report. That makes 26 catalog tests: 23 of the S7 rows, plus T-4021, T-4022 and T-5010;
3. the swagger classpath;
4. `/v3/api-docs` in the dev run, which must describe exactly the five operations.

The HTTP helper now clears the session's headers after each call. Windows PowerShell 5.1 keeps `-Headers` in a `-WebSession`, which is why D4 v1.1's "DELETE without X-XSRF-TOKEN" got 204 (your diagnosis was right). It writes `tools\step7-d5_v1.0\d5-result.txt`.

### 26.2 Commit, push, and a new pull request

```powershell
cd $repo
git add backend README.md .github
git status --short
git commit -m "Step 7 D5: contract check T-9001 (openapi-diff, both directions), springdoc settings, CI artifact and summary, README"
git push -u origin feature/s7-contract-check
```

Then open a pull request from `feature/s7-contract-check` into `main`. It can be a normal one, not a draft: the migrations are already on `main` (S7-11 A applied to D1 to D4). Merge it when `backend` is green and the review chat has accepted D5.

### 26.3 What to send back

1. `tools\step7-d5_v1.0\d5-result.txt`, and D4 v1.1's `d4-result.txt`, which didn't arrive with your last message;
2. the last 30 lines of the `backend` job's "Build and test" step, and the "Contract check (T-9001)" block of its summary;
3. the fresh clone's minutes (25.2);
4. your hours for sections 23 to 26, by row and kind;
5. your final choices for S7-22 and S7-23 (step7-choices 1.5).

If anything fails, send the same files: the failure is the finding.

---

## 27. A new branch, then D6's files

*Hours: "Test setup: Testcontainers 2.0.5, base classes, the spike checks moved in" (2, 3 and 5 hours), for sections 27 to 29.*

D5 is on `main` (pull request 2, squash-merged as e95515e). D6 starts a new branch from `main`:

```powershell
$repo = 'C:\path\to\sehatii'
$docs = 'C:\path\to\logs_and_files_sehatii'
$d6   = 'C:\path\to\the\unzipped\D6'                # the folder that holds monorepo\ and logs_and_files_sehatii\
cd $repo
git switch main
git pull
git switch -c feature/s7-test-setup
Copy-Item -Path "$d6\monorepo\*" -Destination $repo -Recurse -Force
Copy-Item -Path "$d6\logs_and_files_sehatii\*" -Destination $docs -Recurse -Force
Test-Path "$repo\backend\src\test\java\com\sehatii\WebTestBase.java", "$repo\backend\src\test\java\com\sehatii\SpikeChecksTests.java", "$docs\tools\step7-d6_v1.0\run-d6-evidence.ps1"
```

The last line must print `True` three times. D6's `monorepo\` holds the whole `backend\` again and the root `README.md`; only test sources and the README changed, no main code, no migration, no pom line. `git status` after the copy should show:
- new: `DatabaseTestBase.java`, `WebTestBase.java`, `SpikeChecksTests.java`, `TestSetupTests.java` (all in `backend\src\test\java\com\sehatii\`);
- changed: `TestcontainersConfiguration.java`, `WebTestSupport.java`, and the 19 test classes that now extend a base class;
- changed: `README.md` (the WSL line of 27.1, and one sentence on the base classes).

### 27.1 The README's WSL line (your D5 note)

Your fresh clone on WSL 2 needed the Windows Git Credential Manager, because GitHub refuses passwords over HTTPS. The README's "Before you start" says so, with the command.

**Corrected in 0.9** (your D6 note). Your clone worked with `/mnt/c/Program Files/Git/mingw64/bin/git-credential-manager.exe` on Git for Windows 2.55, the current release. GCM's own WSL page (read again on 10 November 2026) puts x64 builds 2.55.x and earlier in `mingw64`, 2.56.0 and later in `ucrt64`, and ARM64 builds in `clangarm64`. D6's README gave `ucrt64` as the normal path and called `mingw64` the old one, which is backwards for today's release. The README now says "depending on your Git for Windows build, it's in `ucrt64/bin` or `mingw64/bin`", finds the file with the `ls` line first, and uses `mingw64` in its example (31.1).

---

## 28. The test setup (test plan 1.1, section 5; S7-24 A, S7-25 A)

The test plan asks for "one PostgreSQL container shared per test run, with each test cleaning its own rows". Until D5 the skeleton had three Spring test contexts and a container in each (13.5). D6 makes it one container and two contexts, and puts the cleaning in place.

### 28.1 One container for the run

`TestcontainersConfiguration` no longer declares the container as a `@Bean` with `@ServiceConnection`. That was Initializr's shape, and it gave one container per context: Spring Boot 4.1.1's `TestcontainersLifecycleBeanPostProcessor` stops a container bean when its context closes, so a bean can't be shared between contexts (I read it at tag `v4.1.1`).

Now the container is a static singleton in a lazy holder: postgres:17, started the first time a context asks for it, stopped by Testcontainers' Ryuk when the test JVM exits. Each context points its datasource at it through a `DynamicPropertyRegistrar` bean, which sets `spring.datasource.url`, `username` and `password`. Spring Framework 7.0.9 registers the initializer that runs these beans in every test context, before any other singleton (I read `DynamicPropertiesContextCustomizer` at tag `v7.0.9`), so the datasource sees the container's address. Surefire runs all test classes in one JVM (the pom keeps its defaults), so "once per JVM" is "once per run".

### 28.2 Two base classes, two contexts (S7-25 A)

| Base class | Context | Who extends it |
|---|---|---|
| `DatabaseTestBase` | `@SpringBootTest`, profile `test`, the container. Gives `jdbc` | T-9001 (the contract check, which must see no probe endpoint), T-2101, T-2102, T-2207 to T-2241 |
| `WebTestBase` | the same plus MockMvc and `WebTestSupport`. Gives `mvc`, `jdbc`, `accounts`, `clock`, `devTools` | every other Spring test, T-3100 included |

The contract check can't share the web context: `WebTestSupport`'s probe endpoints would appear in `/v3/api-docs` as operations outside the contract (13.5, S7-06 A). Hiding them from springdoc with a test-only filter (S7-25 B) would make T-9001 check a filtered description, so D6 keeps two contexts.

**T-3100 moves into the web context.** It had its own context only to replace the clock with a fixed one. Now it stops the shared clock: `MutableClock.fixAt(NOW)`, a new method, and `WebTestBase` starts it again after the test. The slot and "now" are the same as before (2027-01-05 09:00 and 2027-01-04 08:00 UTC).

Two classes don't use Spring and stay as they were: `ModulithVerificationTests` (T-9002) and `EmailSenderTests`, which starts its own Mailpit container.

### 28.3 Each test cleans its own rows (S7-24 A)

With one database for the run, a row one test leaves can change another's result. D6 does three things:
1. **The shared helpers clean up after themselves.** `WebTestSupport.Accounts` remembers every account it creates. After each test, `WebTestBase` deletes them, with their rows in identity's tables (`refresh_token`, `account_link`, `channel_preference`, `patient_profile`, children first). The first admin, created at startup and not by the helper, stays: T-1203 reads it.
2. **The base class puts the shared state back** after each test: the clock to the real time, the developer-tools mode to OFF. The per-class `@AfterEach` methods that did only this are gone (JwtTests, RefreshRotationTests, EventPublicationTests, LogMaskingTests; SimulatedSmsPanelTests keeps its own, which empties the panel).
3. **A test that commits rows another way deletes them in a `finally`.** T-2104, T-2101 and T-3100 already did. Two tests didn't, and do now:
   - T-9003 (`LogMaskingTests`) booked an appointment and ran the lock-skipping probe, and left both rows;
   - T-2103 (`EventPublicationTests`) leaves nothing when it passes, but a failed run would leave incomplete publications. The other context resubmits outstanding publications when it starts (`republish-outstanding-events-on-restart: true`), so it now deletes its two publications in a `finally`.

Database-only checks don't commit at all: the spike checks run in a transaction that rolls back (29).

`TestSetupTests` checks the setup itself (no catalog id, like the scheduler foundation's test): the web context's datasource is the run's container, the accounts helper deletes what it created (sessions included) and leaves the first admin, and the clock stops and restarts. `SehatiiApplicationTests` gets the same container check from the plain context, so the two together show one container.

### 28.4 Writing a test from now on

- A Spring test extends `WebTestBase` or `DatabaseTestBase`, and has no `@SpringBootTest`, `@Import` or `@ActiveProfiles` of its own. Anything else makes a third context. The evidence script fails if a test class has its own `@Import`.
- Use values no other test uses: the helper's accounts, random doctor ids in a range of your own, `UUID`s.
- If the test commits rows outside the helpers, delete them in a `finally`. If it only needs the database, put `@Transactional` on the test and let it roll back.
- A new helper that inserts rows also deletes them. A migration that adds a table pointing at `identity.account` adds it to `Accounts.ACCOUNT_CHILDREN`.

---

## 29. Spike checks 7 to 41 (T-2207 to T-2241)

*Hours: the same row as 27.*

Spike 1.1's checks 7 to 41 are `SpikeChecksTests` (test package `com.sehatii`, on `DatabaseTestBase`), one test per catalog row, named `t2207_…` to `t2241_…`. Checks 1 to 6 have been `SeedChecksTests` since D4 (19.1). The spike's script stays frozen as step 5's evidence. From now on CI runs these on every pull request, so a migration that weakens one of these rules fails the build.

| Tests | What | How |
|---|---|---|
| T-2207 to T-2210 | `directory.normalize_term` on French accents, Arabic alef and ta marbuta, diacritics and tatweel, and the trigram search for "tbib" | a query each, the spike's strings |
| T-2211 | the window exclusion's minute-range expression is in a gist index | `pg_indexes` |
| T-2212 to T-2221 | the window exclusion, the composite FK, the 5-minute step, days off, one CABINET, CLINIC's address, phone-only's number | the spike's practitioner fixtures, then the statement |
| T-2222 to T-2235 | the appointment exclusion (BR-13), the guest limit (BR-07), the idempotency key (CV-12), the row checks (DR-06, BR-35, BR-17) | the rows an earlier check had left, then the statement |
| T-2236 to T-2241 | email case (BR-02), phone reuse, the OWN profile (S5-23 a, FR-ACC-12), the guest profile's language, one live link (BR-06) | the statement |

What changed from the script:
- **Each test stands alone.** The script ran its checks in order in one throwaway database, so check 23 used check 22's row. Each test now makes what it needs first: the fixtures (two doctors, a CABINET and a VIDEO offering, a Monday window) for 12 to 21, and the earlier check's row for 23 to 27, 29 to 31, 36 and 37. A rule that needs two statements (a day off overlapping another) now runs them as two, so the test knows which one was refused.
- **Nothing stays.** Each test runs in a transaction that rolls back (`@Transactional` on the class). An `@AfterTransaction` method checks after every test that none of the spike's rows is left: doctors on accounts 500 and 501, appointments of doctors 900001 to 900006, `@example.dz` accounts, the guest profile's phone.
- **A refusal is checked by its constraint's name too**, not only its SQLSTATE, through the same `ViolatedConstraint` that T-2104 uses. A 23514 from the wrong check can't pass. For example, T-2233 and T-2234 must both hit `appointment_origin_patient_ck`, and T-2232 must hit `appointment_length_ck`.
- **The values are the spike's**: doctors 900001 to 900006, the 2030 dates, the `+2136610000xx` phones, the `@example.dz` emails. No other test commits those. The helper's phones are `+21355…`, its emails `@test.local`, and the other tests' doctors are 2101, 3100, 2 104 000 to 2 105 999 and 9 003 000 to 9 004 999.

**How the statements were checked here.** `tools\step7-d6_v1.0\spike_spec.py` holds checks 12 to 41 as data: the arrange statements, the statement under test, and the expected SQLSTATE. `spike_dryrun.py` runs each check on a database migrated with D6's V001 to V014, in a subtransaction that rolls back, and records the SQLSTATE and the constraint name. On PostgreSQL 16.15 here, all 30 got what they expect, nothing stayed, and checks 7 to 11's queries gave the spike's answers (`spike-dryrun-result.txt`). `spike_genjava.py` wrote the test methods from the same data and the dry run's constraint names, so the Java and the dry run can't drift apart. That's PostgreSQL 16; your run is the evidence on 17.

---

## 30. D6's evidence, the commit, CI, and the pull request

*Hours: a clean run goes under section 27's row; time spent fixing a failure goes under the row of the section that failed.*

### 30.1 Run it

```powershell
powershell -ExecutionPolicy Bypass -File "$docs\tools\step7-d6_v1.0\run-d6-evidence.ps1" -Repo $repo
```

It's D5's run plus D6's checks:
1. **the sources:** `TestcontainersConfiguration` has no `@ServiceConnection` bean left, and no `*Tests.java` has its own `@Import`;
2. **one line per catalog test:** 61 now, the 26 of D5 plus T-2207 to T-2241, each read per method from Surefire's report. The test setup gets its own line;
3. **one container:** Testcontainers must log `Creating container for image: postgres:17` exactly once in `mvnw verify`'s output (Mailpit's container for the email test is separate and not counted);
4. **two contexts:** Spring Boot logs `Started <test class> in N seconds` once per context it starts. There must be 2;
5. **verify's time and totals,** for the record. Expect 75 tests (36 + 35 spike checks + 3 setup checks + 1 container check in T-2102's class). With one container instead of three, verify should not be slower than D5's, despite 39 more tests.

It writes `tools\step7-d6_v1.0\d6-result.txt`.

### 30.2 Commit, push, and a new pull request

```powershell
cd $repo
git add backend README.md
git status --short
git commit -m "Step 7 D6: one postgres:17 container per test run, two base classes, tests clean their own rows, spike checks 7 to 41 (T-2207 to T-2241), README WSL note"
git push -u origin feature/s7-test-setup
```

Then open a normal pull request from `feature/s7-test-setup` into `main`, and merge it when `backend` is green and the review chat has accepted D6.

### 30.3 What to send back

1. `tools\step7-d6_v1.0\d6-result.txt`;
2. the last 30 lines of the `backend` job's "Build and test" step, with its time;
3. your hours for sections 27 to 30, by row and kind;
4. your final choices for S7-24 and S7-25 (step7-choices 1.6);
5. which Git Credential Manager path your WSL clone used (27.1), if you still have it.

If anything fails, send the same files: the failure is the finding.

---

## 31. After D6: the README line, then the end-of-step check

*Hours: work-plan 1.2, section 5, "Your review of step 7's deliveries" (not build). The pull request takes minutes.*

### 31.1 The README's GCM line, one small pull request

`main` is protected, so the corrected line (27.1) goes in through its own pull request. CI's `backend` job looks at the changed files and skips when only the README changed, and a skipped job satisfies the required check.

```powershell
$repo = 'C:\path\to\sehatii'
$d7   = 'C:\path\to\the\unzipped\D7'                # the folder that holds monorepo\ and logs_and_files_sehatii\
cd $repo
git switch main
git pull
git switch -c docs/readme-gcm
Copy-Item -Path "$d7\monorepo\README.md" -Destination "$repo\README.md" -Force
git diff --stat
git add README.md
git commit -m "README: the Git Credential Manager's folder depends on the Git for Windows build"
git push -u origin docs/readme-gcm
```

`git diff --stat` must show `README.md | 2 +-`, and nothing else. Open the pull request into `main` and merge it once the checks report.

### 31.2 The end-of-step check, then the freeze

Step 7's build is done: D1 to D6 are merged (998a7dd, e95515e, 4f0ef15). What's left is the end-of-step check (`docs/05-plan/step7-end-check_v0.1.md`), with CN-8's final draft (`CN-008_v0.6`) and the tools that check it (`tools\step7-end_v1.0\`). The review chat checks them, you give S7-26 to S7-28, and then the freeze applies CN-8, writes this guide as 1.0 and the handoff for slice 1.

Before the freeze, if you can, run the phone library on real numbers (2.2, S7-08 A). It is the one part of the library check that hasn't run, and CN8-13's OP-06 text depends on it.
