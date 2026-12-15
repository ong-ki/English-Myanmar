"""Slang, phrases and example sentences for the words of extended_words.tsv. Used by import_ornagai.py.

Sentences come from Tatoeba (https://tatoeba.org, CC BY 2.0 FR). Only a few hundred of them have a
Burmese translation there; the others get one from example_translations.tsv if it passes translation_check.
"""

import json
import re
from collections import Counter, defaultdict
from pathlib import Path

from translation_check import Translations, read_lines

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
# After one of these, "pitch for" or "carry on" is a noun with a word after it, not the phrasal verb.
DETERMINERS = set("a an the this that these those my your his her its our their".split())
PARTICLES = set("in on off up down out for over away back through with about into around along after".split())
CONTRACTIONS = {"s": "is", "re": "are", "m": "am", "ll": "will", "ve": "have", "d": "would"}
PLACEHOLDER = r"(?:someone|something|one's|one|etc)"


def tokens(text: str, hyphens: bool = False) -> list[str]:
    """The words of a text. With hyphens, "carry-on" stays one word, so it is not the phrase "carry on"."""
    joined = r"(?:-[a-z0-9]+)*" if hyphens else ""
    return re.findall(rf"[a-z0-9]+{joined}(?:'[a-z]+)?", text.lower().replace("’", "'"))


def alike(first: str, second: str) -> bool:
    """Whether two sentences are nearly the same, also when one says "isn't" and the other "is not"."""
    def plain(text: str) -> set[str]:
        text = re.sub(r"\bwon't\b", "will not", re.sub(r"\bcan't\b", "can not", text.lower().replace("’", "'")))
        text = re.sub(r"'(s|re|m|ll|ve|d)\b", lambda match: " " + CONTRACTIONS[match.group(1)], text.replace("n't", " not"))
        return set(re.findall(r"[a-z0-9]+", text))
    a, b = plain(first), plain(second)
    return len(a & b) / len(a | b) > 0.5


def phrase_key(headword: str) -> str | None:
    """The part of an idiom that a sentence would contain word for word."""
    text = re.sub(r"\(.*?\)", " ", headword.lower())
    text = re.sub(rf"^\s*(?:{PLACEHOLDER}\s+)+|(?:\s+{PLACEHOLDER})+\s*$", "", text.strip())
    if "/" in text or "," in text or "…" in text or re.search(rf"\b{PLACEHOLDER}\b", text):
        return None
    return " ".join(tokens(text, hyphens=True)) or None


def other_forms(word: str) -> list[str]:
    stem = word[:-1] if word.endswith("e") else word
    plural = word[:-1] + "ies" if re.search("[^aeiou]y$", word) else word + "s"
    return [plural, word + "es", stem + "ed", stem + "ing", word[:-1] + "ied"]


class Sentences:
    """Finds the clearest sentences for each wanted word or phrase."""

    def __init__(self, folder: Path, wanted: set[str]):
        translations = self._translations(folder)
        rows = []
        for line in read_lines(folder / "eng_sentences.tsv"):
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
            joined = tokens(text, hyphens=True)
            standalone = set(joined)
            found = {" ".join(words[i:i + n]) for n in range(1, LONGEST_PHRASE + 1) for i in range(len(words) - n + 1)
                     # A part of "carry-on" is not the word "carry", and "the pitch for" is not "pitch for".
                     if (n > 1 or words[i] in standalone)
                     and not (n > 1 and i > 0 and words[i - 1] in DETERMINERS and words[i + 1] in PARTICLES)}
            for word in joined:
                if "-" in word:
                    found.add(word)
                    # "double-dutch" is the phrase "double Dutch", but "carry-on" is a word of its own.
                    if word in wanted:
                        found.discard(word.replace("-", " "))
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
        for line in read_lines(folder / "mya_sentences.tsv"):
            number, _, text = line.rstrip("\n").split("\t")
            burmese[number] = text
        result = {}
        for line in read_lines(folder / "mya-eng_links.tsv"):
            mine, english = line.split()
            if mine in burmese:
                result.setdefault(english, burmese[mine])
        return result

    def pick(self, terms: list[str], count: int, translate=None) -> list[tuple[str, str]]:
        """The clearest sentences for the terms, the first term first. With translate, which gives the trusted
        Burmese of a sentence or "", sentences that have one come before those that have none."""
        candidates = [(text, burmese) for term in terms for _, text, burmese in self._best.get(term, [])]
        if translate:
            candidates = [(text, burmese or translate(text)) for text, burmese in candidates]
            candidates = [item for item in candidates if item[1]] + [item for item in candidates if not item[1]]
        chosen: list[tuple[str, str]] = []
        for text, burmese in candidates:
            if len(chosen) == count:
                break
            if self._uses[text] < USES_PER_SENTENCE and not any(alike(text, other) for other, _ in chosen):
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
            keys[headword] = " ".join(tokens(re.sub(r"\(.*?\)", "", headword), hyphens=True))

    slang = defaultdict(list)
    for entry in json.loads(seed.read_text(encoding="utf-8")):
        for item in entry["localSlang"]:
            for word in {word for word in tokens(item["term"]) if word not in FILLER}:
                slang[word].append((item["term"], item["register"], item["context"], item["burmeseNote"],
                                    item["exampleEnglish"], item["exampleBurmese"], item["audioAsset"]))

    # Words with example sentences of their own (headword, English): these are shown instead of Tatoeba's,
    # whose sentences use "lit" or "ship" in another sense. The Burmese is in claude_translations.tsv.
    own_examples = defaultdict(list)
    path = Path(__file__).with_name("extra_examples.tsv")
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            headword, english = line.split("\t")
            own_examples[headword].append(english)
    unknown = set(own_examples) - set(keys)
    assert not unknown, f"extra_examples.tsv has words that are not in the list: {sorted(unknown)}"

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
            translate = lambda english, phrase=phrase, short=short: translations.get(phrase, "Expression", short, english)
            if phrase in own_examples:
                example = [(own_examples[phrase][0], translate(own_examples[phrase][0]))]
            else:
                example = sentences.pick([keys[phrase]], 1, translate) if keys[phrase] and " " in keys[phrase] else []
            english, burmese = example[0] if example else ("", "")
            items.append((phrase, "Phrase", "", short, english, burmese, ""))
        row.append(pack(items))
        terms = [key] + (other_forms(key) if " " not in key else []) if key else []
        translate = lambda english: translations.get(headword, kind, row[3], english)
        if headword in own_examples:
            examples = [(english, translate(english)) for english in own_examples[headword]]
        else:
            examples = sentences.pick(terms, SENTENCES_PER_WORD, translate)
        row.append(pack(sorted(examples, key=lambda example: not example[1])))
