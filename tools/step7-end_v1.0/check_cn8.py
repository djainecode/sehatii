"""Check CN-8's edits (cn8_edits.py) against the step 6 freeze, then dry-apply the recommended options.

  python -I tools\\step7-end_v1.0\\check_cn8.py <folder where Sehatii_step6_freeze_v1.0.zip is unzipped>

1. Every edit's "before" text, all options included, occurs in its frozen file exactly as many times as it says
   (1 unless said). Line endings are compared as they are (the CSVs are CRLF; the edits' "\n" become CRLF there).
2. The recommended options (RECOMMENDED) are applied to copies in memory, in list order, each edit's "before"
   counted again at the moment it applies, so two edits can't fight over one text. Anchors (after=None) are only
   counted. For each file it prints the lines changed, and for the CSVs that the line count and CRLF are kept.
3. No file in the freeze is written. Exit code 0 if everything holds, 1 otherwise.
"""
import difflib, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from cn8_edits import EDITS, RECOMMENDED


def read(root, rel):
    with open(os.path.join(root, rel), "rb") as f:
        return f.read().decode("utf-8")


def eol(text):
    return "\r\n" if "\r\n" in text else "\n"


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    root = sys.argv[1]
    ok = True
    texts = {}
    print("1. Every 'before' text in the freeze")
    for e in EDITS:
        if e["file"] not in texts:
            texts[e["file"]] = read(root, e["file"])
        t = texts[e["file"]]
        before = e["before"].replace("\n", eol(t))
        n = t.count(before)
        want = e.get("count", 1)
        when = " [%s %s]" % e["when"] if e.get("when") else ""
        good = n == want
        ok &= good
        print("  %s  %-7s %-26s %-58s found %d, expects %d%s" % (
            "ok  " if good else "FAIL", e["item"], e["target"], e["what"][:58], n, want, when))

    print("\n2. The recommended options applied (%s)" % ", ".join("%s %s" % kv for kv in sorted(RECOMMENDED.items())))
    new = dict(texts)
    for e in EDITS:
        if e.get("when") and RECOMMENDED.get(e["when"][0]) != e["when"][1]:
            continue
        t = new[e["file"]]
        nl = eol(t)
        before = e["before"].replace("\n", nl)
        n = t.count(before)
        if n != e.get("count", 1):
            ok = False
            print("  FAIL  %s %s: found %d at apply time" % (e["item"], e["what"], n))
            continue
        if e["after"] is not None:
            new[e["file"]] = t.replace(before, e["after"].replace("\n", nl))
    for rel in sorted(new):
        old_lines, new_lines = texts[rel].splitlines(), new[rel].splitlines()
        changed = sum(1 for d in difflib.ndiff(old_lines, new_lines) if d[:2] in ("- ", "+ "))
        note = ""
        if rel.endswith(".csv"):
            same_count = len(old_lines) == len(new_lines)
            crlf = new[rel].count("\r\n") == texts[rel].count("\r\n")
            ok &= same_count and crlf
            note = "; lines %d -> %d, CRLF kept: %s" % (len(old_lines), len(new_lines), crlf)
        print("  %-55s %4d line(s) removed or added%s" % (rel, changed, note))
    print("\nRESULT: %s" % ("PASS" if ok else "FAIL"))
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
