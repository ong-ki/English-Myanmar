"""Slang, phrases and example sentences for the words of extended_words.tsv. Used by import_ornagai.py.

Sentences come from Tatoeba (https://tatoeba.org, CC BY 2.0 FR). Only a few hundred of them have a
Burmese translation there; the others get one from example_translations.tsv if it passes translation_check.
"""

import json
import re
from collections import Counter, defaultdict
from pathlib import Path

from translation_check import Translations

SENTENCES_PER_WORD = 2
PHRASES_PER_WORD = 5
USES_PER_SENTENCE = 3
LONGEST_PHRASE = 5

FILLER = set("a an the i im you your he she it its we they me my him his her us our them their is am are was were be "
             "been do does did to of in on at for with and or so not no any some this that as by from up out off over "
             "down into have has had get go make take give put one ones someone something etc will would can".split())
RUDE = re.compile(r"\b(fuck\w*|shit\w*|bitch\w*|cunt\w*|dick|cock|whore\w*|slut\w*|rape\w*|rapist\w*|porn\w*|penis|vagina|"
                  r"nigg\w*|fag\w*|bastard\w*|suicide|sex\w*|naked|nude|masturbat\w*|damn\w*|asshole\w*|nazi\w*|hitler|"
                  r"kill\w*|murder\w*|jews?|muslims?|retard\w*)\b", re.I)
PLACEHOLDER = r"(?:someone|something|one's|one|etc)"


def tokens(text: str) -> list[str]:
    return re.findall(r"[a-z0-9]+(?:'[a-z]+)?", text.lower().replace("’", "'"))


def phrase_key(headword: str) -> str | None:
    """The part of an idiom that a sentence would contain word for word."""
    text = re.sub(r"\(.*?\)", " ", headword.lower())
    text = re.sub(rf"^\s*(?:{PLACEHOLDER}\s+)+|(?:\s+{PLACEHOLDER})+\s*$", "", text.strip())
    if "/" in text or "," in text or "…" in text or re.search(rf"\b{PLACEHOLDER}\b", text):
        return None
    return " ".join(tokens(text)) or None


def other_forms(word: str) -> list[str]:
    stem = word[:-1] if word.endswith("e") else word
    plural = word[:-1] + "ies" if re.search("[^aeiou]y$", word) else word + "s"
    return [plural, word + "es", stem + "ed", stem + "ing", word[:-1] + "ied"]


class Sentences:
    """Finds the clearest sentences for each wanted word or phrase."""

    def __init__(self, folder: Path, wanted: set[str]):
        translations = self._translations(folder)
        rows = []
        for line in (folder / "eng_sentences.tsv").open(encoding="utf-8"):
            number, _, text = line.rstrip("\n").split("\t")
            if not 12 <= len(text) <= 75 or not re.fullmatch(r"[A-Z][A-Za-z0-9 ,'’-]*[.!?]", text) or RUDE.search(text):
                continue
            words = tokens(text)
            if 3 <= len(words) <= 13:
                rows.append((text, words, translations.get(number, "")))
        common = Counter(word for _, words, _ in rows for word in set(words))

        self._best: dict[str, list] = defaultdict(list)
        for text, words, burmese in rows:
            # Names and rare words make an example harder than the word it explains.
            names = len(re.findall(r"(?<=[a-z,] )[A-Z][a-z]+", text)) + text.startswith(("Tom", "Mary", "Sami", "Ziri", "Yanni", "Layla"))
            rarity = sorted(common[word] for word in set(words))
            base = -abs(len(words) - 7) * 0.4 - names * 4 + (6 if burmese else 0)
            found = {" ".join(words[i:i + n]) for n in range(1, LONGEST_PHRASE + 1) for i in range(len(words) - n + 1)}
            for term in found & wanted:
                # The word itself may be rare; the hardest of the others is what counts.
                hardest = rarity[1] if " " not in term and len(rarity) > 1 and common[term] <= rarity[0] else rarity[0]
                score = base + min(len(str(hardest)), 5) * 1.5
                best = self._best[term]
                best.append((score, text, burmese))
                if len(best) > 60:
                    best.sort(key=lambda item: (-item[0], item[1]))
                    del best[20:]
        for best in self._best.values():
            best.sort(key=lambda item: (-item[0], item[1]))
        self._uses = Counter()

    @staticmethod
    def _translations(folder: Path) -> dict[str, str]:
        burmese = {}
        for line in (folder / "mya_sentences.tsv").open(encoding="utf-8"):
            number, _, text = line.rstrip("\n").split("\t")
            burmese[number] = text
        result = {}
        for line in (folder / "mya-eng_links.tsv").open(encoding="utf-8"):
            mine, english = line.split()
            if mine in burmese:
                result.setdefault(english, burmese[mine])
        return result

    def pick(self, terms: list[str], count: int) -> list[tuple[str, str]]:
        chosen: list[tuple[str, str]] = []
        for term in terms:
            for _, text, burmese in self._best.get(term, []):
                if len(chosen) == count:
                    return chosen
                words = set(tokens(text))
                alike = any(len(words & set(tokens(other))) / len(words | set(tokens(other))) > 0.5 for other, _ in chosen)
                if not alike and self._uses[text] < USES_PER_SENTENCE:
                    self._uses[text] += 1
                    chosen.append((text, burmese))
        return chosen


