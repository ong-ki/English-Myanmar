"""English pronunciations (IPA, American) for the headwords of extended_words.tsv.

They come from the CMU Pronouncing Dictionary (BSD licence, its notice is in the app's settings), the full
one with stress from github.com/cmusphinx/cmudict, at $CMUDICT or ~/.cache/mmeng-mt/cmudict/cmudict.dict. A word it lacks is made from words it has:
a British spelling (colour), a suffix (abbots, abjectly), two words written as one (chatbot), or the
letters of an abbreviation (GCSE). pronunciations.tsv, checked by hand, comes before all of these.
Phrases are pronounced word by word (with weak forms for small function words), while headwords with
ambiguous alternatives, standalone affixes, or obvious source typos get none: the speaker button says
those better than a line of symbols.
"""
import os
import re
from functools import lru_cache
from pathlib import Path

from translation_check import read_lines

TOOLS = Path(__file__).resolve().parent
CMUDICT = Path(os.environ.get("CMUDICT", Path.home() / ".cache/mmeng-mt/cmudict/cmudict.dict"))
OWN = TOOLS / "pronunciations.tsv"
MAX_WORDS = 20

VOWELS = {"AA": "ɑ", "AE": "æ", "AH": "ʌ", "AO": "ɔ", "AW": "aʊ", "AY": "aɪ", "EH": "ɛ", "ER": "ɜr",
          "EY": "eɪ", "IH": "ɪ", "IY": "i", "OW": "oʊ", "OY": "ɔɪ", "UH": "ʊ", "UW": "u"}
UNSTRESSED = {"AH": "ə", "ER": "ər"}
CONSONANTS = {"B": "b", "CH": "tʃ", "D": "d", "DH": "ð", "F": "f", "G": "g", "HH": "h", "JH": "dʒ", "K": "k",
              "L": "l", "M": "m", "N": "n", "NG": "ŋ", "P": "p", "R": "r", "S": "s", "SH": "ʃ", "T": "t",
              "TH": "θ", "V": "v", "W": "w", "Y": "j", "Z": "z", "ZH": "ʒ"}
# Consonant groups that can start an English syllable; the rest are split between two syllables.
ONSETS = {(consonant,) for consonant in CONSONANTS if consonant != "NG"} | {tuple(group.split(",")) for group in (
    "P,L P,R P,Y B,L B,R B,Y T,R T,W T,Y D,R D,W D,Y K,L K,R K,W K,Y G,L G,R G,W G,Y F,L F,R F,Y V,Y "
    "TH,R TH,W SH,R M,Y N,Y HH,Y S,L S,M S,N S,P S,T S,K S,W S,F S,P,L S,P,R S,T,R S,K,R S,K,W S,K,Y S,P,Y"
).split()}
LETTERS = {"A": "EY1", "B": "B IY1", "C": "S IY1", "D": "D IY1", "E": "IY1", "F": "EH1 F", "G": "JH IY1",
           "H": "EY1 CH", "I": "AY1", "J": "JH EY1", "K": "K EY1", "L": "EH1 L", "M": "EH1 M", "N": "EH1 N",
           "O": "OW1", "P": "P IY1", "Q": "K Y UW1", "R": "AA1 R", "S": "EH1 S", "T": "T IY1", "U": "Y UW1",
           "V": "V IY1", "W": "D AH1 B AH0 L Y UW0", "X": "EH1 K S", "Y": "W AY1", "Z": "Z IY1"}
# The usual weak forms of small words inside a phrase: "a piece of cake" is ə, not eɪ.
WEAK = {"a": "AH0", "an": "AH0 N", "the": "DH AH0", "to": "T AH0", "of": "AH0 V", "for": "F ER0",
        "and": "AH0 N D", "at": "AH0 T", "from": "F R AH0 M", "as": "AH0 Z", "your": "Y ER0", "can": "K AH0 N"}
