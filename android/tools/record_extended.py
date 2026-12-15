#!/usr/bin/env python3
"""Records the words, phrases and sentences of extended_words.tsv in the app's natural voice.

    pip install edge-tts
    python3 record_extended.py record <clips folder>   # needs internet; continues where it stopped
    python3 record_extended.py pack <clips folder>     # joins the clips into assets/audio_pack

An APK holds at most 65,535 files, so the clips cannot ship one by one. They are joined into 16 packs.
index.bin has one 16-byte big-endian row per text, sorted: the first 8 bytes of SHA-1(text), then the
clip's offset and length. The first hex digit of the hash names the pack. Read by ClipPack.kt.
"""

import asyncio
import hashlib
import json
import re
import struct
import sys
import time
from pathlib import Path

from generate_audio import ASSETS, SEED, VOICE, synthesize

WORDS = ASSETS / "extended_words.tsv"
PACKS = ASSETS / "audio_pack"
PARALLEL = 20
ATTEMPTS = 6


def key(text: str) -> str:
    return hashlib.sha1(text.encode()).hexdigest()[:16]


def texts() -> list[str]:
    """Everything a speaker button of an extended word can say: words, then sentences, then phrases."""
    heads, sentences, phrases = {}, {}, {}
    for line in WORDS.open(encoding="utf-8"):
        fields = line.rstrip("\n").split("\t")
        headword, slang, examples = fields[0], fields[5], fields[6]
        heads[headword] = None
        for item in filter(None, examples.split("|")):
            sentences[item.split("~")[0]] = None
        for item in filter(None, slang.split("|")):
            term, _, _, _, english, _, asset = item.split("~")
            if not asset:
                phrases[english or term] = None
    return list(heads | sentences | phrases)


def existing() -> dict[str, Path]:
    """Texts the main dictionary already has a clip of."""
    found = {}
    for entry in json.loads(SEED.read_text(encoding="utf-8")):
        found.setdefault(entry["englishWord"].lower(), entry["audioAsset"])
        for item in entry["exampleSentences"]:
            found.setdefault(item["english"], item["audioAsset"])
        for item in entry["localSlang"]:
            found.setdefault(item["exampleEnglish"], item["audioAsset"])
    return {text: ASSETS / asset for text, asset in found.items() if asset}


def say(text: str) -> str:
    """Words such as "lend (someone) a hand; help" read aloud: no brackets, and "or" for a slash."""
    plain = re.sub(r"\btdsth\b", "to do something", text)
    plain = re.sub(r"\btsth\b", "to something", plain)
    plain = re.sub(r"\bslong\b", "so long", re.sub(r"\bsth\b", "something", plain))
    plain = re.sub(r"\s*[;:]\s*", ", ", re.sub(r"(?<=[^\W\d])\s*/\s*(?=[^\W\d])", " or ", plain))
    plain = " ".join(re.sub(r"[^\w\s'’.,!?&%$/-]|_", " ", plain).split()).strip(" -,")
    return plain if re.search(r"\w", plain) else text


def clip(folder: Path, text: str) -> Path:
    name = key(text)
    return folder / name[:2] / f"{name}.mp3"


async def record(folder: Path) -> None:
    ready = existing()
    todo = [text for text in texts() if text not in ready and not clip(folder, text).exists()]
    print(len(todo), "clips to record", flush=True)
    queue = iter(todo)
    failed, done, began = [], 0, time.time()

    async def worker() -> None:
        nonlocal done
        for text in queue:
            path = clip(folder, text)
            path.parent.mkdir(parents=True, exist_ok=True)
            for attempt in range(1, ATTEMPTS + 1):
                try:
                    audio = await asyncio.wait_for(synthesize(say(text), VOICE), 60)
                    partial = path.with_suffix(".part")
                    partial.write_bytes(audio)
                    partial.replace(path)
                    break
                except Exception as error:
                    if attempt == ATTEMPTS:
                        failed.append(text)
                        print(f"FAILED {text!r}: {type(error).__name__} {str(error)[:100]}", flush=True)
                    else:
                        await asyncio.sleep(2 ** attempt)
            done += 1
            if done % 1000 == 0:
                print(f"{done}/{len(todo)} {done / (time.time() - began):.1f}/s, {len(failed)} failed", flush=True)

    await asyncio.gather(*(worker() for _ in range(PARALLEL)))
    print(f"Finished: {done - len(failed)} recorded, {len(failed)} failed", flush=True)


def pack(folder: Path) -> None:
    ready = existing()
    PACKS.mkdir(exist_ok=True)
    rows, missing, reused = [], [], 0
    for text in texts():
        path = ready.get(text, clip(folder, text))
        reused += text in ready
        if path.exists():
            rows.append((key(text), path))
        else:
            missing.append(text)
    rows.sort()
    assert len({name for name, _ in rows}) == len(rows), "two texts share a hash"
    index = bytearray()
    for digit in "0123456789abcdef":
        offset = 0
        # The .mp3 name keeps Android from compressing the pack, so clips can be read from the middle.
        with (PACKS / f"pack_{digit}.mp3").open("wb") as output:
            for name, path in rows:
                if name[0] == digit:
                    audio = path.read_bytes()
                    output.write(audio)
                    index += struct.pack(">8sII", bytes.fromhex(name), offset, len(audio))
                    offset += len(audio)
    (PACKS / "index.bin").write_bytes(index)
    size = sum(path.stat().st_size for path in PACKS.iterdir())
    print(f"{len(rows)} clips ({reused} from the main dictionary), {size / 1e6:.0f} MB, {len(missing)} missing {missing[:20]}")


if __name__ == "__main__":
    command, clips = sys.argv[1], Path(sys.argv[2])
    if command == "record":
        asyncio.run(record(clips))
    else:
        pack(clips)
