"""Decides which machine translations of example_translations.tsv are good enough to show.

The model often gets exactly the word being explained wrong ("millet" became "onion"), so a translation
is used for a word only if that word's own meaning can be found in it. Used by ornagai_extras.py.
"""

import re
from collections import Counter, defaultdict
from pathlib import Path

SMALL = set("a an the i im i'm you he she it we they me my him his her us our them their your its is am are was were be "
            "been being do does did to of in on at for with and or so that this these those as by from up out off over "
            "down into have has had will would can could shall should may might must there here what who how when where "
            "why which if than then just very too also some any all about not no never".split())
NEGATIVE = re.compile(r"\b(?:not|no|never|none|nobody|nothing|nowhere|neither|nor|without|cannot)\b|n't\b")
FEMALE = re.compile(r"\b(?:pregnan\w*|husband|boyfriend|bra|dress|skirt|makeup|lipstick|girl|woman|daughter|wife|mother|mom)\b", re.I)
IRREGULAR = {form: base for base, forms in {
    "go": "went gone", "take": "took taken", "come": "came", "get": "got gotten", "make": "made", "give": "gave given",
    "buy": "bought", "bring": "brought", "think": "thought", "catch": "caught", "teach": "taught", "see": "saw seen",
    "know": "knew known", "say": "said", "tell": "told", "sell": "sold", "find": "found", "leave": "left",
    "feel": "felt", "keep": "kept", "sleep": "slept", "eat": "ate eaten", "drink": "drank drunk", "run": "ran",
    "write": "wrote written", "speak": "spoke spoken", "break": "broke broken", "drive": "drove driven",
    "fly": "flew flown", "grow": "grew grown", "throw": "threw thrown", "fall": "fell fallen", "lose": "lost",
    "win": "won", "pay": "paid", "send": "sent", "spend": "spent", "build": "built", "hold": "held", "stand": "stood",
    "sit": "sat", "begin": "began begun", "sing": "sang sung", "swim": "swam swum", "forget": "forgot forgotten",
    "wear": "wore worn", "steal": "stole stolen", "choose": "chose chosen", "hide": "hid hidden", "fight": "fought",
    "man": "men", "woman": "women", "child": "children", "foot": "feet", "tooth": "teeth", "mouse": "mice",
}.items() for form in forms.split()}
def read_lines(path: Path):
    """The lines of a text file, read one at a time; the file is closed at the end."""
    with path.open(encoding="utf-8") as file:
        yield from file


SYLLABLE = re.compile(r"[က-အဣ-ဧဩဪဿ၎](?:(?![က-အဣ-ဧဩဪဿ၎၊။\s]).|[က-အ](?=[့်]*်))*")


def stem(word: str) -> str:
    word = IRREGULAR.get(word, word)
    if len(word) > 3:
        word = re.sub(r"(?:ies|ied)$", "y", word)
        word = re.sub(r"(?:ing|ed|es|s|er|ly)$", "", word) if len(word) > 4 else re.sub(r"s$", "", word)
        word = re.sub(r"(?:([bdfglmnprt])\1|e)$", lambda match: match.group(1) or "", word)
    return word


def words(text: str) -> list[str]:
    return re.findall(r"[a-z]+(?:'[a-z]+)?", text.lower().replace("’", "'"))


def pairs(text: str) -> set[str]:
    """Every two neighbouring syllables."""
    found = set()
    for run in re.split(r"[^က-၏]+|[၊။]", text):
        syllables = SYLLABLE.findall(run)
        found |= {first + second for first, second in zip(syllables, syllables[1:])}
    return found


class Synonyms:
    """Which English words mean nearly the same, from the data files of WordNet (wordnet.princeton.edu)."""

    def __init__(self, folder: Path):
        self._senses = defaultdict(set)
        self._near = defaultdict(set)
        for name in ("noun", "verb", "adj", "adv"):
            for line in read_lines(folder / f"data.{name}"):
                if line.startswith("  "):
                    continue
                part = line.split("|")[0].split()
                sense = (name, part[0])
                count = int(part[3], 16)
                for lemma in part[4:4 + 2 * count:2]:
                    lemma = re.sub(r"\(.*\)", "", lemma.lower())
                    self._senses[" ".join(map(stem, words(lemma.replace("_", " "))))].add(sense)
                pointers = part[5 + 2 * count:]
                for kind, offset, pos in zip(pointers[::4], pointers[1::4], pointers[2::4]):
                    if kind in ("@", "~", "&", "+", "\\", "^"):
                        self._near[sense].add(({"n": "noun", "v": "verb", "r": "adv"}.get(pos, "adj"), offset))

    def alike(self, first: str, second: str) -> bool:
        if first == second:
            return True
        senses, others = self._senses.get(first, set()), self._senses.get(second, set())
        # Words such as "get" or "make" have a sense close to almost anything.
        if len(others) > 25:
            return False
        return bool(senses & others) or any(self._near[sense] & others for sense in senses)


