"""Turns the result of translate_modern_terms.ipynb into modern_terms_review.tsv, for checking by hand.

    python3 import_modern_terms.py path/to/modern_terms_translations.json [terms.tsv]

Nothing the app uses is changed. The review file has a header and one line per term:
    headword, type, category, Burmese headword, headword back in English,
    example, Burmese example, example back in English, check
check is "ok" when the headword survived the round trip in both translations; otherwise it says what to
look at. Machine translation of slang and new technical words is often literal, so every line still
needs a look. Approved lines can then go into extra_words.tsv (headword, type, Burmese meanings
separated by |), and the examples into claude_translations.tsv.
"""

import json
import re
import sys
from pathlib import Path

from make_modern_terms_notebook import TERMS, read_terms
from translation_check import SMALL, stem, words

OUTPUT = Path(__file__).with_name("modern_terms_review.tsv")
HEADER = ["headword", "type", "category", "burmese_headword", "headword_back",
          "example", "burmese_example", "example_back", "check"]
BURMESE = re.compile(r"[က-႟]")


def survives(headword: str, back: str) -> bool:
    """Whether every word of the headword, in any form ("layer", "layers"), is in the English that came back."""
    returned = words(back)
    found = lambda key: any(stem(other) == stem(key) or other.startswith(key) for other in returned)
    key = [word for word in words(headword) if word not in SMALL] or words(headword)
    return bool(key) and all(found(word) for word in key)


def check(headword: str, word: tuple[str, str], example: tuple[str, str]) -> str:
    problems = []
    for name, (burmese, back) in (("headword", word), ("example", example)):
        if not burmese:
            problems.append(f"no {name} translation")
        elif not BURMESE.search(burmese):
            problems.append(f"{name} not in Burmese")
        elif not survives(headword, back):
            problems.append(f"{name}: word lost on the way back")
    return "; ".join(problems) or "ok"


def main() -> None:
    translated = {}
    for row in json.loads(Path(sys.argv[1]).read_text(encoding="utf-8")):
        assert len(row) == 3 and all(isinstance(part, str) for part in row), f"Unexpected row: {row!r}"
        english, burmese, back = (" ".join(part.split()) for part in row)
        translated[english] = (burmese, back)
    terms = read_terms(Path(sys.argv[2]) if len(sys.argv) > 2 else TERMS)
    lines, flagged, missing = ["\t".join(HEADER)], 0, 0
    for headword, kind, example, category in terms:
        word = translated.get(" ".join(headword.split()), ("", ""))
        sentence = translated.get(" ".join(example.split()), ("", ""))
        verdict = check(headword, word, sentence)
        flagged += verdict != "ok"
        missing += not word[0] or not sentence[0]
        lines.append("\t".join([headword, kind, category, *word, example, *sentence, verdict]))
    OUTPUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{len(terms)} terms, {len(terms) - flagged} ok, {flagged} to check ({missing} not translated yet): {OUTPUT}")


if __name__ == "__main__":
    main()
