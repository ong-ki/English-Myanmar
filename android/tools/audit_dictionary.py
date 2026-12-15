#!/usr/bin/env python3
"""Checks both word lists for missing Burmese and weak meanings.

    python3 audit_dictionary.py [path/to/wordnet [path/to/tatoeba [report.tsv]]]

The main dictionary (dictionary_seed.json) must have Burmese for every sentence: the script fails if not.
For the extended list (extended_words.tsv, if present) it only counts. With WordNet it also finds words whose
meaning is too narrow: a sentence has a sound machine translation that was refused only because the
word's meanings are not in it, as with "reinforcement", which only meant the soldiers. With Tatoeba it
sorts those by how common the word is, and with a report path it writes them there.
"""

import json
import re
import sys
from collections import Counter
from pathlib import Path

from ornagai_extras import alike, tokens

TOOLS = Path(__file__).resolve().parent
ASSETS = TOOLS.parent / "app/src/main/assets"
LATIN = re.compile("[A-Za-z]")
# Zawgyi puts the vowel sign e before its consonant and uses code points that Burmese in Unicode does not.
ZAWGYI = re.compile(r"(?:^|[\s(၊။])ေ[က-အ]|[ၚ-႟]")


def problems_of(text: str) -> list[str]:
    found = []
    if not text.strip():
        found.append("empty")
    if ZAWGYI.search(text):
        found.append("Zawgyi")
    if text.count("(") != text.count(")"):
        found.append("unbalanced brackets")
    return found


def audit_main() -> int:
    entries = json.loads((ASSETS / "dictionary_seed.json").read_text(encoding="utf-8"))
    sentences = [(entry["englishWord"], item) for entry in entries for item in entry["exampleSentences"]]
    slang = [(entry["englishWord"], item) for entry in entries for item in entry["localSlang"]]
    missing = [(word, item["english"]) for word, item in sentences if not item["burmese"].strip()]
    missing += [(word, item["exampleEnglish"]) for word, item in slang
                if item["exampleEnglish"].strip() and not item["exampleBurmese"].strip()]
    faulty = [(entry["englishWord"], field, problem) for entry in entries
              for field in ("burmeseWord", "meaning") for problem in problems_of(entry[field])]
    faulty += [(word, "sentence", problem) for word, item in sentences for problem in problems_of(item["burmese"])]
    doubles = [(entry["englishWord"], a["english"]) for entry in entries
               for i, a in enumerate(entry["exampleSentences"]) for b in entry["exampleSentences"][i + 1:]
               if alike(a["english"], b["english"])]
    print("Main dictionary")
    print(f"  {len(entries)} entries, {len(sentences)} example sentences, {len(slang)} slang items")
    print(f"  missing Burmese: {len(missing)}")
    print(f"  meanings or sentences with faults (empty, Zawgyi, brackets): {len(faulty)}")
    print(f"  near-duplicate sentences in one entry: {len(doubles)}")
    for item in (missing + faulty + doubles)[:20]:
        print("   ", *item)
    return len(missing)


def audit_extended(wordnet: Path | None, tatoeba: Path | None, report: Path | None) -> None:
    path = ASSETS / "extended_words.tsv"
    if not path.exists():
        print("Extended list: not present")
        return
    rows = [line.rstrip("\n").split("\t") for line in path.open(encoding="utf-8")]
    sentences = [(row[0], *item.split("~")) for row in rows for item in row[6].split("|") if item]
    phrases = [(row[0], *item.split("~")) for row in rows for item in row[5].split("|") if item]
    missing = [(word, english) for word, english, burmese in sentences if not burmese]
    phrase_missing = [item for item in phrases if item[5] and not item[6] and not item[7]]
    texts = [[item.split("~")[0] for item in row[6].split("|") if item] for row in rows]
    doubles = sum(1 for items in texts for i, a in enumerate(items) for b in items[i + 1:] if alike(a, b))
    raw = [(row[0], line) for row in rows for line in row[3].split("|") if line.startswith("• ")
           and (LATIN.search(re.sub(r"\([^()]*\)", "", line)) or problems_of(line[2:]))]
    print("Extended list (Ornagai)")
    print(f"  {len(rows)} words, {len(sentences)} example sentences "
          f"in {len({word for word, *_ in sentences})} words")
    print(f"  sentences missing Burmese: {len(missing)} ({len(set(e for _, e in missing))} different), "
          f"in {len({word for word, _ in missing})} words")
    print(f"  phrase examples missing Burmese: {len(phrase_missing)}")
    print(f"  near-duplicate sentences in one word: {doubles}")
    print(f"  meaning lines with English text, Zawgyi or broken brackets: {len(raw)} in {len({w for w, _ in raw})} words")
    if not wordnet:
        return

    from translation_check import Translations
    translations = Translations(TOOLS / "example_translations.tsv", wordnet)
    kinds = {row[0]: row[1] for row in rows}
    narrow = Counter(word for word, english in missing
                     if english in translations._rows and translations._sound_once(english, *translations._rows[english]))
    print(f"  words whose meanings are probably too narrow: {len(narrow)} "
          f"(a sound translation of their sentence was refused because the meaning is not in it)")
    if tatoeba:
        common = Counter()
        for line in (tatoeba / "eng_sentences.tsv").open(encoding="utf-8"):
            words = tokens(line.rsplit("\t", 1)[-1])
            common.update(" ".join(words[i:i + n]) for n in (1, 2, 3) for i in range(len(words) - n + 1))
        order = sorted(narrow, key=lambda word: -common[" ".join(tokens(word))])
    else:
        order = sorted(narrow)
    meanings = {row[0]: row[3] for row in rows}
    if report:
        report.write_text("".join(f"{word}\t{kinds[word]}\t{common[' '.join(tokens(word))] if tatoeba else ''}\t"
                                  f"{meanings[word]}\n" for word in order), encoding="utf-8")
        print(f"  list written to {report}")


if __name__ == "__main__":
    args = [Path(arg) for arg in sys.argv[1:]]
    failed = audit_main()
    audit_extended(*(args + [None] * 3)[:3])
    sys.exit(1 if failed else 0)