# Words spelled alike and said differently by word type, beyond the noun–verb stress pairs found by rule.
BY_TYPE = {
    ("live", "Verb"): "L IH1 V", ("live", "Adjective"): "L AY1 V", ("lives", "Noun"): "L AY1 V Z",
    ("wind", "Noun"): "W IH1 N D", ("wind", "Verb"): "W AY1 N D", ("wound", "Noun"): "W UW1 N D",
    ("close", "Adjective"): "K L OW1 S", ("close", "Verb"): "K L OW1 Z", ("use", "Noun"): "Y UW1 S",
    ("use", "Verb"): "Y UW1 Z", ("house", "Noun"): "HH AW1 S", ("house", "Verb"): "HH AW1 Z",
    ("abuse", "Noun"): "AH0 B Y UW1 S", ("abuse", "Verb"): "AH0 B Y UW1 Z",
    ("excuse", "Noun"): "IH0 K S K Y UW1 S", ("excuse", "Verb"): "IH0 K S K Y UW1 Z",
    ("lead", "Verb"): "L IY1 D", ("tear", "Verb"): "T EH1 R", ("bow", "Verb"): "B AW1",
    ("does", "Noun"): "D OW1 Z", ("sow", "Verb"): "S OW1", ("sow", "Noun"): "S AW1",
    ("separate", "Verb"): "S EH1 P ER0 EY2 T", ("separate", "Adjective"): "S EH1 P R AH0 T",
    ("estimate", "Verb"): "EH1 S T AH0 M EY2 T", ("estimate", "Noun"): "EH1 S T AH0 M AH0 T",
    ("content", "Adjective"): "K AH0 N T EH1 N T", ("refuse", "Noun"): "R EH1 F Y UW2 S",
}
BRITISH = [("our", "or"), ("isation", "ization"), ("ise", "ize"), ("ising", "izing"), ("ised", "ized"),
           ("yse", "yze"), ("tre", "ter"), ("ogue", "og"), ("lled", "led"), ("lling", "ling"),
           ("ller", "ler"), ("llest", "lest"), ("llist", "list"), ("ence", "ense"), ("ae", "e"),
           ("oe", "e"), ("mme", "m"), ("sulph", "sulf")]
# Productive prefixes whose phonology is predictable when attached to a known/derived stem.
# Each entry is (prefix, arpabet, min_stem_len, first_letter_rule).
PREFIXES = [
    ("counter", "K AW2 N T ER0", 4, ""), ("super", "S UW2 P ER0", 4, ""), ("inter", "IH2 N T ER0", 4, ""),
    ("multi", "M AH2 L T IY0", 4, ""), ("micro", "M AY2 K R OW0", 4, ""), ("macro", "M AE2 K R OW0", 4, ""),
    ("extra", "EH2 K S T R AH0", 4, ""), ("hyper", "HH AY2 P ER0", 4, ""), ("ultra", "AH2 L T R AH0", 4, ""),
    ("under", "AH2 N D ER0", 3, ""), ("over", "OW2 V ER0", 3, ""), ("post", "P OW2 S T", 4, ""),
    ("anti", "AE2 N T IY0", 4, ""), ("semi", "S EH2 M IY0", 4, ""), ("mini", "M IH2 N IY0", 4, ""),
    ("self", "S EH2 L F", 4, ""), ("non", "N AA2 N", 4, ""), ("dis", "D IH0 S", 4, ""),
    ("mis", "M IH0 S", 4, ""), ("pre", "P R IY2", 4, ""), ("out", "AW2 T", 4, ""),
    ("sub", "S AH2 B", 4, ""), ("tri", "T R AY2", 4, ""), ("un", "AH0 N", 4, ""),
    ("re", "R IY2", 6, ""), ("de", "D IY2", 5, ""), ("bi", "B AY2", 4, ""),
    ("im", "IH2 M", 4, "bpm"), ("il", "IH2 L", 4, "l"), ("ir", "IH2 R", 4, "r"),
    ("in", "IH2 N", 5, "^bpmlr"), ("be", "B IH0", 4, ""), ("en", "IH0 N", 4, ""),
]
# Unambiguous glued Ornagai shorthand tokens expanded before phrase lookup.
SHORTHAND = {
    "tdsth": "to do something", "tsth": "to something", "tsb": "to somebody",
    "intsth": "into something", "intsb": "into somebody", "ontsb": "onto somebody",
}
# Said letter by letter even where CMUdict has them as a word ("ai" as in the sloth, "og" as in "og").
SPELLED = {"AI", "UI", "UX", "OG", "OP", "IDE", "IMO", "PR", "DM", "CI", "OK", "CE"}
LAX = {"IH", "EH", "AE", "AH", "UH"}
SIBILANT, VOICELESS = {"S", "Z", "SH", "ZH", "CH", "JH"}, {"P", "T", "K", "F", "TH"}
SKIPPED = re.compile(r"[/;,()…\d]|\b(?:sth|sb|etc)\b|\.\w")


