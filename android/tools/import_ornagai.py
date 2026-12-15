#!/usr/bin/env python3
"""Build extended_words.tsv, the large English-Burmese word list behind the main dictionary.

Source: https://github.com/saturngod/ornagai-V2 (shell/entab.tsv), MIT licence, (c) 2010 Htain Lin
Shwe. Its readme says the words come from the "MZ dictionary"; check the rights before publishing.

    python3 android/tools/import_ornagai.py path/to/entab.tsv path/to/myanmar-tools-1.2.0.jar \
        path/to/tatoeba path/to/wordnet

The tatoeba folder holds eng_sentences.tsv, mya_sentences.tsv and mya-eng_links.tsv from tatoeba.org; the
wordnet folder holds the WordNet files data.noun, data.verb, data.adj and data.adv.

Needs Java, to convert the old Zawgyi text to Unicode. Each output line is:
headword, word type, short Burmese meaning, all meanings ("|" between lines), other spellings (";"),
slang and phrases, example sentences.
Saved words are remembered by line number, so only append to the result once people use it.
"""

import re
import subprocess
import sys
from pathlib import Path

from ornagai_extras import add_extras

TOOLS = Path(__file__).resolve().parent
OUTPUT = TOOLS.parent / "app/src/main/assets/extended_words.tsv"

BURMESE = re.compile("[က-႟]")
LETTER = re.compile("[\u1000-\u102a]")
SHORT_MEANING = 40

# Source label -> word type in the app's filter, and the label above its meanings.
FORMS = {
    "n[pl]": ("Noun", "Plural"), "v[pt]": ("Verb", "Past tense"), "v[pp]": ("Verb", "Past participle"),
    "v[ing]": ("Verb", "-ing form"), "v[ping]": ("Verb", "-ing form"), "v[sg]": ("Verb", "-s form"),
    "adj[com]": ("Adjective", "Comparative"), "adj[er]": ("Adjective", "Comparative"),
    "adj[sup]": ("Adjective", "Superlative"), "adj[est]": ("Adjective", "Superlative"),
}


def word_type(label: str) -> tuple[str, str]:
    label = label.strip().lower().replace("​", "")
    if label in FORMS:
        return FORMS[label]
    if "idm" in label or "phr" in label or "interj" in label or label == "int":
        return "Expression", "Expression"
    first = re.split(r"[^a-z]+", label.strip("( "))[0]
    if first in ("n", "pl", "abbr"):
        return "Noun", "Abbreviation" if first == "abbr" else "Noun"
    if first in ("v", "vt", "vi", "aux", "modal"):
        return "Verb", "Verb"
    if first in ("adj", "pred", "attrib"):
        return "Adjective", "Adjective"
    if first == "adv":
        return "Adverb", "Adverb"
    names = {"pron": "Pronoun", "prep": "Preposition", "conj": "Conjunction", "det": "Determiner",
             "pref": "Prefix", "suff": "Suffix", "art": "Article", "indef": "Pronoun"}
    return names.get(first, "Word"), names.get(first, "Word")


def clean_headword(raw: str) -> tuple[str, list[str]]:
    """The headword as shown, and its other spellings."""
    text = re.sub(r"\s+", " ", raw.replace("\xa0", " ").replace("’", "'").replace("_", "-")).strip()
    text = re.sub(r"^v (?=\w+ \w)", "", text)
    text = re.sub(r"(?<=[a-z])\d$", "", text)
    others = []
    if re.search(r"i[sz]e, ?-ise$", text):
        text = re.sub(r", ?-ise$", "", text)
        others.append(re.sub(r"ize$", "ise", text))
    for note in re.findall(r"\((?:also|US|Brit)\s+([^()]+)\)", text):
        others += [part.strip() for part in re.split(r"[,;]", note)]
    text = re.sub(r"\s*\((?:also|US|Brit)\b[^()]*\)?", "", text)
    text = re.sub(r"\bsth\b", "something", re.sub(r"\bsb\b", "someone", text))
    text = re.sub(r"\(\s+", "(", re.sub(r"\s+\)", ")", text)).strip(" ,.;")
    if text.isupper() and len(text) > 5:
        text = text.lower()
    return text, [other for other in others if re.search("[A-Za-z]", other)]


