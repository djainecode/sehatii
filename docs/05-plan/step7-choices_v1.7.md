# Sehatii: step 7 choices, skeleton

Version 1.7 · 10 November 2026 · step 7, delivery 7 (the end-of-step check) · S7-01 to S7-25 **decided** (0.1 and 1.0 to 1.6 are kept)

These are the choices the skeleton guide needs. Each keeps its problem, options, recommendation and reasons, so this file is the record the log indexes. S7-01 to S7-25 carry their final choices from your messages of 6, 9 and 10 November 2026. The end-of-step check's three choices, S7-26 to S7-28, are in `docs/05-plan/step7-end-check_v0.1.md`, section 8, as step 6's end check held S6-18 and S6-19. Log 19.18 will index all of them at the freeze. The guide is `docs/07-skeleton/skeleton-guide_v0.9.md`.

**What changed from 1.6.** S7-24 is A and S7-25 is A (your message of 10 November 2026, with D6's evidence: 75 tests passed, Testcontainers created exactly one postgres:17 container and Spring started exactly two contexts during `mvnw verify`, and the review chat accepted D6). S7-22 and S7-23 lose the "DRAFT for your markup" tag that 1.6 left on them after they were decided. Nothing else changed.

**What changed from 1.5 (in 1.6).**
- **S7-22 is A and S7-23 is A** (your message of 10 November 2026, with D5's evidence: 46 checks passed, T-9001 reported no problem, the dependency tree held no javax `io.swagger.core.v3` artifact, and the review chat accepted D5). Under S7-22 A, errors and security stay with T-9005, T-9006 and the permission tests.
- **New: S7-24** (how tests stay independent on the one shared database) **and S7-25** (how many Spring test contexts, and how they share the container). Both come from test plan 1.1, section 5's "one PostgreSQL container shared per test run, with each test cleaning its own rows", which the skeleton didn't do yet (your D3 note, guide 13.5).

**What changed from 1.4 (in 1.5).**
- **S7-21 is B** (your message of 10 November 2026). Spring Modulith stays at 2.1.1 and JB-09 keeps its filter. Moving to 2.1.2 is a note for when Boot moves (under S7-21), not a task now.
- **New: S7-22** (what "differs" means in the contract check) **and S7-23** (where the check runs, and how openapi-diff's swagger libraries live next to springdoc's).

**What changed from 1.3 (in 1.4).**
- **S7-18 A, S7-19 A, S7-20 A** (your message of 10 November 2026, with D4's first run). Under S7-18 A, the trusted range gets Docker Desktop's 192.168.65.x if the next run's Secure check shows the laptop arriving from there.
- **New: S7-21,** moving Spring Modulith from 2.1.1 to 2.1.2. D4's first run hit a 2.1.1 bug in the query for failed publications, and 2.1.2 fixes it (GH-1942). D4 v1.1 works around it in JB-09 without changing the version, so this is a choice, not a fix that has to land now.

**What changed from 1.2 (in 1.3).**
- **S7-17 is A** (your message of 9 November 2026, with D3's evidence: every test passed on the first run, and the review chat accepted D3). Your reading of S5-36 is confirmed too: "accepted once more" means accepted again inside the 30 seconds, as S5-36's "no schema change" implies. No change note.
- **New: S7-18** (how the demo trusts the proxy's forwarded headers, your D4 item), **S7-19** (the first admin's language) and **S7-20** (what the reference-data seed check is). D4 builds the recommendation of each, so a different final choice is a small change, named in each.

**What changed from 1.1 (in 1.2).**
- **Final choices: S7-14 B, S7-15 A, S7-16 A** (your message of 9 November 2026, with D2's evidence). S7-14 B is built in D4 with the scheduler foundation, and its JB row is CN-8 candidate C8-10 in `CN-008_v0.4.md`.
- **D2's evidence** (`d2-result.txt`, your second run of 9 November 2026; CI green on commit 894d9e3) confirmed S7-04's table and settings (T-2103), S7-05's service (T-3100: 1 success, 19 SLOT_TAKEN, 0 other) and S7-16's clock, on PostgreSQL 17. The first run's failure was a setup line of T-2103, not a choice (the guide, 7.4).
- **S7-12's detail changed, not its choice** (the note under S7-12). Spring Security's Nimbus encoder and decoder are used as chosen, but through `spring-security-oauth2-jose`, not Boot's resource-server starter, because of the CSRF finding in S7-17.
- **S7-15's shape, as built in D3:** `CodedException` is now a concrete class with a factory (`CodedException.of(code, detail)`) beside the modules' subclasses, and it takes the generated `ErrorCode` enum rather than a string, so a misspelt code can't compile. Still option A.
- **New: S7-17,** how the access cookie is read without losing CSRF.

**What changed from 1.0 (in 1.1).**
- **S7-13 is A, not C** (your correction of 6 November 2026: your message had contradicted itself, fix 4 against fix 6, and I had taken C). The guide lives in `docs/07-skeleton/`, where 0.1 and 0.2 already are, and every later version goes there. This file stays in `docs/05-plan/`. CN-8 candidate C8-07 comes back, in CN-008 0.3.
- **S7-07 is A:** D1's evidence printed `CONTRACT-DIFF PASS` in both directions.
- **Bucket4j is 8.20.0, not 8.23.0.** 8.23.0 isn't on Maven Central: it exists only as a GitHub tag and in the README, which is what 0.1 read. 8.20.0 resolved and passed the library check in your run. From now on, every pinned version is checked on Maven Central or Docker Hub, not on release tags (your rule), by `tools/step7-d2_v1.0/check-pins.ps1` on your machine, because my session can't reach Central.
- **S7-04's open points are settled** by reading Spring Modulith 2.1.1's sources at tag 2.1.1: the property names, the completion mode S5-19 g asks for, and how the table's name is resolved.
- **New: S7-14** (periodic resubmission of incomplete event publications), **S7-15** (how a service reports a refusal with its error code) and **S7-16** (IF-19's shape in code).

**What changed from 0.1 (in 1.0).**
- **Rebased on the step 6 freeze** (`Sehatii_step6_freeze_v1.0.zip`). The references are now plan 1.8, log and cahier 2.7, work-plan 1.2, test plan 1.1, catalog 1.1, traceability 1.6, security summary 1.2 and state diagrams 1.3. 0.1 named CN-7's open candidates C-11 and C-12, which are now the closed decisions CN7-11 and CN7-12.
- **The first admin follows CN7-12** (S7-03, S7-10): the dev and test profiles carry throwaway values, the demo profile and any real environment take both from the environment, and the generator is no longer a source. CN-8 candidate C8-04 is withdrawn.
- **S7-07 says "both directions"**, as plan 1.8's P-19 and T-9001 do. 0.1 said "one way only", which was wrong.
- **S7-13 is C**, so the guide moves to `docs/05-plan/` and C8-07 is withdrawn.
- **Markdown only.** No PDF of this file or the guide (your standing rule).

**What I checked, and how (1.0, with what D1's evidence changed in brackets).** No build ran in my session: Maven Central and start.spring.io are blocked there, and Docker has no daemon. On 6 November 2026 I re-read these from each project's sources on GitHub:
- **Spring Boot 4.1.1** (tag `v4.1.1`, its dependency file and `gradle.properties`) manages Flyway 12.4.0, Hibernate 7.4.5.Final, Spring Security 7.1.1, Testcontainers 2.0.5, the PostgreSQL driver 42.7.13, Spring Framework 7.0.9 and JUnit Jupiter 6.0.3. It manages neither Spring Modulith nor springdoc. Every starter and module the pom names exists at the tag.
- **Initializr** (`start.spring.io`, main branch's configuration) maps Boot `[4.1.0-M1, 4.2.0-M1)` to Spring Modulith 2.1.1 and springdoc 3.2.0. Every dependency id the wrapper script asks for exists there.
- **openapi-diff 2.1.7** exists as a tag, and its pom uses swagger-parser 2.1.31. No jar is published on its GitHub release, so it couldn't run here.
- **libphonenumber 9.0.42:** I re-ran BR-03's examples on the Python port, `phonenumbers` 9.0.42, which shares the same metadata. 0550…, +213550… and 00213550… are accepted as mobiles and all become +213550123456. 0661… and 0770… are accepted, and 0570… and 0750… are refused.
- **The migrations:** V001 to V013 applied on PostgreSQL 16.15 here, and D1's `v012-v013-check.sql` passed 7 of 7. That's a dry run on 16. The evidence on 17 is your run.

Carried from 0.1 in 1.0: Spring Modulith 2.1.1's event-table DDL and property names (re-read from the sources in 1.1), Testcontainers 2.0.5's `org.testcontainers.postgresql.PostgreSQLContainer` (D1's build used it), Bucket4j's builder API (D1's library check passed on 8.20.0; [8.23.0 was the README's version and isn't on Central]), openapi-diff's comparison API (D1's contract-diff check passed), and Boot's `OriginTrackedPropertiesLoader` turning `\n` into a line break (D1's dev run imported `.env` and connected).

**D1's evidence** (`d1-result.txt`, `get-wrapper-result.txt`, `initializr-pom.xml`, and the CI run of pull request 1, all of 6 November 2026) confirmed these versions in a real build: Boot 4.1.1, Spring Framework 7.0.9, Hibernate 7.4.5.Final, Flyway 12.4.0, the PostgreSQL driver 42.7.13, Spring Modulith 2.1.1, springdoc 3.2.0, libphonenumber 9.0.42, Testcontainers 2.0.5, JUnit Jupiter 6.0.3, Jackson 3.1.5 (and 2.21.5 beside it), and Bucket4j 8.20.0. Initializr's own pom for the same dependencies imports `spring-modulith-bom` 2.1.1 through a property and pins springdoc 3.2.0, as S7-04 and C8-03 say.

---

## S7-01 What the code monorepo's `docs/` holds

**The problem.** The frontend developers get access to the code monorepo to open pull requests, and the rule for teammates (log 18.1, CN7-11) says they never get the process, the decisions or the plans. But the backend's contract check (T-9001) and the frontend's generated types and Prism mock both need `docs/03-api/openapi.yaml` in the code monorepo.

**Options.**
- **A. Only the contract,** `docs/03-api/openapi.yaml`. The log, the cahier, the plans, the change notes, the error codes, the conventions and the assistant's test set stay in `logs_and_files_sehatii`.
- **B. The contract plus `error-codes.md` and `conventions.md`,** which a developer reads often. But both carry decision history (markups, CN references, RV and S4 IDs).
- **C. Everything,** as plan 1.7's section 2 read before CN-7.

**Recommendation: A.** It's the only option that keeps the teammates' rule. What a frontend developer needs from the error codes and conventions reaches them as an extract in the kickoff package (S6-06), not as the decided files.

Since the freeze, this is decided above step 7. CN7-11 changed log 17.6, TC-10 and plan 1.8 (P-18) to the same text: the monorepo's `docs/` holds `docs/03-api/openapi.yaml` only. You created the monorepo on 5 November 2026 with the contract, a README, `.gitignore`, `.gitattributes` and `.editorconfig`. S7-01 records that step 7 builds on it.

**Final choice: A** (CN7-11; your message of 6 November 2026).

---

## S7-02 How the stack runs in dev and demo, and the database port

**The problem.** Plan 1.8's step 7 asks for "one port, used consistently by the app, the tests and the README". Log 17.6 says Compose runs the database, the backend and Mailpit. A developer edits and restarts the backend all day, which is slow inside a container. A Windows machine may also have its own PostgreSQL on 5432.

**Options.**
- **A. In dev, Compose runs PostgreSQL and Mailpit, and the backend runs from `mvnw` on the machine. In demo, Compose also runs the backend,** behind a Compose profile `demo`, from a small Dockerfile. PostgreSQL listens on **5433** inside the container too (`postgres -p 5433`, `PGPORT=5433`) and publishes 5433:5433, so every URL says 5433: dev (`localhost:5433`), demo (`postgres:5433`), Compose and the README.
- **B. Everything in Compose, always.** One command, but every code change means a rebuild.
- **C. Spring Boot's Docker Compose support** (`spring-boot-docker-compose`), which starts Compose when the app starts. It's convenient, but it adds behaviour a beginner can't see, and it replaces the datasource settings with its own.

The port is **5433** under every option, on the host and inside the Compose network. 5432 stays free for a local PostgreSQL.

**Recommendation: A, with 5433.** It follows log 17.6 for the demo, keeps the edit loop fast, and makes "one port" literal: no URL anywhere says 5432. The automated tests don't use the Compose database at all. They run on Testcontainers' own postgres:17 (log 16.11, NFR-TST-01, test plan 1.1, section 5), so they need no port. I read plan 1.8's "used by the tests" as "no test depends on the Compose port", and the wording is CN-8 candidate C8-05.

The backend port is 8080 and the API base path `/api/v1`. Both agree with log 17.7.3 (the dev proxy sends `/api` to 8080, or to Prism on 4010), with the kickoff package's `01-setup.md` (the same two targets), and with contract 1.1's servers (`http://localhost:8080` and `http://localhost:4010`, paths under `/api/v1`).

**Final choice: A, with 5433** (your message of 6 November 2026).

---

## S7-03 Where the dev secrets come from

**The problem.** S5-42 c and security summary 1.2, section 6, name the secrets and ask for a `.env.example` without values. Every developer machine needs real values for the RS256 key pair (S5-42 a), the OTP HMAC key (S5-21 b) and the database password. Secrets never go into the repository (log 16.6, NFR-SEC-06). The first admin is a different case since CN7-12. The dev and test profiles carry throwaway first-admin values so CI and a fresh clone start, and the demo profile and any real environment take `SEHATII_FIRST_ADMIN_EMAIL` and `SEHATII_FIRST_ADMIN_PASSWORD` from the environment.

**Options.**
- **A. A small JDK program generates `backend/.env`** (`java scripts/GenerateDevSecrets.java`, Java 21's single-file launcher, nothing to install). It writes six variables (since D2, `application-dev.yml` imports the file, not `application.yml`, so the tests see what CI sees):
  - a 2048-bit RSA pair as PKCS#8 and X.509 PEM;
  - 32 random bytes for the HMAC key;
  - a random database password;
  - Mailpit's host and port.

  It never prints a value, and it refuses to overwrite an existing `.env` without `--force`. The file is ignored by git. Spring imports it (`spring.config.import: optional:file:.env[.properties]`), and Docker Compose reads the same file for its `${...}`. **It doesn't write the first admin** (CN7-12): `application-dev.yml` and `application-test.yml` carry the throwaway pair, and a developer who wants their own adds both lines to `.env`. The demo profile has no default, so the demo takes both from the environment.
- **B. Commit dev-only keys** in a dev profile file. That's simpler, but a committed private key is a habit the demo could inherit by accident.
- **C. Each developer fills `.env` by hand** from `.env.example`, generating the keys however they like.

**Recommendation: A.** It's one command, and nothing secret is ever committed. It uses the JDK, so no `openssl` is needed. The throwaway admin isn't a secret, because it only ever exists in a local or test database, and CN7-12 puts it in the profiles on purpose. So a fresh clone and CI never depend on the generator for it.

**What changed from 0.1** (your fix 1). 0.1's generator also wrote a dev admin with a random password, as the only source. I took it out rather than keeping a second source: with two, a developer can't tell which password the dev database got. If you'd rather the generator also wrote an admin pair, it's one line back, and the profile values still cover CI. `.env.example` now lists every name with no value, including the mail settings, which 0.1 had filled with `localhost` and `1025`. The first-admin pair appears there as two commented names, because a line with an empty value would override the dev profile's value with nothing. 0.1's CN-8 candidate C8-04 (the password variable missing from S5-42 c) is withdrawn: security summary 1.2 lists `SEHATII_FIRST_ADMIN_PASSWORD` since CN7-12.

**Run here** (Java 21, the revised generator, 6 November 2026): it writes the six variables and refuses a second run without `--force`. Read back with `java.util.Properties`, each PEM is a real multi-line PEM, a SHA256withRSA signature made with the private key verifies with the public key, the HMAC key is 32 bytes, and no first-admin line is in the file.

**Final choice: A,** as revised in 1.0 for CN7-12 (your message of 6 November 2026, fixes 1 and 6).

---

## S7-04 Who creates Spring Modulith's event publication table

**The problem.** S5-14 puts the table in `public`, "until the step 7 check says where Modulith wants it". Modulith can create it itself, or our migrations can.

**Options.**
- **A. Our own Flyway migration, `V014__shared__event_publication.sql`,** after V012 and V013. It creates `public.event_publication` with Modulith 2.1.1's v2 columns, and Modulith's own schema initialisation stays off (its default).
- **B. Modulith's initializer** (`spring.modulith.events.jdbc.schema-initialization.enabled=true`), which runs `CREATE TABLE IF NOT EXISTS` at startup.
- **C. The JPA registry** (`spring-modulith-events-jpa`) with Hibernate managing the table.

**Recommendation: A.** The reason is that **Flyway owns all DDL.** Every table of the schema comes from one numbered sequence (S5-13). A table created at startup by a framework would be the only one outside it: in no migration, in no history row, and different between a database that ran the app and one that only ran Flyway. Hibernate's `validate` has nothing to do with it, because it checks only mapped entities and the event table isn't one. C fails the same rule, and puts a framework table under Hibernate.

**What the migration holds,** read from Modulith 2.1.1's `schemas/v2/schema-postgresql.sql` (the v2 structure, the default since `use-legacy-structure` is false):

| Column | Type |
|---|---|
| `id` | `uuid` NOT NULL, primary key |
| `listener_id` | `text` NOT NULL |
| `event_type` | `text` NOT NULL |
| `serialized_event` | `text` NOT NULL |
| `publication_date` | `timestamptz` NOT NULL |
| `completion_date` | `timestamptz` |
| `status` | `text` |
| `completion_attempts` | `int` |
| `last_resubmission_date` | `timestamptz` |

The upstream file also adds a hash index on `serialized_event` and an index on `completion_date`. Modulith's archive table is needed only if the completion mode is "archive". S5-19 g deletes completed publications, so there's no archive table.

**What D2 settled, from Spring Modulith 2.1.1's sources** (cloned at tag 2.1.1, commit 83ce54c, 6 November 2026):
- `spring.modulith.events.republish-outstanding-events-on-restart` (default false; the 1.x name `spring.modulith.republish-outstanding-events-on-restart` is still read as a fallback). D2 sets it true. On startup it calls `resubmitIncompletePublications(__ -> true)`, the same method T-2103 calls.
- `spring.modulith.events.completion-mode`: `update` (the default), `delete` or `archive`. S5-19 g says completed publications go "at completion, through Modulith's own setting", so D2 sets `delete`.
- `spring.modulith.events.jdbc.schema-initialization.enabled` (default false), `spring.modulith.events.jdbc.schema` and `spring.modulith.events.jdbc.use-legacy-structure` (default false, so v2). D2 states the first as false and sets the schema to `public`. Modulith writes the table name unquoted (`EVENT_PUBLICATION`, or `public.EVENT_PUBLICATION` with the schema), so PostgreSQL resolves it to our lower-case table.
- A failed listener leaves its publication with status `FAILED` and no completion date (`JdbcEventPublicationRepositoryV2`), and resubmission picks it up.
- Whether a periodic resubmission is needed beside the restart one is a choice: S7-14.

V014 as written is identical to Modulith's own v2 file: I applied both to PostgreSQL 16.15 here and compared the columns, their nullability and the indexes. Your run on 17 is D2's evidence.

**A wording correction to the documents.** Boot doesn't manage Modulith's version: Initializr adds `spring-modulith-bom` 2.1.1 for Boot 4.1.x. Migrations notes 1.3 (section 8, item 7), job catalog 1.1 (section 5), work-plan 1.2 (section 4, the risk order's item 1) and handoff 1.3 say "the Modulith (version) Boot 4.1.1 manages". That's CN-8 candidate C8-03, wording only.

**Final choice: A,** numbered V014, module `shared` (your message of 6 November 2026). Built in D2.

---

## S7-05 The minimal booking service behind the 20-thread test

**The problem.** OP-05 check 3 (T-3100, NFR-PERF-03, migrations notes 1.3, section 8, item 1) runs twenty threads booking one slot through the service. Step 7 must not build slice 7, but it needs enough of the booking engine to prove rule L-1's order in Java: the lock, then the reads, then the insert, in one transaction.

**Options.**
- **A. Real code in `scheduling.internal`.** An `Appointment` entity and a booking method that takes `pg_advisory_xact_lock(1, doctorId)`, inserts, and maps the exclusion constraint to SLOT_TAKEN. Slice 7 grows it into the engine of SQ-01 (the key, IF-07's reads, the rules).
- **B. A test-only fixture** in `src/test`, thrown away when slice 7 writes the real engine.
- **C. Raw JDBC in the test,** with no service at all.

**Recommendation: A.** The point of the check is the Java side: transaction boundaries, and nothing loaded before the lock (L-1: "Hibernate would otherwise hand back the pre-lock copy"). B proves something slice 7 then rewrites, and C proves only what the spike already proved. The test goes through the service, the way a request's transaction would. The HTTP variant at EP-110 is T-4110, in slice 7.

**Final choice: A** (your message of 6 November 2026).

---

## S7-06 Which contract operations step 7 exposes

**The problem.** The security foundation and the SMS adapter moved from slice 1 to step 7 (work-plan 1.2, section 2.2). The CSRF bootstrap, the refresh and the logout need their endpoints to be tested, and the SMS panel's endpoints belong with the adapter. Plan 1.8's "one sample endpoint returns the standard error format" needs an endpoint. And the contract check (T-9001, S6-15) fails on any exposed operation that isn't in the contract.

**Options.**
- **A. Five contract operations:** EP-001 `getCsrfToken`, EP-004 `refreshSession`, EP-005 `logout`, EP-021 `listSimulatedSms` and EP-022 `clearSimulatedSms`. Plan 1.8's sample error is EP-004's 401 `NOT_AUTHENTICATED` problem details. The sample owned resource of the ownership pattern (T-5009) and any other test helper live in `src/test` only, so the code never exposes an operation outside the contract.
- **B. EP-001 only,** with the refresh and logout tested through test-only controllers until slice 1.
- **C. Non-contract sample endpoints** (`/api/v1/dev/ping` and similar). These fail T-9001 by its own rule.

**Recommendation: A.**

Plan 1.8 (P-19), test plan 1.1 (section 5) and catalog 1.1's T-9001 already record these five as the expected-operations file's content from step 7 on. The file is `backend/src/test/resources/contract/expected-operations.txt`, one operation id per line with its EP number as a comment, holding these five from D5 on.

**What's left for CN-8** (C8-02, narrowed by your fix 3). Catalog 1.1 still puts T-4001, T-4004, T-4005, T-4021, T-4022 and T-5010 in slice 1. Contract 1.1's `x-slice` and the endpoint inventory's slice column also say 1 for the five operations, and they stay as they are: they say where the operation's screen work lands (CMP-01, SHR-13), and the contract check reads the expected-operations file, not the slice. Traceability 1.6's FR-NTF-10 stays in slice 1 too, because T-2117 and T-8034 complete it there.

**Final choice: A, with EP-001** (your message of 6 November 2026).

---

## S7-07 Which tool the contract check uses (T-9001)

**The problem.** S6-15 decided "A, a diff tool in CI, falling back to B", with the tool "to be checked in step 7". The check runs **in both directions** (plan 1.8, P-19; test plan 1.1, section 5; T-9001):
- **An operation the code exposes fails** if it's missing from `openapi.yaml` or differs from it.
- **An operation listed in the expected-operations file fails** if the code doesn't expose it.
- **An operation neither listed nor exposed fails nothing.**

So the test takes springdoc's description of the running code and contract 1.1, and filters both to the operations it checks: every exposed operation, plus every listed one. It then compares the two. An exposed operation absent from the contract shows as new, an exposed operation that differs shows as changed, and a listed operation the code doesn't expose shows as missing. All three fail. The listed ids are also checked by id against the exposed ones, so a typo in the file fails as "listed, not exposed" instead of passing unseen.

**Options.**
- **A. openapi-diff-core 2.1.7, a Java library, called from a JUnit test** that builds the two filtered descriptions and fails on a new, missing or changed operation. No separate CI tool.
- **B. oasdiff, a CLI, run as a CI step** on springdoc's output file. It's a Go binary on the runner, and the filtering is done by a script.
- **C. Our own comparator** (S6-15's fallback B), limited to operations, parameters and status codes.

**Recommendation: A, if D1's check passes; otherwise C.** D1's `contract-diff-check` (v1.1) reads contract 1.1 (OpenAPI 3.1.0, 1.4 MB) with openapi-diff 2.1.7 and checks four things, which cover both directions:
1. a self-diff with nothing new, missing or changed;
2. one operation removed from the code's side, reported missing (listed, not exposed);
3. one operation added to the code's side, reported new (exposed, not in the contract);
4. one changed response code, reported as one changed operation (exposed, differs).

**One risk I designed around, not yet measured.** openapi-diff brings swagger-parser 2.1.31 and `io.swagger.core.v3:swagger-models`, while springdoc 3.2.0 brings the Jakarta variant of the same package. Both on the backend's test classpath could break springdoc in every `@SpringBootTest`. So D1 checks the tool in its own small Maven project under `tools/`, not in the backend. If A holds, D5 adds it to the backend with exclusions, or runs it in its own test module, whichever the evidence supports.

**Final choice: A if D1's contract-diff check passes, otherwise C** (your message of 6 November 2026). **It passed, so the choice is A.** `d1-result.txt` of 6 November 2026: contract 1.1 parsed as OpenAPI 3.1.0 with 205 paths, 225 operations and 314 schemas in 6.6 s; self-diff 0 new, 0 missing, 0 changed; one operation not exposed, 1 missing; one operation outside the contract, 1 new; one response code changed, 1 changed operation; `CONTRACT-DIFF PASS`. D5 builds T-9001 on openapi-diff-core 2.1.7, with the classpath risk above still to handle.

---

## S7-08 The phone library on real numbers (TC-16, log 4.8)

**The problem.** TC-16 and log 4.8 ask for the library to be tested on the teammates' own numbers. Test plan 1.1, section 6, says no personal data is real anywhere, and the tests use fake prefixes.

**Options.**
- **A. A local, untracked run.** Numbers go in `backend/local/phones.txt` (ignored by git). The library check reads them and prints only the prefix and accepted or refused, never a digit beyond the first three. The guide records the counts.
- **B. Commit the real numbers** in a test resource.
- **C. Skip real numbers;** fake ones only.

**Recommendation: A.** It does what TC-16 asks without putting a real number in the repository, and it keeps test plan 1.1's rule. The library stays pinned at 9.0.42 (log 4.8, BR-03). The BR-03 rule test itself is T-1515, in slice 1. A real number the library refuses is a known limitation (log 4.8), recorded in the guide, not a code change.

**Final choice: A** (your message of 6 November 2026). D1's run had no `backend/local/phones.txt`, so the real numbers are still to run; the fake ones all behaved as BR-03 says.

---

## S7-09 Log format and masking (NFR-LOG-01, T-9003, security summary 1.2, section 9, item 5)

**The problem.** Logs must be structured, carry a request id, and never hold tokens, OTPs, passwords or contact data outside the dev profile (log 16.6, 16.9). Log 9.7 allows the simulated SMS line in the dev profile only.

**Options.**
- **A. Structured JSON in test and demo** (Boot's built-in structured logging), **a readable pattern in dev**, and the request id in the MDC everywhere. Masking means the values are never logged. T-9003 enforces it: it runs outside the dev profile and fails if a token, a code or a contact appears.
- **B. A masking converter** that rewrites every message with patterns, plus A's format.
- **C. Plain text everywhere.**

**Recommendation: A.** B hides mistakes instead of catching them, and its patterns miss the formats nobody thought of. C fails "structured". Boot's structured-logging property names for 4.1.1 are unverified, and D4 checks them.

**Final choice: A** (your message of 6 November 2026).

---

## S7-10 Withdrawn

This was "how the first admin gets a setup link". There's nothing to choose. Log 11.4 and FR-ADM-06 create the first admin at startup from an email and a password in environment variables, and state diagrams 1.3 now draw it as AC-07 (CN7-12):
- it's created only if no account with role ADMIN exists;
- it's created set up: `password_hash` (bcrypt) from the variable, `setup_completed_at` and `email_verified_at` set at creation, `channel_preference` with S5-28 A's defaults;
- there's no link, no EV-06 and no email;
- if no admin exists and either variable is missing, startup fails with a clear message.

AC-03, with its link and EV-06, is EP-158 only, for further admins. The ID stays, marked withdrawn, and is never reused. D4 builds AC-07, with T-1203.

---

## S7-11 When the migrations reach main

**The problem.** Plan 1.8's step 7 runs "the application checks of OP-05, before the first migration is merged (CN6-03)". A check could still change a migration (where the event table goes, a mapping that needs a column), and a merged migration is never edited again.

**Options.**
- **A. After all six OP-05 checks (D4).** The branch `feature/s7-skeleton` holds one draft pull request, whose CI runs on every push, and it's merged when check 6 passes.
- **B. After checks 1 to 3 (D2),** the only ones that can change a migration, with a plan 1.9 row for the departure.
- **C. Right away,** against plan 1.8.

**Recommendation: A.** It's plan 1.8 as written, and it costs nothing here. You're the only backend author, and nothing else waits on main for the backend: the frontend builds against Prism. The pull request lives longer than TC-10's "short-lived branches", but that's the price of the plan's own rule.

**Final choice: A** (your message of 6 November 2026).

---

## S7-12 Which library signs and verifies the JWTs (S5-42 a)

**The problem.** RS256 access tokens and guest sessions (S5-04) need signing in the monolith, and verifying with the public key in the monolith now and in a gateway later (deployment 1.0, section 2).

**Options.**
- **A. Spring Security's own JOSE support** (Nimbus, through `spring-boot-starter-security-oauth2-resource-server`): `NimbusJwtEncoder` with the private key, `NimbusJwtDecoder` with the public key. It's managed by Boot (Spring Security 7.1.1), with no extra library to check. The starter exists at Boot's 4.1.1 tag.
- **B. JJWT.** A clear API, but one more unmanaged library for the library check.
- **C. Auth0's java-jwt.** The same cost as B.

**Recommendation: A.** It's the same library a Spring gateway uses to verify, and Boot manages its version. D3 uses it, and the starter joins the pom then.

**Final choice: A** (your message of 6 November 2026).

**Note of 1.2 (D3).** The choice holds: `NimbusJwtEncoder` signs and `NimbusJwtDecoder` verifies, both Spring Security 7.1.1's. Only the dependency differs from the option's text. Boot's `spring-boot-starter-security-oauth2-resource-server` brings the resource server's filter chain, whose CSRF override would exempt every cookie-authenticated request (S7-17). D3's pom has `spring-boot-starter-security` and `spring-security-oauth2-jose` (Nimbus and the JOSE classes, managed by Boot) instead. If you choose B in S7-17, the starter comes back.

---

## S7-13 Names and places

**The problem.** A few names aren't decided anywhere: the Maven coordinates, the shared kernel's package (module map 1.2 names the module, not the package), and where step 7's documents live. Plan 1.8, section 2, has no folder named for the skeleton guide.

**Options.**
- **A.**
  - Maven: `com.sehatii:sehatii-backend`, root package `com.sehatii`.
  - The shared kernel is `com.sehatii.shared`, one Modulith module like the others.
  - Step 7's choices go in `docs/05-plan/` (beside step 6's), the guide in a new `docs/07-skeleton/`, and the evidence scripts in `tools/step7-…/`, all in `logs_and_files_sehatii`.
- **B.** The same names, with the guide in `docs/04-design/`. But it isn't design.
- **C.** The same names, with the guide in `docs/05-plan/`, beside the step's choices and the other step documents.

**Recommendation (0.1): A,** because the guide isn't a plan, and a new folder costs one plan row.

**Final choice: A** (your correction of 6 November 2026). 1.0 recorded C: your message of that morning gave A in one place and C in another, and I took C, the one in your list of final choices. You've now said A. The names are the same under every option: `com.sehatii:sehatii-backend`, root package `com.sehatii`, shared kernel `com.sehatii.shared`. The guide is `docs/07-skeleton/skeleton-guide_vX.Y.md` (0.1 and 0.2 are there already), this file stays in `docs/05-plan/`, and the evidence scripts are in `tools/step7-…/`. The new folder needs a row in plan 1.9's section 2, so CN-8 candidate C8-07 is back. Both documents are markdown only.

---

## S7-14 Periodic resubmission of incomplete event publications

**Decided B** (9 November 2026). Job catalog 1.1, section 5, and migrations notes 1.3, section 8, item 7, leave this to step 7: "decide whether a periodic resubmission is needed".

**The problem.** Since D2, Spring Modulith submits every incomplete publication again when the application starts (`republish-outstanding-events-on-restart: true`). That covers a crash. It doesn't cover a listener that fails while the application keeps running: a database hiccup in notification's handler, or a bug fixed by a later deploy. Such a publication waits, marked `FAILED`, until the next restart, and the demo laptop may run for days. FR-NTF-08's retries of email and SMS at 1, 5 and 30 minutes don't help here. They retry a delivery row that the handler already wrote, and a failed handler wrote nothing.

**Options.**
- **A. Restart only.** Nothing more to build. A failed publication waits for the next start.
- **B. Restart, plus a call every 10 minutes** to `IncompleteEventPublications.resubmitIncompletePublications(ResubmissionOptions.defaults().withMinAge(Duration.ofMinutes(10)))`, on the scheduler foundation (S5-41: fixed delay, the small pool), built in D4 with that foundation. In 2.1.1 this method takes only `FAILED` publications (`processFailedPublications`), never one still in flight. Notification's handlers are idempotent per event id, recipient and channel anyway (FR-NTF-08), so a second delivery can't send a message twice.
- **C. B plus Modulith's staleness settings** (`spring.modulith.events.staleness.*`), which also mark publications stuck in PROCESSING or PUBLISHED as FAILED after a while, so B picks them up too.

**Recommendation: B.** It closes the gap for about half an hour of work inside D4's scheduler row. C adds a second mechanism whose only extra case, a thread dying mid-listener without the application dying, the restart already covers. B makes the call our own scheduled code, so job catalog 1.1's "it has no JB row" would no longer hold. That's a CN-8 candidate (a JB row in job catalog 1.2) if you choose B, and I'd add it to CN-008 then.

**Final choice: B** (your message of 9 November 2026). Built in D4 with the scheduler foundation. The JB row this makes necessary is CN-8 candidate C8-10.

---

## S7-15 How a service reports a refusal with its error code

**Decided A** (9 November 2026). D2's booking service needed to refuse with SLOT_TAKEN and SLOT_NOT_AVAILABLE before D3's global error handler exists, so D2 used option A provisionally.

**The problem.** Error codes 1.7 gives every refusal a code and an HTTP status, and NFR-ERR-01 (T-9005) wants RFC 7807 problem details carrying that code. Something has to carry the code from the service, through the transaction's rollback, to the handler.

**Options.**
- **A. One shared base class, `com.sehatii.shared.CodedException`,** carrying the code as error codes 1.7 writes it (`SLOT_TAKEN`). Each module throws its own subclasses. D3's handler has one rule for all of them: problem details with that code, and the status from one table built from error codes 1.7.
- **B. One exception class per code, mapped by type,** with an `@ExceptionHandler` or a map entry for each class in the handler.
- **C. Result types instead of exceptions:** services return a success-or-refusal value, and the controller turns a refusal into problem details.

**Recommendation: A.** The handler stays one rule however many codes the slices add, and a runtime exception rolls the transaction back by itself, which a refusal must do. B grows the handler with every code. C fights Spring's transaction rollback, which is driven by exceptions, and doubles every controller's code. If you choose B or C, D3 changes two small classes (`SlotTakenException`, `SlotNotAvailableException`) and nothing else.

**Final choice: A** (your message of 9 November 2026). D3 builds the handler on it (guide 0.4, section 13).

---

## S7-16 IF-19's shape in code

**Decided A** (9 November 2026). Module map 1.2 and class diagrams 1.2 name IF-19 `Clock` with `Instant now()`. Scheduling note 1.1 adds the zone constant "next to the injected clock" and defines "today" as the Algeria date of the clock.

**Options.**
- **A. Our own interface `com.sehatii.shared.Clock`** with `now()` (IF-19), a default `today()` (the scheduling note's "today"), and the constant `ZONE = Africa/Algiers`. It's implemented in `shared.internal` over a `java.time.Clock` bean, which Spring Modulith's event registry also uses for its publication dates. A test sets the time for the whole application by replacing that one bean (T-3100 does). The name clashes with `java.time.Clock`, so the one class that needs both, in `shared.internal`, writes `java.time.Clock` in full.
- **B. `java.time.Clock` injected everywhere,** with `ZONE` in a constants class. There's no interface of our own, and that departs from IF-19's named interface.
- **C. Our interface with `now()` only,** with `ZONE` elsewhere and each caller computing "today" itself.

**Recommendation: A.** It's IF-19 as named, plus the scheduling note's two rules in the one place every module already imports. `today()` is the only addition to IF-19's method list, and it's that note's definition, not a new rule. C would repeat `LocalDate.ofInstant(clock.now(), ZONE)` in every module, and a module that forgot the zone would compute the wrong day near midnight. D2 builds A. The `sehatii.zone` property of D1's `application.yml` is gone, because the note says constant.

**Final choice: A** (your message of 9 November 2026).

---

## S7-17 Reading the access cookie without losing CSRF

**Decided A** (9 November 2026). New with D3. The guide's section 10.5 has the details.

**The problem.** CV-10 puts the access JWT in the httpOnly cookie `SEHATII_AT`, and OP-04 (S-4, CV-10.3) requires the CSRF header on every unsafe request. S7-12 A assumed Spring Security's resource server would read the token. Reading Spring Security 7.1.1 at its tag (`OAuth2ResourceServerConfigurer`, its default CSRF override): the resource server exempts from CSRF every request on which its bearer-token resolver finds a token. That's sound for an `Authorization` header, which a browser never sends on its own. With a resolver that reads the cookie, which the browser does send on its own, every signed-in request would skip CSRF: the cross-site form post that OP-04 exists to stop would go through.

**Options.**
- **A. Our own filter, Spring Security's decoder.** `AccessCookieFilter` (identity, internal) reads `SEHATII_AT`, verifies it with Spring Security's `NimbusJwtDecoder` (RS256, expiry against IF-19's clock, issuer), and sets the caller with the role and its permission codes. It sits right after Spring's `CsrfFilter`, so CSRF has always run first, and `csrf.spa()` with our `CookieCsrfTokenRepository` handles the token. It skips `/api/v1/auth/**`, so a refresh with an expired access cookie reaches EP-004. No cookie: the request goes on anonymous and the path's rule decides. An expired, tampered or foreign token: 401 NOT_AUTHENTICATED on any path outside `/auth`, so the client refreshes once (CV-10.2). About 60 lines of our code, covered by T-9006, T-9013 and T-5009. The pom has `spring-boot-starter-security` and `spring-security-oauth2-jose`, not the resource-server starter.
- **B. The resource server with a cookie resolver, and CSRF turned back on.** Use `oauth2ResourceServer().jwt()` with a `BearerTokenResolver` that reads the cookie, then replace the CSRF override with our own `requireCsrfProtectionMatcher`. It works, but the safety of the whole API then rests on overriding a framework default whose purpose is the opposite. A later Spring Security upgrade that moves or renames the override could silently restore the exemption, and no test would catch it unless T-9006 runs on every endpoint.
- **C. The token in the `Authorization` header.** The frontend keeps the token in memory and sends it as a bearer token; CSRF is then genuinely unnecessary for those requests. But it contradicts CV-10 (httpOnly cookies, DECIDED in step 4) and puts a readable token in the page's JavaScript, which is what httpOnly was chosen to prevent. It would need a change note against CV-10, the security summary and the frontend kickoff.

**Recommendation: A.** It keeps CV-10 and OP-04 exactly as decided, and the CSRF check is Spring's own filter with nothing overridden. The extra code is small and fully tested, and a gateway later verifies with the same public key and the same Nimbus decoder (deployment 1.0, section 2). B buys the starter at the cost of a fragile override in the one place where fragile is worst. C reopens a decided convention.

**Also under this choice (A), for your check:**
- an invalid or expired access cookie answers 401 even on an open path such as `GET /api/v1/me`, which is CV-10.3's third answer for `/me` ("an expired or invalid token: 401 NOT_AUTHENTICATED, which starts the refresh of 10.2"). D3 applies it to every path outside `/auth`, so no open path treats a dead session as anonymous;
- the refresh, the logout and (in slice 1) the login all require the CSRF header too. Nothing is exempt.

**Final choice: A** (your message of 9 November 2026). Built in D3; D3's evidence passed (guide 0.5, "Evidence so far").

---

## S7-18 How the demo trusts the proxy's forwarded headers

**Decided A** (10 November 2026). New with D4 (your D4 item: the demo behind the tunnel and the proxy). The guide's section 21 has the details.

**The problem.** In the demo, TLS ends at the tunnel (log 16.6), and the backend sees plain HTTP from the reverse proxy on the laptop (deployment 1.0, section 1). Without help, `request.isSecure()` is false, so the cookies lose `Secure` (CV-10.1, T-9007). And `request.getRemoteAddr()` is the proxy's address, so every visitor shares one rate-limit bucket (log 16.4) and one audit IP (log 11.3). Deployment 1.0 says the proxy forwards the client's IP "and the backend trusts that header only from the proxy".

**Options.**
- **A. Tomcat's `RemoteIpValve`** (`server.forward-headers-strategy: native` in the demo profile).
  - Headers are trusted only from the CIDR blocks in `server.tomcat.remoteip.internal-proxies`: `127.0.0.0/8, ::1/128, 172.16.0.0/12` by default, overridable with `SEHATII_TRUSTED_PROXIES`. That's loopback, for the proxy and the tunnel's agent on the laptop, and Docker's networks, for the path from the laptop into the container.
  - The backend's port is published on `127.0.0.1` only, so nothing on the network can reach it to send headers.
  - Tomcat 11.0.24 takes the client from the rightmost untrusted entry of `X-Forwarded-For`, so a visitor's own fake entry doesn't count.
  - Boot 4.1.1 configures it from properties alone, with no code of ours.
- **B. Spring's `ForwardedHeaderFilter`** (`server.forward-headers-strategy: framework`). It also reads RFC 7239's `Forwarded` header, but it believes the headers from any peer. The loopback-only port would then be the only protection, and one Compose change (`"8080:8080"`) would let anyone on the network choose their own IP and scheme.
- **C. Our own code.** A property that forces `Secure` on every cookie in the demo, plus a filter that reads the client's IP from one header. It repeats what Tomcat already does, in two places, and the forced `Secure` would break the demo profile on plain HTTP, which the evidence script and a local check use.

**Recommendation: A.** It's the one option that trusts the headers "only from the proxy", as deployment 1.0 asks, and it needs nothing but properties and the port binding. Step 10 checks it with the real tunnel and proxy: cookies Secure through the tunnel, and two visitors in different rate-limit buckets. If the proxy ends up inside Compose, step 10 narrows the list to its address. D4 builds A.

**Final choice: A** (your message of 10 November 2026). If the next run's Secure check fails and the Compose network's gateway is Docker Desktop's 192.168.65.x, that range joins the trusted list.

---

## S7-19 The first admin's language (AC-07)

**Decided A** (10 November 2026). New with D4.

**The problem.** AC-07 (state diagrams 1.3) lists what the first admin's account holds, and doesn't name a language. `identity.account.language` is required (`ar`, `fr` or `en`). The language decides the admin's interface language at login and the language of the emails the admin receives (APPLICATION_RECEIVED.ADMIN, log 9.4).

**Options.**
- **A. `en`.** Log 9.4 has English templates complete, and the developer tools are English only (log 9.7). The admin changes it with EP-015 (`PUT /me/language`, "any account, own").
- **B. `ar`.** English and Arabic are both complete (log 9.4). Arabic is the platform's first language for patients, but the admin is the team.
- **C. `fr`.** Its templates are the second pass (log 9.4), so an admin email could fall back to English.
- **D. A setting, `SEHATII_FIRST_ADMIN_LANGUAGE`, defaulting to `en`.** One more variable in `.env.example` and security summary 1.2's list, for a choice EP-015 already lets the admin change in one click.

**Recommendation: A.** It's complete in every message, matches the tools the admin uses first, and costs nothing to change afterwards. D4 builds A (`FirstAdmin.LANGUAGE`). Under B or C it's one constant and one assertion in T-1203.

**Final choice: A** (your message of 10 November 2026).

---

## S7-20 What the reference-data seed check is

**Decided A** (10 November 2026). New with D4. Work-plan 1.2, section 4, names "Reference-data seed check" (0.5, 1 and 2 hours, with the first admin), and nothing says what it is. FR-SEED-01 says the system seeds reference data, and V009 to V011 do.

**Options.**
- **A. Spike 1.1's checks 1 to 6 as tests, now** (T-2201 to T-2206, already in catalog slice S7). They're exactly the seed checks: 69 wilayas, 5 with a centre; 152 communes inside their wilayas; 24 specialties, 70 services and 9 languages; 324 labels in each language; 882 synonyms; 11 settings and 22 permissions. They run on a freshly migrated PostgreSQL 17 in every build. The other 35 spike checks move in with D6.
- **B. A startup check** that refuses to start when the counts differ.
- **C. A and B.**

**Recommendation: A.** Flyway already guarantees the seed ran: V009 to V011 applied, or the start fails (T-2102). A startup count check (B) would also break the first time an admin adds a specialty or a service through the reference-data screens, which are v1 (X7; ADM-05 and ADM-06). The counts are only true of a freshly migrated database, and that's where the tests run them. D4 builds A (`SeedChecksTests`).

**Final choice: A** (your message of 10 November 2026).

---

## S7-21 Spring Modulith 2.1.1 or 2.1.2

**Decided B** (10 November 2026). New with D4 v1.1. The guide's section 18.3 has the details.

**The problem.** D4's first run showed JB-09 resubmitting a publication that had failed seconds earlier. In Spring Modulith 2.1.1, the JDBC repository's query for failed publications is `WHERE STATUS = 'FAILED' OR (STATUS IS NULL AND COMPLETION_DATE IS NULL) AND PUBLICATION_DATE < ?`. AND binds tighter than OR, so `withMinAge` doesn't apply to `FAILED` rows, and S7-14 B's "older than 10 minutes" didn't hold. Modulith 2.1.2 (tag of 16 October 2026) fixes it: GH-1942 puts the OR in parentheses. Between 2.1.1 and 2.1.2 there's also GH-1935 ("prevent completed event publications from being resubmitted or marked as failed") and GH-1893 (resubmission of publications with a null status), both in the same resubmission path. 2.1.2 was built against Spring Boot 4.1.2; we're on 4.1.1 (TC-16). The pom's comment says Initializr maps Boot 4.1.x to Modulith 2.1.x. I read the 2.1.2 tag and the 2.1.x history on GitHub. I haven't checked that 2.1.2 is on Maven Central, because Maven repositories are blocked in my session, so `check-pins.ps1` decides that.

**Options.**
- **A. Move to 2.1.2 in D5** (one line, `spring-modulith.version`), proven by `check-pins.ps1` (on Central), the library check, T-2103 and T-9002. JB-09's filter stays: it's correct on both versions, and it documents S7-14 B in our own code.
- **B. Stay on 2.1.1.** JB-09's filter already makes S7-14 B hold (D4 v1.1), and nothing else of ours uses the age. Revisit at the next planned dependency review. GH-1935's case doesn't arise with completion mode `delete` (S5-19 g), because a completed publication's row is gone.
- **C. Move to 2.1.2 and Boot to 4.1.2 together,** to match what 2.1.2 was built against. That reopens TC-16's pin for a patch the project doesn't need, and costs a full library check of every Boot-managed version.

**Recommendation: A.** It removes a known bug from code we depend on (the restart path uses the same registry), for one line and a run, while the step is still building the skeleton. Every later fix lands on 2.1.x anyway. B is safe today, thanks to the filter, but it leaves a library bug under JB-09 for the whole build. C costs more than it gives: a patch release of Modulith runs on Boot 4.1.1 unless the library check says otherwise, and if it does, that's the finding. D4 v1.1 stays on 2.1.1, because a version moves only through a choice and a run (6.3).

**Final choice: B** (your message of 10 November 2026). The bug matters only where `withMinAge` is used: JB-09, which now filters on IF-19's clock itself. The restart resubmission doesn't use it. And 2.1.2 is built against Boot 4.1.2.

**Note for later (not a task now):** when Boot moves to 4.1.2 or later through its own choice and library check, Spring Modulith moves to the matching 2.1.x (2.1.2 or newer) in the same change, with T-2103 and T-9002 as its evidence. JB-09's filter can stay, since it's harmless on a fixed version.

---

## S7-22 What "differs" means in the contract check (T-9001)

New with D5. The guide's section 23.3 has the details.

**The problem.** T-9001 fails when "an operation the code exposes is missing from `openapi.yaml` or differs from it" (plan 1.8 P-19, test plan 1.1 section 5). Neither says what counts as a difference. The two sides are written differently:
- the contract is generated (tools/step4-generators). Each operation carries descriptions, examples, `x-` extensions, its security, every error status with the shared `Problem` body and the `X-Request-Id` header, and full schemas;
- springdoc describes the running code from its annotations and types. It knows the success status, the parameters and the schema names, but nothing of the error responses (the global handler answers them), the security (the filter chain decides it) or the examples.

Compared as they are, every operation would differ.

**Options.**
- **A. The operation's surface.** These are compared:
  - method and path;
  - operationId;
  - the parameters in the path, the query and headers: name, place, required, type and format;
  - the request body: required, media types, schema type and schema name;
  - the success responses: 2xx codes, media types, schema type and schema name. A 204 has no body.

  These are left out, each because something else checks it:
  - security: the permission tests, T-50xx;
  - error responses: every 4xx and 5xx is the one problem body, T-9005, and the API tests check the codes;
  - schema contents: the API tests check bodies field by field, T-4xxx;
  - descriptions, examples, tags and extensions: they change nothing a client sends or receives.
- **B. A plus the error status codes.** Every endpoint lists the contract's error statuses again in `@ApiResponse` annotations (EP-021 alone has six). The contract has 132 operations of tier V1 (V1-D included), so that's up to 132 error lists repeated in code and kept in step with the contract by hand.
- **C. Everything springdoc can describe, schemas included.** The code's records and annotations would have to reproduce the contract's schemas exactly: required lists, formats, lengths, enums. Any difference in how springdoc and the generator write the same thing fails the build, and most of the work would go into matching the two writers, not into the API.

**Recommendation: A.** It catches what breaks a client: a wrong path or method, a renamed operation, a missing or renamed parameter, a changed success status, a different body type. And it leaves to the tests what tests already check better. The cost to each slice is small: an endpoint says its success status the way springdoc reads it (`@ResponseStatus`, or `@ApiResponse` where the status varies), as D5 does for EP-001, EP-004 and EP-005. D5 builds A.

**Final choice: A** (your message of 10 November 2026): the operation's surface. Errors and security stay with T-9005, T-9006 and the permission tests. D5's run: T-9001 reported no problem, and its six in-memory mutations were each caught.

---

## S7-23 Where the contract check runs, next to springdoc's libraries

New with D5. S7-07 A left this for D5: "D5 adds it to the backend with exclusions, or runs it in its own test module, whichever the evidence supports." The guide's section 23.4 has the details.

**The problem.** openapi-diff 2.1.7 brings swagger-parser 2.1.31, which depends on the javax variants of `io.swagger.core.v3`: `swagger-core`, `swagger-models` and `swagger-annotations`. springdoc 3.2.0 brings the Jakarta variants of the same packages, 2.2.55 in D4's library check. Both on the backend's test classpath would put two copies of the same classes side by side, and springdoc could load the wrong one in every `@SpringBootTest`.

**Options.**
- **A. In the backend's tests, with the javax variants excluded** from openapi-diff in the pom. swagger-parser then runs on springdoc's Jakarta copies, which have the same package names and the same 2.2 line. One `mvnw verify`, one test class (`ContractCheckTests`), and the check sits in the same build as everything else.
- **B. A separate Maven project** (under `backend/contract-check/`) with openapi-diff alone. A backend test writes springdoc's description to a file, and CI runs the second project on it. No shared classpath, but two builds, two places to keep versions, and a check that can't run from the one `mvnw verify` the README and CI use.
- **C. oasdiff, a Go CLI, as a CI step** (S7-07 B). Already set aside by S7-07 A.

**Recommendation: A**, proven by the run:
- every `@SpringBootTest` still passes, springdoc's included;
- the dependency tree holds no javax `io.swagger.core.v3` artifact (the evidence script checks);
- T-9001 parses contract 1.1 and the code's description with swagger-parser on the Jakarta copies.

If any of the three fails, B is the fallback, and that's the finding. D5 builds A.

**Final choice: A** (your message of 10 November 2026): in the backend's tests, the javax swagger libraries excluded. D5's run showed no clash: every `@SpringBootTest` passed, and the dependency tree held 0 javax `io.swagger.core.v3` artifacts.

---

## S7-24 How tests stay independent on one shared database

New with D6. The guide's section 28.3 has the details.

**The problem.** Test plan 1.1, section 5 asks for "one PostgreSQL container shared per test run, with each test cleaning its own rows". Until D5 each Spring test context had its own container, so rows one class left behind never met another context's tests. With one container (S7-25), every test of the run writes to the same database, in an order JUnit doesn't promise. A row one test leaves can change another's result: a count, a unique email or phone, an exclusion constraint on the same doctor and time, an incomplete event publication that the other context resubmits when it starts. Some tests must commit: T-3100's twenty threads, T-2012's two tabs, T-2103's listener after the commit, every MockMvc call that goes through the services. So "roll every test back" can't be the whole answer.

**Options.**
- **A. Unique values, and each test deletes what it commits.** Every test uses values no other test uses (random emails, a phone counter, its own doctor ids), as the tests already do. The shared helpers clean up after themselves: `WebTestSupport.Accounts` remembers the accounts it creates, and `WebTestBase` deletes them after each test with their rows in identity's tables. The base class also puts the shared clock and the developer-tools mode back. Rows a test makes another way (appointments, event publications, a scratch table) are that test's to delete in a `finally`, as T-2104 and T-3100 already do. A check that only needs the database (the spike checks) runs in a transaction that rolls back.
- **B. Truncate between test classes.** A listener empties every table except the seeded reference data and the first admin after each class. It's simple to write once, but it needs a list of what to keep that grows with every migration, and a forgotten table makes a test pass or fail depending on the order. Inside a class, tests still depend on each other.
- **C. No cleaning; unique values only.** The tests already mostly work this way. But rows pile up for the whole run, a failed test leaves its rows in place for the rest, and it contradicts test plan 1.1's "each test cleaning its own rows", so it would need a change note.

**Recommendation: A.** It's what the test plan says, it works for the tests that must commit, and the cost is small and local: each new helper that inserts rows deletes them, and each test that commits rows another way deletes them. D6 builds A and checks it (`TestSetupTests`, and `SpikeChecksTests.nothingStayed` after every spike check).

**Final choice: A** (your message of 10 November 2026). D6's run: `TestSetupTests` passed (the helper deletes its accounts and their sessions, and leaves the first admin), and every spike check left nothing behind.

---

## S7-25 How many Spring test contexts, and how they share the container

New with D6. The guide's section 28.1 and 28.2 have the details.

**The problem.** Spring's test cache keeps one context per distinct configuration. Until D5 there were three: the web context (most tests), a plain one (the start and migration checks, Hibernate's validation, the contract check), and T-3100's own (a fixed clock). Each declared the container as a `@Bean` with `@ServiceConnection`, the shape Initializr generates, so each started its own postgres:17. A container bean can't be shared: Spring Boot 4.1.1's `TestcontainersLifecycleBeanPostProcessor` stops it when its context closes.

The plain context can't simply join the web one. The web context carries test-only probe endpoints (`WebTestSupport`), and the contract check must see only the application's own operations (S7-06 A, S7-22 A).

**Options.**
- **A. Two contexts, one container.** The container becomes a static singleton in `TestcontainersConfiguration`, started once per run and stopped by Testcontainers' Ryuk when the test JVM exits. Each context points its datasource at it through a `DynamicPropertyRegistrar` bean, which Spring Framework 7.0.9 runs in every test context before the datasource is created. Two base classes hold the two configurations: `DatabaseTestBase` (the plain context) and `WebTestBase` (the web context). T-3100 joins the web context and stops the shared clock instead of replacing it. A run starts two contexts and one container.
- **B. One context, one container.** Everything on the web context, with the probe endpoints hidden from springdoc in the test profile (`springdoc.paths-to-exclude`) so the contract check can live there too. One context less (a few seconds), but the contract check then compares a description that a test-only setting filtered. A probe added under a path the filter misses would make T-9001 fail for a reason that isn't the API.
- **C. Keep the beans, turn on Testcontainers' reuse.** `@ServiceConnection` stays and the containers are marked reusable. Reuse needs `testcontainers.reuse.enable=true` in each machine's `~/.testcontainers.properties` (CI's included), a reused container survives the run with its rows, and it isn't "one container per run" in the test plan's sense.

**Recommendation: A.** It does what the test plan says with Spring's and Testcontainers' standard pieces, it keeps the contract check on a context without probes, and it gives each test a one-line way in (`extends WebTestBase` or `extends DatabaseTestBase`). D6 builds A. The evidence script counts the postgres:17 containers Testcontainers created during `mvnw verify` (must be 1) and the contexts Spring started (must be 2).

**Final choice: A** (your message of 10 November 2026). D6's run: 1 container, 2 contexts (started by `ContractCheckTests` and `FirstAdminTests`), `mvnw verify` in 1.9 minutes for 75 tests; CI in 1 min 04 s.

---

## Summary

| ID | Subject | Recommendation | Final choice |
|---|---|---|---|
| S7-01 | The code monorepo's `docs/` | A: the contract only | **A** (CN7-11) |
| S7-02 | Dev and demo runtime, the port | A: Compose for the database and Mailpit, the backend from mvnw; demo all in Compose; 5433 everywhere | **A** |
| S7-03 | Dev secrets | A: the JDK generator writes `backend/.env`; the first admin from the dev and test profiles (CN7-12) | **A**, revised for CN7-12 |
| S7-04 | The event publication table | A: V014 in `public`, Flyway owns all DDL | **A** |
| S7-05 | The minimal booking service | A: real code in `scheduling.internal` | **A** |
| S7-06 | Operations step 7 exposes | A: EP-001, EP-004, EP-005, EP-021, EP-022 | **A, with EP-001** |
| S7-07 | The contract-diff tool | A if D1's check passes, else C | **A** (D1's check passed) |
| S7-08 | Real phone numbers | A: a local untracked file, nothing printed | **A** |
| S7-09 | Logs and masking | A: JSON outside dev, values never logged | **A** |
| S7-10 | Withdrawn | Log 11.4 and AC-07 decide (CN7-12) | Withdrawn |
| S7-11 | When migrations reach main | A: after all six OP-05 checks | **A** |
| S7-12 | JWT library | A: Spring Security's Nimbus support | **A** (through `spring-security-oauth2-jose`, 1.2's note) |
| S7-13 | Names and places | A: a new `docs/07-skeleton/` | **A** (your correction; 1.0 had C) |
| S7-14 | Periodic resubmission of incomplete event publications | B: restart and every 10 minutes, on the scheduler foundation (D4) | **B** (built in D4; C8-10) |
| S7-15 | How a service reports a refusal with its code | A: one shared `CodedException` carrying error codes 1.7's code | **A** |
| S7-16 | IF-19's shape in code | A: our `Clock` with `now()`, `today()` and the zone constant, over a `java.time.Clock` bean | **A** |
| S7-17 | Reading the access cookie without losing CSRF | A: our own cookie filter after the CSRF filter, Spring Security's Nimbus decoder, `csrf.spa()` | **A** |
| S7-18 | How the demo trusts the proxy's forwarded headers | A: Tomcat's RemoteIpValve, trusting loopback and Docker's networks; the port on 127.0.0.1 only | **A** |
| S7-19 | The first admin's language | A: `en`; the admin changes it with EP-015 | **A** |
| S7-20 | What the reference-data seed check is | A: spike checks 1 to 6 as tests now (T-2201 to T-2206) | **A** |
| S7-21 | Spring Modulith 2.1.1 or 2.1.2 | A: 2.1.2 in D5, JB-09's filter kept | **B** (stay on 2.1.1; move with Boot) |
| S7-22 | What "differs" means in the contract check | A: the operation's surface (method, path, operationId, parameters, bodies, success responses, schema names) | **A** (errors and security stay with T-9005, T-9006 and the permission tests) |
| S7-23 | Where the contract check runs | A: in the backend's tests, javax swagger libraries excluded | **A** (no clash in D5's run) |
| S7-24 | How tests stay independent on one shared database | A: unique values; each test deletes what it commits, the shared helpers clean up after themselves; database-only checks roll back | **A** |
| S7-25 | How many Spring test contexts, and how they share the container | A: two contexts (web and plain) on one static container, through two base classes | **A** (1 container, 2 contexts in D6's run) |

S7-26 to S7-28 are the end-of-step check's (`step7-end-check_v0.1.md`, section 8).
