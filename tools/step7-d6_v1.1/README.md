# tools/step7-d6_v1.1

D6's evidence script with one fix, from step 7's end-of-step check (`docs/05-plan/step7-end-check_v0.1.md`, section 4). `tools/step7-d6_v1.0/` stays as D6's record, with its `d6-result.txt`.

| File | What changed |
|---|---|
| `run-d6-evidence.ps1` | The test-setup check strips Java comments (`/* … */` and `// …`) before it looks for `@ServiceConnection` in `TestcontainersConfiguration.java`. D6's run failed that check on the word in the class's own comment. The 1-container count showed no such bean. Nothing else changed |
| `check-pins.ps1` | Unchanged from `tools/step7-d3_v1.0/` |

The two regular expressions were checked in Python on D6's file (no match now) and D5's (a match: it declares the bean), with LF and CRLF line endings. PowerShell didn't run here. No rerun is needed for the freeze: nothing in the code changed since D6's run. Use this version for any later run.

    powershell -ExecutionPolicy Bypass -File tools\step7-d6_v1.1\run-d6-evidence.ps1 -Repo C:\path\to\sehatii