class Translations:
    def __init__(self, path: Path, wordnet: Path):
        self._synonyms = Synonyms(wordnet)
        self._checked: dict[str, bool] = {}
        self._rows = {}
        if path.exists():
            for line in read_lines(path):
                english, burmese, back = line.rstrip("\n").split("\t")
                self._rows[english] = (burmese, back)
        # Translated by Claude, or checked by hand, which wins; used even where the checks below would refuse them.
        self._manual = {}
        for name in ("claude_translations.tsv", "manual_translations.tsv"):
            if path.with_name(name).exists():
                self._manual |= dict(line.rstrip("\n").split("\t") for line in read_lines(path.with_name(name)))
        used = Counter(pair for burmese, _ in self._rows.values() for pair in pairs(burmese))
        # Endings and other everyday pairs prove nothing about a word.
        limit = max(4, len(self._rows) // 150)
        self._everyday = {pair for pair, count in used.items() if count > limit}

    def get(self, headword: str, kind: str, meanings: str, english: str) -> str:
        """The Burmese for a sentence that explains the headword, or "" if it cannot be trusted."""
        if english in self._manual:
            return self._manual[english]
        burmese, back = self._rows.get(english, ("", ""))
        if not burmese or not self._sound_once(english, burmese, back):
            return ""
        meaning = pairs(re.sub(r"\(.*?\)", " ", meanings)) - self._everyday
        if not meaning & pairs(burmese):
            key = [stem(word) for word in words(re.sub(r"\(.*?\)", "", headword))]
            returned = [stem(word) for word in words(back)]
            # An idiom put into Burmese word for word comes back unchanged, so only its meaning counts.
            if not key or len(key) > 1 and kind == "Expression":
                return ""
            if not all(any(self._synonyms.alike(word, other) for other in returned) for word in key):
                return ""
        return tidy(english, burmese)

    def _sound_once(self, english: str, burmese: str, back: str) -> bool:
        if english not in self._checked:
            self._checked[english] = self._sound(english, burmese, back)
        return self._checked[english]

    def _sound(self, english: str, burmese: str, back: str) -> bool:
        if any(word not in english for word in re.findall(r"[A-Za-z]+", burmese)):
            return False
        if any(word.islower() for word in re.findall(r"[A-Za-z]+", burmese)):
            return False
        # Footnote marks and scripture come from the model's training texts, not from the sentence.
        if re.match(r"\s*[\[(]", burmese) or "Jehovah" in back and "Jehovah" not in english:
            return False
        if not re.search("[က-အ]", burmese) or re.search(r"[|~\t]", burmese) or re.search(r"(.{4,}?)\1\1", burmese):
            return False
        if bool(NEGATIVE.search(english.lower().replace("’", "'"))) != bool(NEGATIVE.search(back.lower().replace("’", "'"))):
            return False
        content = {stem(word) for word in words(english) if word not in SMALL}
        returned = {stem(word) for word in words(back)}
        kept = sum(any(self._synonyms.alike(word, other) for other in returned) for word in content)
        return not content or kept / len(content) >= 0.5


def tidy(english: str, burmese: str) -> str:
    """One sentence end, and "I" as a man says it: the model picks either, the recorded voice is male."""
    burmese = re.sub(r"\s*[.?။၊,]+$", "", burmese) + ("" if burmese.endswith("!") else "။")
    if not FEMALE.search(english):
        burmese = re.sub(r"ကျွန်မ(?![ါ-ှ])", "ကျွန်တော်", burmese)
        burmese = re.sub(r"ကျွန်(?:တော့်|တော့|တော်)(?=ကို|မှာ|ဆီ|ထက်|ရဲ့|အတွက်|အဖေ|အမေ|အိမ်|သူငယ်ချင်း)", "ကျွန်တော့်", burmese)
        burmese = re.sub(r"(?<=[ားပါ])ရှင်(?=။)", "ခင်ဗျာ", burmese).replace("ရှင်တို့", "ခင်ဗျားတို့")
    return burmese