@lru_cache(maxsize=1)
def cmudict() -> dict[str, list[list[str]]]:
    words: dict[str, list[list[str]]] = {}
    with CMUDICT.open(encoding="latin-1") as lines:
        entries = [line.split("#")[0].split() for line in lines if line.split("#")[0].strip()]
    for word, *phones in entries:
        words.setdefault(re.sub(r"\(\d+\)$", "", word).lower(), []).append(phones)
    return words


@lru_cache(maxsize=1)
def own() -> dict[str, str]:
    if not OWN.exists():
        return {}
    return {headword.lower(): ipa for headword, ipa in (line.rstrip("\n").split("\t") for line in read_lines(OWN) if line.strip())}


def is_vowel(phone: str) -> bool:
    return phone[-1].isdigit()


def stress_at(phones: list[str]) -> int:
    """Where the first main stress falls, counted in vowels."""
    vowels = [phone for phone in phones if is_vowel(phone)]
    return next((n for n, phone in enumerate(vowels) if phone.endswith("1")), 0)


def skeleton(phones: list[str]) -> list[str]:
    """The consonants of a pronunciation, counting the r of an r-coloured vowel: R AH0 K AO1 R D and
    R EH1 K ER0 D both give R K R D."""
    return [phone if not is_vowel(phone) else "R" for phone in phones if not is_vowel(phone) or phone.startswith("ER")]


def variant(word: str, kind: str) -> list[str] | None:
    """The CMU pronunciation of [word] for its word type, when it has several."""
    if (word, kind) in BY_TYPE:
        return BY_TYPE[(word, kind)].split()
    variants = cmudict().get(word)
    if not variants:
        return None
    first = variants[0]
    if word.endswith("ate") and kind in ("Noun", "Adjective", "Verb"):
        # GRADuate the verb ends in "ayt", the noun and the adjective in "ut".
        ending = ["EY2", "T"] if kind == "Verb" else ["AH0", "T"]
        same = [v for v in variants if v[-2:] == ending and skeleton(v) == skeleton(first)]
        if same and {v[-2] for v in variants} >= {"EY2", "AH0"}:
            return same[0]
    consonants = skeleton(first)
    pairs = [v for v in variants if skeleton(v) == consonants and stress_at(v) != stress_at(first)]
    if pairs and kind in ("Noun", "Adjective", "Verb"):
        # REcord the noun, reCORD the verb: the same sounds, the stress earlier for a noun or adjective.
        same = [first] + pairs
        return (min if kind != "Verb" else max)(same, key=stress_at)
    return first


def with_suffix(base: list[str], suffix: str) -> list[str]:
    last = base[-1].rstrip("012")
    if suffix in ("s", "es", "'s"):
        return base + (["IH0", "Z"] if last in SIBILANT else ["S"] if last in VOICELESS else ["Z"])
    if suffix in ("ed", "d"):
        return base + (["IH0", "D"] if last in ("T", "D") else ["T"] if last in VOICELESS | {"S", "SH", "CH"} else ["D"])
    return base + {"ing": "IH0 NG", "ly": "L IY0", "ness": "N AH0 S", "ment": "M AH0 N T", "er": "ER0",
                   "ers": "ER0 Z", "est": "AH0 S T", "less": "L AH0 S", "able": "AH0 B AH0 L",
                   "ful": "F AH0 L"}[suffix].split()


def known(word: str, kind: str = "") -> list[str] | None:
    """A word's phones from CMUdict, also under its American spelling."""
    phones = variant(word, kind)
    if phones:
        return phones
    for british, american in BRITISH:
        if british in word:
            phones = variant(word.replace(british, american), kind)
            if phones:
                return phones
    return None


