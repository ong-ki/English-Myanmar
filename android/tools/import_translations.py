"""Adds the result of translate_examples.ipynb to example_translations.tsv.

    python3 import_translations.py path/to/example_translations.json

A new translation replaces the older one of the same sentence. Run import_ornagai.py afterwards.
"""

import json
import sys
from pathlib import Path

OUTPUT = Path(__file__).with_name("example_translations.tsv")

rows = {}
if OUTPUT.exists():
    for line in OUTPUT.open(encoding="utf-8"):
        row = line.rstrip("\n").split("\t")
        rows[row[0]] = row
before = len(rows)
new = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
for row in new:
    assert len(row) == 3 and all(isinstance(part, str) for part in row), f"Unexpected row: {row!r}"
    english, burmese, back = (" ".join(part.split()) for part in row)
    if burmese:
        rows[english] = [english, burmese, back]
OUTPUT.write_text("".join("\t".join(row) + "\n" for row in rows.values()), encoding="utf-8")
print(f"{len(new)} read, {before} before, {len(rows)} now")
