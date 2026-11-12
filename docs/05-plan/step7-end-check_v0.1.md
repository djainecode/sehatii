# Sehatii: step 7 end-of-step check

Version 0.1 · 10 November 2026 · step 7, delivery 7 · **DRAFT for the review chat and your markup** (section 8's three choices are empty)

This checks step 7 against plan 1.8:
- section 1 covers the "You produce" list, and section 2 the "Done when" line;
- section 3 is the consistency check against the log, the cahier, the contract and the plan. Its result is CN-8's final draft, `CN-008_v0.6`;
- section 4 lists fixes to step 7's own files, which aren't frozen and need no change note;
- section 5 says what the freeze will do;
- section 6 is the schedule, by honest arithmetic;
- section 7 is what's still unverified or waiting on someone;
- section 8 has this check's three choices, S7-26 to S7-28.

The review chat checks this file, `CN-008_v0.6`, and `tools/step7-end_v1.0/` (it can run `check_cn8.py`). Then you mark up section 8, and the freeze applies CN-8.

## 0. What I read and what I ran

**Read:**
- from `Sehatii_step6_freeze_v1.0.zip`: plan 1.8 (sections 1, 2, step 7, 8 and 8.1), log 2.7 (its opening, 19.14 to 19.16), cahier 2.7 (TC-16, section 13's open points, Appendix B), test plan 1.1, test catalog 1.1 (the S7 rows and every row CN-8 touches), test-plan-choices 1.0 (S6-13, S6-15), work-plan 1.2 (section 4), work-plan-choices 1.2 (S6-10 C's rule at calibration 1), job catalog 1.1, migrations notes 1.3 (section 8), deployment 1.0, traceability 1.6, CN-007, `calibration_check.py` and `workplan_calc.py`;
- handoff step 7 1.3;
- step 7's own files at their latest versions: step7-choices 1.6 (1.7 with this delivery), skeleton guide 0.8 (0.9 with this delivery), CN-008 0.5, and the merged monorepo as D6 delivered it;
- your six evidence files, `d1-result.txt` to `d6-result.txt` (D4's first run and v1.1), all of `d6-result.txt` this time (its four long JSON lines only up to their message: the two failures T-2103's flaky listener makes on purpose and T-9005's deliberate 500, as in D5), and the CI tails you pasted.

**Ran:**
- `check_cn8.py` (tools step7-end 1.0) on the step 6 freeze: **PASS**. All 58 edits are listed in `cn8_edits.py`, every option included, across 11 files. Every edit's "before" text is there exactly as often as it says, the "JUnit 5" replace included (187 rows in the catalog, 4 cells in the test plan). The recommended options, dry-applied in order, change only what they name. The two CSVs keep their 379 and 214 lines and their CRLF.
- `calibration_check.py` (step6-d5 1.0) for 10 November 2026 with step 7 done, at three values of your non-build hours left (section 6).
- **Text searches** of the frozen documents for every phrase a CN-8 item changes: "JUnit 5", "the Modulith version", "Boot 4.1.1 manages", "V001 to V013", "JB-01 to JB-08", "logs the message", "AC-03 the first admin", "SEHATII_FIRST_ADMIN_EMAIL (S5-42 c)", "none was checked yet". Also a scan for duplicated table rows across the log, the cahier, the plan, the design documents and the matrix. It found none that's wrong: the repeats are column templates such as `created_at`.
- **The catalog's S7 rows against the evidence:** all 58 S7 tests of catalog 1.1 passed in D6's run and CI. T-4021, T-4022 and T-5010 passed too: they're catalog slice 1 rows, and CN8-02 moves them to S7. T-4001, T-4004 and T-4005 (also slice 1) **don't exist yet** (section 1, item 11; S7-26).

Everything else here was read, not run.

## 1. Plan 1.8, step 7, "You produce"

| # | Item | Where | Status |
|---|---|---|---|
| 1 | The OP-05 application checks before the first migration is merged, the rest of migrations notes 1.3's section 8 (not item 9, P-15), V001 to V013, the risk order, then the security foundation | Guide sections 4, 7 to 12 and 20; T-2101 to T-2104, T-3100, T-9002; then section 10. V014 joined (S7-04 A, CN8-11). The migrations reached `main` after all six checks (S7-11 A; PR 1, 998a7dd) | Done |
| 2 | Repository, branching and pull request rules, `.gitignore`, `.editorconfig`, `docs/03-api/openapi.yaml` only (P-18) | The monorepo you created on 5 November 2026; `main` protected with `backend` as its required check (guide 5.2); the README's working rules (guide 25); the contract copy checked byte for byte on every run | Done. **The Projects board of TC-10 is unconfirmed:** tell me whether it exists |
| 3 | Spring Boot project with module packages that match the module map | Guide 1; Modulith's verification T-9002 (eight modules) | Done |
| 4 | Docker Compose for PostgreSQL (one port), Flyway, the numbering rule | Guide 3, 4.2 (S7-02 A, 5433; S5-13 A) | Done; CN8-05 fixes the plan's wording about the tests |
| 5 | Profiles dev, test and demo, environment variables | Guide 3.5, 3.6, 21 (S7-03 A, S7-18 A); `.env.example` without values | Done |
| 6 | An injectable clock | Guide 6.2 (IF-19, S7-16 A) | Done |
| 7 | Global error handling in the contract's format and codes | Guide 13 (T-9005; S7-15 A) | Done |
| 8 | Authentication and roles foundation | Guide 10 (T-2012, T-5009, T-9006 to T-9008, T-9013) | Done |
| 9 | Simulated SMS adapter and email to a mail catcher | Guide 17 (T-4021, T-4022, T-5010; Mailpit) | Done; CN8-01 fixes the plan's wording |
| 10 | The scheduler foundation, idempotent jobs | Guide 18 (S5-41), with JB-09 (S7-14 B, CN8-10) | Done |
| 11 | springdoc and the contract check, both directions, the operations file with the five operations | Guide 23 (T-9001; S7-07, S7-22 and S7-23 A); `expected-operations.txt` holds EP-001, EP-004, EP-005, EP-021, EP-022 | Done. The five operations are exposed and checked. Two of their API tests exist (T-4021, T-4022). T-4001, T-4004 and T-4005 don't: S7-26 |
| 12 | Test setup, the spike's concurrency test as a regression test, the per-doctor lock | Guide 28 and 29: one postgres:17 per run, two base classes (S7-24 and S7-25 A); T-2201 to T-2241; T-3100 in CI | Done |
| 13 | Reference data tables, migration and seed import | V009 to V011 (guide 4); the seed check T-2201 to T-2206 (S7-20 A) | Done |
| 14 | Logging conventions | Guide 16 (T-9003; S7-09 A) | Done; T-9003's scope is S7-27 |
| 15 | A README for Windows and Linux, and CI on every pull request | Guide 5, 24, 25; three pull requests green and merged (998a7dd, e95515e, 4f0ef15) | Done. The README's Git Credential Manager (GCM) line is reworded with this delivery (section 4) |

**Two parts of plan 1.8's text aren't done, and neither is a "Done when" condition:**
- **The phone library on real numbers** (TC-16, log 4.8; work-plan 1.2's library-check row; S7-08 A). Every run so far said `backend/local/phones.txt not found, skipped`. It takes you five minutes (guide 2.2), and it decides CN8-13's OP-06 text. **I'd run it before the freeze.** If you don't, OP-06 closes except for that part, recorded as open (CN8-13).
- **The Projects board** (TC-10): only you know whether it exists.

**Around step 7, not step 7's job:**
- **The frontend kickoff package** (P-06). The monorepo has existed since 5 November, and S6-06's date for the shell running against Prism is **12 November**, two days from now. If the shell isn't running by then, the team leader builds it instead (P-07). I have no message from you that the package was sent, so I don't record it as sent. If it hasn't gone, send it now.
- **The manual scripts' first batch** was due today, 10 November (P-04). I don't know whether it came. If it's late, tell me which flows are missing, and the working chat active then drafts them (P-04).
- **The instructor's answers** (OP-03): the in-person ask is on 12 November. If they come before the freeze, they're a CN-8 item with a plan 1.9 row (P-14). If they come after, they go to CN-9.

## 2. Plan 1.8, step 7, "Done when"

Plan 1.8 says: "A fresh clone runs in a few minutes by following the README; the spike test passes inside the skeleton; one sample endpoint returns the standard error format; Swagger UI is up; CI runs on a pull request and is green (P-10)."

| Condition | Evidence | Met? |
|---|---|---|
| A fresh clone runs in a few minutes by following the README | Your D5 run: Windows about 3 minutes; WSL 2 (Ubuntu 26.04, OpenJDK 21.0.13) about 2 minutes with an empty Maven cache; no step failed (guide 25.2) | Yes |
| The spike test passes inside the skeleton | All 41 spike checks are JUnit tests on postgres:17 (T-2201 to T-2241, D4 and D6), and the 20-thread test goes through the service with the lock (T-3100: `1 success, 19 SLOT_TAKEN, 0 other`), every run and CI | Yes |
| One sample endpoint returns the standard error format | EP-004 without a refresh cookie: 401 `NOT_AUTHENTICATED`, RFC 7807 with the code, `fieldErrors`, `params` and the request id, matching `X-Request-Id` (D6's dev run); T-9005 in CI | Yes |
| Swagger UI is up | `GET /swagger-ui/index.html` 200, `/v3/api-docs` describes exactly the five operations (D5 and D6's dev runs) | Yes |
| CI runs on a pull request and is green | PR 1, PR 2 and PR 3 each green before merge; D6's CI: 75 tests, 0 failures, 1 min 04 s | Yes |

## 3. Consistency against the log, the cahier, the contract and the plan

Every contradiction found in step 7 is a CN-8 item. None was fixed quietly. The final draft is `CN-008_v0.6`, with every before and after text in `tools/step7-end_v1.0/cn8_edits.py`.

| Item | What | Found in | Applies to |
|---|---|---|---|
| CN8-01 | The SMS adapter in plan step 7 against log 9.7 and S5-20 A | D1's reading | Plan 1.9 |
| CN8-02 | The SMS panel's tests in slice 1, though step 7 built them (depends on S7-26) | S7-06; your fix 3 | Test catalog 1.2, test plan 1.2 |
| CN8-03 | "The Modulith version Boot 4.1.1 manages": Boot doesn't manage it | D1's library check | Migrations notes 1.4, job catalog 1.2, work-plan 1.3 |
| CN8-04 | Withdrawn (CN7-12 settled it) | — | Nothing |
| CN8-05 | "One port … used by the tests": the tests use Testcontainers | S7-02 | Plan 1.9 |
| CN8-06 | T-9003 and T-9004 name endpoints of later slices (depends on S7-27) | D1's reading of the catalog | Test catalog 1.2 |
| CN8-07 | `docs/07-skeleton/` isn't in plan section 2 | S7-13 A | Plan 1.9 |
| CN8-08 | T-1203 and FR-ADM-06 still say AC-03 and the email only | The rebase on the freeze | Test catalog 1.2, traceability 1.7 |
| CN8-09 | "JUnit 5" against the JUnit Jupiter 6.0.3 Boot 4.1.1 manages | D1's build | Test plan 1.2, test catalog 1.2 |
| CN8-10 | JB-09 needs a job catalog row (S7-14 B) | S7-14 B | Job catalog 1.2, migrations notes 1.4, traceability 1.7, test plan 1.2, deployment 1.1 |
| CN8-11 | V001 to V013, though V014 exists | S7-04 A | Test catalog 1.2, plan 1.9 |
| CN8-12 | Step 7 done in the plan | This check | Plan 1.9 |
| CN8-13 | OP-04, OP-05 and OP-06 still open; TC-16's "none was checked yet" | This check | Cahier 2.8 |
| CN8-14 | Log 2.7's version sentence, broken by CN-7's apply script | This check | Log 2.8 |
| CN8-15 | Not used | — | — |
| CN8-16 | What calibration 1 measures (only if S7-28 is B) | This check (section 6) | Plan 1.9, work-plan-choices 1.3 |

**What this check added:**
- **CN8-14.** Log 2.7's opening paragraph reads "(19.13), and 19. Version 2.7 … 19.16 indexes step 6's decisions.14 indexes step 5's design decisions." CN-7's apply script inserted the new sentence inside "19.14". It's in the frozen file, so it's a change, not a quiet fix. I checked for the same kind of damage elsewhere and found none. The cahier's Appendix B has its version blocks out of order (2.1, 2.2, 2.3, 2.6, 2.7, 2.5, 2.4), but nothing in it reads wrong, so I don't propose moving them. The 2.8 block goes right after 2.7's.
- **CN8-13.** Closing the three open points is what step 6's freeze did for OP-01 and OP-07 ("Closed on …", then "-" and "Nothing").
- **CN8-12 and CN8-16** are the plan's and the calibration's side of finishing a step (section 6).
- **CN8-10 reaches two more places** than 0.5 named: traceability's FR-AGD-04 ("JB-01 to JB-08") and deployment 1.0's backend box. Test plan 1.1's source list ("Job catalog 1.1: JB-01 to JB-08") also gets JB-09.

**Checked, and not a contradiction:**
- **S6-13 A's "one database suite"** against two classes (`SeedChecksTests` from D4, `SpikeChecksTests` from D6). S6-13's question was one place in step 7 against spreading the checks across the slices. Both classes are in step 7, in the same test package, with the spike's numbers.
- **Test plan 1.1, section 5, "using the classes Initializr generates"** (TC-16) against D6's singleton container. The class is the same: `org.testcontainers.postgresql.PostgreSQLContainer`, from Testcontainers 2's new package. Only the way it's started changed: a static singleton instead of a bean, so that there's one container per run, as the same section asks.
- **Test plan 1.1, section 5, "Every operation the code exposes must match its entry in openapi.yaml"** against S7-22 A (the operation's surface). S7-22 defines what "match" means in the check. Errors stay with T-9005 and T-9006, which test the same contract's codes. The expected-operations file sits in `backend/src/test/resources/contract/`, and the test plan's path is "for example".
- **SpikeChecksTests checks constraint names as well as SQLSTATEs.** It's stricter than the catalog's titles ("is refused") and agrees with them. The review chat checked that all 30 outcomes match the frozen `spike-result.txt` (PostgreSQL 17.11).
- **New step 7 values not in any frozen document:** Bucket4j 8.20.0, Mailpit v1.33.0, openapi-diff-core 2.1.7 in test scope, port 5433, the Compose project name, `SEHATII_MAIL_FROM` and `SEHATII_TRUSTED_PROXIES` (neither is a secret, security summary 1.2, section 6), and Modulith 2.1.1 with its GH-1942 filter. They are step 7's own decisions (S7-xx) and pins, and 19.18 indexes them.
- **Plan 1.8's step 8 and the kickoff client:** the backend answers on 8080 under `/api/v1`, with 403 `CSRF_INVALID` and 401 `NOT_AUTHENTICATED` as the client expects (D6's dev run). That matches log 17.7.3 and `frontend-kickoff_v1.1`.
- **Security summary 1.2, section 9, item 5** asks for "a login, an OTP and a booking". Under S7-27 A, T-9003 covers what exists and slice 1 adds the rest, so the summary doesn't change.

## 4. Fixes to step 7's own files

These files aren't frozen, so they get a new version, not a change note. Items 1 to 4 are in this delivery.
1. **Step7-choices 1.7:** S7-24 A and S7-25 A are final (your message of 10 November 2026). This check's S7-26 to S7-28 are in section 8 below, as step 6's end check held S6-18 and S6-19.
2. **Skeleton guide 0.9:**
   - D6's run is recorded: 75 tests, 1 container, 2 contexts, 84 of 85 checks PASS, and the one FAIL was false;
   - PR 3 is merged as 4f0ef15, and your D6 hours (30 minutes) are recorded;
   - 27.1 is corrected: GCM's folder depends on the Git for Windows build, not its age (your 2.55 uses `mingw64`);
   - a new section 31 covers the README pull request.
3. **Tools step7-d6 1.1:** the test-setup check strips Java comments before it looks for `@ServiceConnection`. D6's FAIL came from the word in `TestcontainersConfiguration`'s own comment, and the 1-container count proved there's no such bean. I checked the two regular expressions in Python, which reads them the same way: D6's file no longer matches, D5's file (which declares the bean) still does, with LF and with CRLF. PowerShell itself didn't run here.
4. **The monorepo's README:** the WSL line now says "depending on your Git for Windows build, it's in `ucrt64/bin` or `mingw64/bin`", and keeps the `ls` check. It needs one small pull request (guide 31). CI's `backend` job skips a README-only change, and a skipped job satisfies the required check.

5. **Stale tags in test comments.** `DatabaseTestBase`, `WebTestBase`, `WebTestSupport` and `SeedChecksTests` still call S7-20, S7-24 and S7-25 "PROPOSAL, recommended A" in their Javadoc, though all three are decided. It's comments only, so it doesn't justify a pull request of its own. I'd fix them in slice 1's first pull request.

None of this needs a rerun of the evidence script: no source or test changes.

## 5. What the freeze will do

After the review chat's verdict and your final choices:
1. `tools/step7-freeze_v1.0/apply_cn8.py` applies `cn8_edits.py` with the final options to step 6's frozen files. As in step 6, every replacement asserts that its "before" text is found as often as it says, so a moved text fails the run. `check_cn8.py` already showed that every edit applies (section 0).
2. **Written by hand** from CN-008's appendices:
   - plan 1.9's step 7 section, row 1.9 and section 8.2 (appendix A);
   - log 2.8's 19.17 and 19.18 (appendix B);
   - the cahier's 2.8 block (appendix C);
   - each new version's header and its "What changed" lines.
3. **Produced** (every old version kept):
   - log 2.8, cahier 2.8, plan 1.9 (`planv1.9.md`);
   - test plan 1.2, test catalog 1.2, traceability 1.7;
   - job catalog 1.2, migrations notes 1.4, deployment 1.1, work-plan 1.3, and work-plan-choices 1.3 if S7-28 is B;
   - `CN-008.md`, closed;
   - this check at 1.0, step7-choices 1.7 or 1.8 (if your markup changes anything), and the guide at 1.0.
4. **Checks after it:** a diff of each changed file against its frozen version, showing only CN-8's edits; the catalog's slice and tier counts against test plan 1.2's section 4; `check_v1d.py` (step 6 d3 1.1) on cahier 2.8 and traceability 1.7, since CN-8 moves no tier and it must still pass.
5. **Then:** the README's "Current versions" table, `Sehatii_step7_freeze_v1.0.zip`, and the handoff for step 9's first slice, written from the frozen files.

## 6. The schedule, by honest arithmetic

**What step 7 cost.**
- **Planned:** work-plan 1.2 sized step 7 at 38.5, 67 and 113.5 hours, or 87.5 planned with the buffer.
- **Calendar:** gantt 1.0 had it end around 19 November at speed 1.5, or 24 November at 1.0. It ran from step 6's freeze on 6 November to PR 3's merge on 10 November: five days.
- **Your logged build hours:** about 1 h (D1, an estimate), 1 h (D2, an estimate), 20 min (D3), 25 min (D4 with v1.1), 1 h (D5) and 30 min (D6), so about **4.3 hours**. Review hours weren't tracked.

**What that says, and what it doesn't.** The hours log measures the time your hands were on the keyboard running what the working chat wrote. It leaves out reading the guide, the review chat, and waiting. S6-10 C's rule at calibration 1 divides the planned hours by the logged ones. On step 7 alone that gives 87.5 / 4.3 ≈ 20. Against a break-even near 2, that number decides nothing. Measured against capacity, the same five days were worth 5 × 45 / 7 = 32.1 hours, which gives a speed of 87.5 / 32.1 ≈ **2.7**. That's a lower bound: some of those days also went to step 6's freeze and other non-build work. This is S7-28.

**The break-evens today** (`calibration_check.py --on 2026-11-10 --done S7`: 26 days to 6 December, 167.1 hours of capacity, coordination left 14.7 hours):

| Your non-build hours left (`--fixed-left`) | D (demo-path) | B (booking-first) |
|---|---|---|
| 13.1 (the freeze's figure; step 7's reviews and the monorepo are now mostly spent, so it's high) | 2.05 | 1.47 |
| 8 | 1.97 | 1.42 |
| 5 | 1.93 | 1.39 |

**Read plainly:** if slice 1 goes at step 7's pace (about 2.7 by capacity), the demo-path order fits with room to spare. One data point isn't a speed, though. Step 7 was mostly code written for you and run by you. Slice 1 adds the frontend's integration, the team's questions and real endpoints, and calibration 1 measures step 7 and slice 1 together, as S6-10 C says. Nothing in the plan changes until then. The risk is unchanged: the instructor's real date (OP-03) could still move 6 December.

## 7. What's still unverified or waiting

| Item | Why | Where it's settled |
|---|---|---|
| The phone library on real numbers (TC-16, S7-08 A) | Not run: `backend/local/phones.txt` doesn't exist | Your 5-minute run before the freeze (guide 2.2); CN8-13's OP-06 text |
| The Projects board (TC-10) | Not confirmed | Your answer |
| The kickoff package sent (P-06), the shell by 12 November (P-07) | Not confirmed | Your answer; P-07's fallback on 12 November |
| The manual scripts' first batch (P-04) | Due 10 November; status unknown | Your answer; the working chat drafts missing flows if asked |
| The instructor's answers (OP-03) | None yet | 12 November in person; CN-8 or CN-9 |
| The demo behind the tunnel (deployment 1.0, S7-18 A) | Only the laptop half is checked (Secure only with `X-Forwarded-Proto`) | Step 10, live |
| Native Linux | WSL 2 is verified; a native Linux machine isn't | Whenever someone has one; CI's Ubuntu runner covers the build and tests |
| Newer releases on Central (D6's pin check) | Bucket4j 8.22.0, libphonenumber 9.0.43, Mailpit 1.33.1; Boot 4.2.0 and Modulith 2.2.0 are only release candidates | Nothing: a version moves only through a choice and a library check. libphonenumber stays at 9.0.42 by log 4.8 |
| Slice speed | Step 7 is one data point (section 6) | Calibration 1, after slice 1 |

## 8. Three choices for you

### S7-26 The API tests of EP-001, EP-004 and EP-005

**The problem.** S7-06 A has step 7 expose five operations, and CN-8's C8-02 moved their six API and permission tests to S7. Step 7 built three of them: T-4021, T-4022 and T-5010, the SMS panel's. T-4001, T-4004 and T-4005 don't exist. Each says "success status and the specific error; permission per role" for CSRF, refresh and logout. Their behaviour is exercised under other IDs: T-9006 (the CSRF refusal on EP-004 and EP-022), T-9007 (the cookies EP-001 and EP-004 set), and T-2012 and the refresh rotation (EP-004). The per-role matrix isn't.

**Options.**
- **A. Move only the three that exist to S7; T-4001, T-4004 and T-4005 stay in slice 1.** Slice 1 writes them with the login it builds, which gives "per role" real sessions to test against. Its definition of done already requires them (P-17). S7 counts 61 and slice 1 counts 31. Nothing to do before the freeze.
- **B. Write the three now and move all six,** as C8-02 proposed. A small `AuthEndpointsTests` covering anonymous and each role through the existing helpers. About an hour of your time with the run and its pull request, plus a review round before the freeze. S7 counts 64 and slice 1 counts 28.
- **C. Move none;** all six stay in slice 1, as catalog 1.1 has them. That undoes the part of C8-02 that's already true: the three panel tests run in step 7's CI today.

**Recommendation: A.** It records what exists, costs nothing before the freeze, and the three tests aren't lost: they're in slice 1's list with its done rule. B is fine if you want step 7's five operations fully covered under their own IDs before slice 1 starts. But the behaviours that matter for the frontend (the 403 and 401 the kickoff client relies on) are already in CI.

**Final choice:**

### S7-27 What T-9003 and T-9004 cover

**The problem.** C8-06: both are S7 rows that name endpoints built in slices 1, 3, 6 and 7. Step 7 built the mechanisms. T-9004's limiter answers 429 `RATE_LIMITED` with `Retry-After`, on a test endpoint with the login limit. T-9003's masking is checked on a session, a refresh, a replay, a simulated SMS, a booking, a database refusal and a 500. Left as they are, the two S7 rows can't be "done" until slice 7.

**Options.**
- **A. Retitle both to what step 7 proves, and leave them in S7** (CN8-06's text). For T-9004, the per-endpoint 429 is already in nine API tests' titles (T-4003, T-4006, T-4008, T-4016, T-4017, T-4019, T-4050, T-4100, T-4111 name `RATE_LIMITED` or `OTP_RATE_LIMITED`), so nothing is added. For T-9003, slice 1 adds its login and OTP cases to the same test, as its own comment already says.
- **B. Split them:** S7 keeps the mechanism rows, and new rows (new T- IDs) per slice carry the endpoint cases. That's more rows for what the API tests and one extended test already cover, and new IDs need your approval (handoff 1.3: no invented tests).
- **C. Leave both as they are.** S7 never closes cleanly, and slice 1's done rule can't tick them either.

**Recommendation: A.** It matches the tests that exist, adds no IDs, and each later case is owned by a row that already exists.

**Final choice:**

### S7-28 What calibration 1 measures

**The problem.** Section 6. S6-10 C's rule (work-plan-choices 1.2) and plan 1.8, section 2, measure your speed f1 as the planned hours of step 7 and slice 1's first pass divided by the hours you logged on them. On step 7, the logged build hours were about 4.3 against 87.5 planned, so f1 would be about 20. That's not a real speed. The hours log catches your hands-on time, not the time the work took out of your 45-hour weeks: reading, the review chat, waiting for the working chat. The break-evens D and B are computed against those 45-hour weeks. The comparison is only fair if f1 is measured in the same units.

**Options.**
- **A. Keep the rule as written.** f1 = planned / logged. At step 7's ratio it says demo-path whatever slice 1 does, so calibration 1 stops being a decision.
- **B. Measure against capacity.** f1 = planned hours done ÷ (days elapsed × 45 / 7 − the non-build hours logged in those days). It uses the same capacity model as D and B and needs no new logging, only the dates and the non-build hours you already log. Step 7 alone: about 2.7, a lower bound. CN8-16 amends plan section 2 and S6-10 C's rule (work-plan-choices 1.3). `calibration_check.py` doesn't change.
- **C. Log every project hour,** build, review and the chats, and keep planned / logged. It's the right quantity if the log is complete. But step 7's review hours weren't tracked, so step 7 can't be measured this way, and it depends on logging discipline from now on.

**Recommendation: B.** It's honest with the data you have, it uses the units the break-evens use, and it can't be inflated by what goes unlogged. Its weakness: it assumes the elapsed days were project days. A week lost to exams would read as a slow speed, which is the conservative mistake. Keep logging build and non-build hours: B needs the non-build ones, and the build ones still show where the time went.

**Final choice:**
