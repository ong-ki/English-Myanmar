#!/usr/bin/env python3
"""Build extended_words.tsv, the large English-Burmese word list behind the main dictionary.

Source: https://github.com/saturngod/ornagai-V2 (shell/entab.tsv), MIT licence, (c) 2010 Htain Lin
Shwe. Its readme says the words come from the "MZ dictionary"; check the rights before publishing.

    python3 android/tools/import_ornagai.py path/to/entab.tsv path/to/myanmar-tools-1.2.0.jar \
        path/to/tatoeba path/to/wordnet

The tatoeba folder holds eng_sentences.tsv, mya_sentences.tsv and mya-eng_links.tsv from tatoeba.org; the
wordnet folder holds the WordNet files data.noun, data.verb, data.adj and data.adv. Pronunciations come from
the CMU Pronouncing Dictionary (see pronunciation.py).

Needs Java, to convert the old Zawgyi text to Unicode. Each output line is:
headword, word type, short Burmese meaning, all meanings ("|" between lines), other spellings (";"),
slang and phrases, example sentences, English pronunciation (IPA without slashes, or empty).
Corrected meanings are in meaning_fixes.tsv (by hand) and claude_meanings.tsv (reviewed by Claude), and sentence
translations that need no check in manual_translations.tsv (by hand) and claude_translations.tsv (by Claude).
Saved words are remembered by line number, so the words of the current list keep their lines (see
keep_line_numbers) and new words, such as those added to extra_words.tsv, go at the end. Example sentences
of the words in extra_examples.tsv (headword, English sentence) replace Tatoeba's for those words.
"""

import os
import re
import subprocess
import sys
from pathlib import Path

from ornagai_extras import add_extras
from pronunciation import pronounce
from translation_check import read_lines

TOOLS = Path(__file__).resolve().parent
SEED = TOOLS.parent / "app/src/main/assets/dictionary_seed.json"
ASSET = TOOLS.parent / "app/src/main/assets/extended_words.tsv"
# EXTENDED_WORDS_OUT writes the result elsewhere, for a trial run.
OUTPUT = Path(os.environ.get("EXTENDED_WORDS_OUT", ASSET))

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


# Labels of a part of speech in the meaning fixes, and the word type each belongs to.
SENSES = {name: kind for kind, name in FORMS.values()} | {
    name: name for name in ("Noun", "Verb", "Adjective", "Adverb", "Pronoun", "Preposition", "Conjunction",
                            "Determiner", "Expression", "Prefix", "Suffix", "Article")} | {"Abbreviation": "Noun"}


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


def keep_line_numbers(output: list[list[str]]) -> None:
    """Puts every word of the app's current list back on its line, and new words after them, in place.

    The app knows a word by its line (ExtendedWords.FIRST_ID + line), also in the saved words and on an
    open page, so a word that moved would open as another one."""
    if not ASSET.exists():
        return
    lines = [line.split("\t", 1)[0].lower() for line in read_lines(ASSET) if line.strip()]
    order = {headword: number for number, headword in enumerate(lines)}
    lost = set(order) - {fields[0].lower() for fields in output}
    assert not lost, f"{len(lost)} words of {ASSET.name} are gone, which moves the words after them: {sorted(lost)[:10]}"
    # A stable sort: the new words stay in alphabetical order after the old ones.
    output.sort(key=lambda fields: order.get(fields[0].lower(), len(order)))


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

    # Meanings in place of the source's: headword, then the meanings, "|" between them. A label such as "Verb"
    # starts a part of speech. Checked by hand in meaning_fixes.tsv, reviewed by Claude in claude_meanings.tsv.
    fixes = {}
    for name in ("claude_meanings.tsv", "meaning_fixes.tsv"):
        if (TOOLS / name).exists():
            fixes |= dict(line.split("\t") for line in (TOOLS / name).read_text(encoding="utf-8").splitlines())
    for headword, meanings in fixes.items():
        word = words[headword.lower()]
        senses = []
        for item in meanings.split("|"):
            if item in SENSES:
                senses.append((SENSES[item], item, []))
            else:
                if not senses:
                    senses.append((word["senses"][0][0], word["senses"][0][1], []))
                senses[-1][2].append(item)
        word["senses"] = [sense for sense in senses if sense[2]]
        word["reviewed"] = True

    output = []
    for key in sorted(words):
        word = words[key]
        senses = word["senses"]
        # A word of its own comes before a form of another word: "left" is more than "leave".
        if not word.get("reviewed"):
            senses.sort(key=lambda sense: sense[1] in {name for _, name in FORMS.values()})
        lines = []
        for _, name, meanings in senses:
            if len(senses) > 1:
                lines.append(name)
            lines += ["• " + meaning for meaning in meanings]
        fields = [word["headword"], senses[0][0], short_meaning(senses[0][2]), "|".join(lines), ";".join(word["others"])]
        assert not any("\t" in field or "\n" in field for field in fields)
        output.append(fields)
    keep_line_numbers(output)
    add_extras(output, SEED, Path(tatoeba), Path(wordnet))
    for fields in output:
        fields.append(pronounce(fields[0], fields[1]))
    OUTPUT.write_text("".join("\t".join(fields) + "\n" for fields in output), encoding="utf-8")
    print(f"{len(output)} words, {OUTPUT.stat().st_size / 1_000_000:.1f} MB")


if __name__ == "__main__":
    main()