def pack(items: list[tuple]) -> str:
    """Items separated by "|" and their parts by "~"; neither occurs in the texts."""
    assert not any(mark in (part or "") for item in items for part in item for mark in "|~\t\n")
    return "|".join("~".join(part or "" for part in item) for item in items)


def add_extras(rows: list[list[str]], seed: Path, folder: Path, wordnet: Path) -> None:
    """Adds two columns to every row: its slang and phrases, and its example sentences."""
    phrases = defaultdict(list)  # content word -> phrases that use it
    keys = {}
    for headword, kind, short, *_ in rows:
        words = [word for word in tokens(headword) if word not in FILLER]
        if kind == "Expression" and len(tokens(headword)) > 1 and len(headword) <= 45:
            keys[headword] = phrase_key(headword)
            for word in set(words):
                phrases[word].append((headword, short))
        else:
            keys[headword] = " ".join(tokens(re.sub(r"\(.*?\)", "", headword)))

    slang = defaultdict(list)
    for entry in json.loads(seed.read_text(encoding="utf-8")):
        for item in entry["localSlang"]:
            for word in {word for word in tokens(item["term"]) if word not in FILLER}:
                slang[word].append((item["term"], item["register"], item["context"], item["burmeseNote"],
                                    item["exampleEnglish"], item["exampleBurmese"], item["audioAsset"]))

    wanted = {key for key in keys.values() if key}
    wanted |= {form for key in wanted if " " not in key for form in other_forms(key)}
    sentences = Sentences(folder, wanted)

    translations = Translations(Path(__file__).with_name("example_translations.tsv"), wordnet)
    for row in rows:
        headword, kind = row[0], row[1]
        key = keys[headword]
        word = headword.lower()
        items = slang.get(word, [])[:2]
        own = [item for item in phrases.get(word, []) if item[0] not in {s[0] for s in items}]
        own.sort(key=lambda item: (not item[0].lower().startswith(word), len(item[0])))
        for phrase, short in own[:PHRASES_PER_WORD - len(items)]:
            example = sentences.pick([keys[phrase]], 1) if keys[phrase] and " " in keys[phrase] else []
            english, burmese = example[0] if example else ("", "")
            burmese = burmese or translations.get(phrase, "Expression", short, english)
            items.append((phrase, "Phrase", "", short, english, burmese, ""))
        row.append(pack(items))
        terms = [key] + (other_forms(key) if " " not in key else []) if key else []
        examples = [(english, burmese or translations.get(headword, kind, row[3], english))
                    for english, burmese in sentences.pick(terms, SENTENCES_PER_WORD)]
        row.append(pack(sorted(examples, key=lambda example: not example[1])))