def derived(word: str, kind: str) -> list[str] | None:
    """A word CMUdict lacks, made from one it has and a common suffix."""
    if word.endswith("'s") and len(word) > 3:
        base = known(word[:-2]) or derived(word[:-2], "")
        if base:
            return with_suffix(base, "'s")
    for suffix in ("ies", "ily", "ied", "ier", "iest", "iness", "ably", "ibly", "s", "es", "ed", "d", "ing",
                   "ly", "ness", "ment", "ers", "er", "est", "less", "able", "ful"):
        if not word.endswith(suffix) or len(word) <= len(suffix) + 2:
            continue
        if suffix == "s" and word.endswith("ss"):
            continue
        stem = word[: -len(suffix)]
        if suffix in ("ies", "ily", "ied", "ier", "iest", "iness"):
            base = known(stem + "y")
            if suffix == "ied" and base and base[-1].startswith(("IY", "AY")):
                return base + ["D"]
            if base and base[-1].startswith("IY"):
                if suffix == "ies":
                    return base[:-1] + ["IY0", "Z"]
                if suffix == "ily":
                    return base[:-1] + ["AH0", "L", "IY0"]
                if suffix == "ier":
                    return base + ["ER0"]
                if suffix == "iest":
                    return base + ["AH0", "S", "T"]
                if suffix == "iness":
                    return base + ["N", "AH0", "S"]
            continue
        if suffix in ("ably", "ibly"):
            base = known(stem + suffix[:3] + "e")
            if base and base[-2:] == ["AH0", "L"]:
                return base[:-2] + ["L", "IY0"]
            continue
        doubled = stem[:-1] if len(stem) > 2 and stem[-1] == stem[-2] else None
        for candidate in (stem, stem + "e", doubled):
            base = candidate and known(candidate)
            if base:
                return with_suffix(base, suffix)
    return None


def prefixed(word: str, kind: str) -> list[list[str]] | None:
    """A word CMUdict lacks, made from a productive prefix and a known or derived stem."""
    for prefix, phones, min_len, rule in PREFIXES:
        if not word.startswith(prefix) or len(word) < len(prefix) + min_len:
            continue
        if prefix == "be" and word.startswith("bed"):
            continue
        rest = word[len(prefix):]
        if rule.startswith("^") and rest[0] in rule[1:]:
            continue
        if rule and not rule.startswith("^") and rest[0] not in rule:
            continue
        tail = known(rest, kind) or derived(rest, kind)
        if tail:
            return [phones.split(), tail]
    return None


def parts_of(word: str) -> list[list[str]] | None:
    """Two words written as one, as in chatbot or lockfile: each part at least three letters."""
    best = None
    for cut in range(3, len(word) - 2):
        head, tail = known(word[:cut]), known(word[cut:]) or derived(word[cut:], "")
        if head and tail and (best is None or min(cut, len(word) - cut) > best[0]):
            best = (min(cut, len(word) - cut), [head, tail])
    return best[1] if best else None


def syllables(phones: list[str]) -> list[tuple[int, list[str]]]:
    """(stress, phones) of each syllable, the consonants between vowels split by the longest onset."""
    vowels = [n for n, phone in enumerate(phones) if is_vowel(phone)]
    if not vowels:
        return [(0, phones)]
    starts = [0]
    for before, after in zip(vowels, vowels[1:]):
        cluster = phones[before + 1:after]
        split = next((n for n in range(len(cluster) + 1) if tuple(cluster[n:]) in ONSETS or n == len(cluster)), len(cluster))
        # A stressed short vowel keeps a consonant after it: NET-work, not ne-TWORK.
        if split == 0 and cluster and phones[before][:-1] in LAX and phones[before][-1] != "0" and phones[after][-1] != "0":
            split = 1
        starts.append(before + 1 + split)
    ends = starts[1:] + [len(phones)]
    return [(int(phones[v][-1]), phones[s:e]) for s, e, v in zip(starts, ends, vowels)]


def ipa_of(phones: list[str]) -> str:
    out = []
    for number, phone in enumerate(phones):
        if is_vowel(phone):
            name, stress = phone[:-1], phone[-1]
            if name == "IY" and phones[number + 1:number + 2] == ["R"]:
                out.append("ɪ")  # ear, here: ɪr in American dictionaries
                continue
            out.append(UNSTRESSED[name] if stress == "0" and name in UNSTRESSED else VOWELS[name])
        else:
            out.append(CONSONANTS[phone])
    return "".join(out)


def render(parts: list[list[str]]) -> str:
    """One written word: its parts' syllables, with one main stress, the first that comes. Later parts'
    main stresses become secondary: CHATbot, FINE-tune. The letters of an abbreviation come with their
    main stress on the last one already: G-C-S-E."""
    marked, main = [], False
    for phones in parts:
        for stress, sounds in syllables(phones):
            if stress == 1 and main:
                stress = 2
            main |= stress == 1
            marked.append((stress, ipa_of(sounds)))
    if len(marked) == 1:
        return marked[0][1]
    return "".join({1: "ˈ", 2: "ˌ"}.get(stress, "") + text for stress, text in marked)


