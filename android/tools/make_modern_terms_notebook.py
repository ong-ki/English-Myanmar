"""Writes translate_modern_terms.ipynb, which translates new_modern_terms.tsv on a free Google Colab GPU.

    python3 make_modern_terms_notebook.py [terms.tsv]

Each line of the terms file is: headword, word type, English example sentence, category (no header).
The notebook translates every headword and every example sentence into Burmese, and each translation
back into English, like translate_examples.ipynb does. It gives back modern_terms_translations.json;
import_modern_terms.py turns that into modern_terms_review.tsv for checking by hand.
"""

import sys
from pathlib import Path

from make_translation_notebook import build

HERE = Path(__file__).resolve().parent
TERMS = HERE / "new_modern_terms.tsv"
OUTPUT = HERE / "translate_modern_terms.ipynb"
RESULT = "modern_terms_translations.json"

INTRO = f"""# Translate the new modern terms into Burmese

1. Menu **Runtime → Change runtime type → T4 GPU → Save**
2. Menu **Runtime → Run all**
3. Keep this tab open. `{RESULT}` downloads by itself at the end (a few minutes).

Each headword and each example sentence is translated, then translated back into English so that
mistakes are easy to spot. To finish early, press ■ on the last cell, change `STOP_HERE` to `True`
in it and run it again: that downloads what is done so far. If your browser blocks the download,
use the folder icon on the left."""


def read_terms(path: Path) -> list[list[str]]:
    rows = []
    for number, line in enumerate(path.open(encoding="utf-8"), 1):
        if not line.strip():
            continue
        row = line.rstrip("\n").split("\t")
        assert len(row) == 4 and all(row), f"{path.name} line {number}: expected 4 filled columns, got {row!r}"
        rows.append(row)
    return rows


def main() -> None:
    terms = read_terms(Path(sys.argv[1]) if len(sys.argv) > 1 else TERMS)
    # Headwords first, so that stopping early still leaves every word with a translation.
    texts = [headword for headword, *_ in terms] + [example for _, _, example, _ in terms]
    build(list(dict.fromkeys(texts)), OUTPUT, RESULT, INTRO)


if __name__ == "__main__":
    main()
