# tools/step7-end_v1.0

The evidence for step 7's end-of-step check (`docs/05-plan/step7-end-check_v0.1.md`) and CN-8's final draft (`docs/00-baseline/change-notes/CN-008_v0.6.md`).

| File | What it is |
|---|---|
| `cn8_edits.py` | CN-8's text edits as data: item, frozen file, target version, exact text before and after, how often the "before" occurs, and the choice an edit depends on (S7-26, S7-27, S7-28). Anchors (after = None) mark the parts the freeze writes by hand from CN-008's appendices. The freeze's apply script imports this list with the final options |
| `check_cn8.py` | Checks every "before" text against the step 6 freeze (every option included), then dry-applies the recommended options in order and reports the lines each file changes. For the CSVs it checks that the line count and CRLF are kept. It writes nothing |
| `check_cn8-result.txt` | Its output in my session on `Sehatii_step6_freeze_v1.0.zip`: PASS, 58 edits, 11 files |

Run it (Python 3, from the documents repository's root, with the step 6 freeze unzipped into its own folder):

    python -I tools\step7-end_v1.0\check_cn8.py C:\path\to\unzipped\step6-freeze