def letters(token: str) -> list[list[str]]:
    names = [LETTERS[letter].split() for letter in token]
    return [[p.replace("1", "2") for p in name] for name in names[:-1]] + [names[-1]]


def word_parts(token: str, kind: str, in_phrase: bool) -> list[list[str]] | None:
    """The phones of one written word, in one part or several."""
    lower = token.lower().replace("’", "'").replace("´", "'")
    if in_phrase and lower in WEAK:
        return [WEAK[lower].split()]
    pieces = [piece for piece in token.split("-") if piece]
    if len(pieces) > 1:
        found = [word_parts(piece, kind, False) for piece in pieces]
        return None if None in found else [part for parts in found for part in parts]
    if token.rstrip("s") in SPELLED:
        return letters(token.rstrip("s")) + ([["Z"]] if token.endswith("s") else [])
    phones = known(lower, kind)
    if phones:
        return [phones]
    if re.fullmatch(r"[A-Z]{2,5}s?", token):
        return letters(token.rstrip("s")) + ([["Z"]] if token.endswith("s") else [])
    phones = derived(lower, kind)
    if phones:
        return [phones]
    parts = prefixed(lower, kind)
    if parts:
        return parts
    return parts_of(lower) if len(lower) >= 6 else None


def _pronounce_plain(text: str, kind: str) -> str:
    if text.lower() in own():
        return own()[text.lower()]
    if SKIPPED.search(text) or text.startswith("-") or text.endswith("-"):
        return ""
    tokens = text.strip(" .!?").split()
    if not tokens or len(tokens) > MAX_WORDS:
        return ""
    words = []
    for token in tokens:
        if token.lower() in SHORTHAND:
            for sub in SHORTHAND[token.lower()].split():
                parts = word_parts(sub, kind, True)
                if not parts:
                    return ""
                words.append(render(parts))
            continue
        cleaned = token.strip("!?.'\"")
        if not cleaned or (len(tokens) > 1 and len(cleaned) == 1 and cleaned.islower() and cleaned not in ("a", "i")):
            return ""
        parts = word_parts(cleaned, kind, len(tokens) > 1)
        if not parts:
            return ""
        words.append(render(parts))
    return " ".join(words)


def pronounce(headword: str, kind: str) -> str:
    """The IPA of a headword, without slashes, or "" when there is none to give."""
    if headword.lower() in own():
        return own()[headword.lower()]
    if headword.startswith("-") or headword.endswith("-"):
        return ""
    text = headword.replace("’", "'").replace("´", "'")
    # Unambiguous British -ise/-isation/-ised suffix notes ("capitalize -ise", "militarization, -isation").
    text = re.sub(r",?\s+-is(?:e|ed|ing|ation)$", "", text)
    # Unambiguous trailing POS tag left in a few Ornagai headwords ("country-wide adj", "CE abbr").
    text = re.sub(r"\s+(?:adj|abbr)$", "", text)
    # Unambiguous "(als...)" / "(esp Brit)" editorial notes in Ornagai headwords.
    text = re.sub(r"\s*\((?:als[^()]*|esp\s+Brit)\)$", "", text)
    # Normalize spaced internal hyphens ("half -sister", "long- lasting", "machine - made").
    text = re.sub(r"(?<=\S)\s*-\s*(?=\S)", "-", text)
    # Unambiguous spelling variants with identical pronunciation: "ax,axe", "canceled/cancelled",
    # "initialed(initialled)", "judg(e)ment".
    if not re.search(r"[;…\d]", text):
        m = re.fullmatch(r"([A-Za-z-]+)\(([A-Za-z-]+)\)", text)
        if m:
            a, b = _pronounce_plain(m.group(1), kind), _pronounce_plain(m.group(2), kind)
            return a if a and a == b else ""
        m = re.fullmatch(r"([A-Za-z]+)\(([A-Za-z]+)\)([A-Za-z]+)", text)
        if m:
            a = _pronounce_plain(m.group(1) + m.group(3), kind)
            b = _pronounce_plain(m.group(1) + m.group(2) + m.group(3), kind)
            return a if a and (a == b or not b) else ""
        for sep in ("/", ","):
            if text.count(sep) == 1 and not re.search(r"[()]", text):
                left, right = (part.strip() for part in text.split(sep))
                if left and right and len(left.split()) <= 2 and len(right.split()) <= 2:
                    a, b = _pronounce_plain(left, kind), _pronounce_plain(right, kind)
                    if a and a == b:
                        return a
    return _pronounce_plain(text, kind)