def split_meanings(text: str) -> list[str]:
    meanings = []
    for part in re.split(r"\s*။\s*", re.sub(r"\s+", " ", text.replace("ဧ။်", "၏"))):
        # Grammar codes of the printed dictionary: [C, U], "~ of sth", and an I before the next type.
        part = re.sub(r"\[[^\]]*\]|~", "", part)
        part = re.sub(r"^\s*I\s+(?=[\u1000-\u109f(])", "", part).strip(" .၊|;,")
        if part.count("(") != part.count(")"):
            part = part.strip("() ")
        if LETTER.search(part) and part not in meanings:
            meanings.append(part)
    return meanings


def short_meaning(meanings: list[str]) -> str:
    """One meaning that fits on a card, without the notes in brackets."""
    plain = [re.sub(r"\s*\([^()]*\)\s*", " ", meaning).strip() for meaning in meanings]
    plain = [meaning for meaning in plain if BURMESE.search(meaning)] or meanings
    best = next((meaning for meaning in plain if len(meaning) <= SHORT_MEANING), plain[0])
    if len(best) <= SHORT_MEANING:
        return best
    cut = max(best.rfind(" ", 0, SHORT_MEANING), best.rfind("၊", 0, SHORT_MEANING))
    return best[:cut].strip(" ၊") + "…" if cut > 10 else best


def to_unicode(lines: list[str], jar: str) -> list[str]:
    result = subprocess.run(
        ["java", "-cp", jar, str(TOOLS / "ZawgyiToUnicode.java")],
        input="\n".join(lines) + "\n", capture_output=True, check=True, encoding="utf-8")
    converted = result.stdout.split("\n")[:-1]
    assert len(converted) == len(lines)
    return converted


def main() -> None:
    source, jar, tatoeba, wordnet = sys.argv[1:]
    rows = []
    for line in Path(source).read_text(encoding="utf-8", errors="replace").split("\n"):
        fields = line.replace("​", "").replace("\r", "").split("\t")
        if len(fields) == 3:
            rows.append(fields)
    definitions = to_unicode([row[2] for row in rows], jar)

    words: dict[str, dict] = {}
    links: list[tuple[str, str]] = []
    for (raw, label, _), definition in zip(rows, definitions):
        headword, others = clean_headword(raw)
        if not re.search("[A-Za-z]", headword) or len(headword) > 60 or "+" in headword:
            continue
        meanings = split_meanings(definition)
        if not meanings:
            # "(US) AEROPLANE" only points at another entry.
            target = re.sub(r"\(.*?\)", "", definition).strip(" .").lower()
            if re.fullmatch(r"[a-z][a-z' -]+", target):
                links.append((headword, target))
            continue
        word = words.setdefault(headword.lower(), {"headword": headword, "others": [], "senses": []})
        if headword.islower():
            word["headword"] = headword
        word["others"] += [other for other in others if other not in word["others"]]
        kind, name = word_type(label)
        known = next((sense for sense in word["senses"] if sense[1] == name), None)
        if known:
            known[2].extend(meaning for meaning in meanings if meaning not in known[2])
        else:
            word["senses"].append((kind, name, meanings))

    for headword, target in links:
        if target in words and headword.lower() not in words:
            words[target]["others"].append(headword)

    # Common words that Ornagai lacks: headword, word type, meanings.
    for line in (TOOLS / "extra_words.tsv").read_text(encoding="utf-8").splitlines():
        headword, kind, meanings = line.split("\t")
        if headword.lower() not in words:
            words[headword.lower()] = {"headword": headword, "others": [], "senses": [(kind, kind, meanings.split("|"))]}

    output = []
    for key in sorted(words):
        word = words[key]
        senses = word["senses"]
        # A word of its own comes before a form of another word: "left" is more than "leave".
        senses.sort(key=lambda sense: sense[1] in {name for _, name in FORMS.values()})
        lines = []
        for _, name, meanings in senses:
            if len(senses) > 1:
                lines.append(name)
            lines += ["• " + meaning for meaning in meanings]
        fields = [word["headword"], senses[0][0], short_meaning(senses[0][2]), "|".join(lines), ";".join(word["others"])]
        assert not any("\t" in field or "\n" in field for field in fields)
        output.append(fields)
    add_extras(output, OUTPUT.with_name("dictionary_seed.json"), Path(tatoeba), Path(wordnet))
    OUTPUT.write_text("".join("\t".join(fields) + "\n" for fields in output), encoding="utf-8")
    print(f"{len(output)} words, {OUTPUT.stat().st_size / 1_000_000:.1f} MB")


if __name__ == "__main__":
    main()
