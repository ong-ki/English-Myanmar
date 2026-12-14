#!/usr/bin/env python3
"""Pre-generate the natural-voice MP3s that ship inside the Android app.

Reads dictionary_seed.json, records every headword, slang example and example sentence
with edge-tts (free, no API key), and writes each clip's path back as `audioAsset`.

    pip install edge-tts
    python3 android/tools/generate_audio.py

Safe to re-run: only new or changed text is recorded, and clips no longer used are deleted.
Needs internet access; the app itself does not.
"""

import asyncio
import hashlib
import json
import math
import re
from pathlib import Path

import edge_tts

ASSETS = Path(__file__).resolve().parent.parent / "app/src/main/assets"
SEED = ASSETS / "dictionary_seed.json"
AUDIO_DIR = ASSETS / "audio"

# One male voice for everything. UK alternative: "en-GB-RyanNeural"
VOICE = "en-US-AndrewNeural"

PARALLEL = 6
ATTEMPTS = 5


def spoken(text: str) -> str:
    """'Bored / Lazy' is two alternatives, so read it with a pause; '(polite)' is only a note."""
    return ". ".join(part.strip() for part in re.sub(r"\(.*?\)", "", text).split(" / "))


def plan_clip(item: dict, kind: str, entry_id: int, text: str, voice: str) -> tuple[Path, str, str]:
    """Point `item` at its clip. The hash gives changed text or a changed voice a new file."""
    say = spoken(text)
    slug = re.sub(r"[^a-z0-9]+", "_", text.lower().replace("'", "")).strip("_")[:32].strip("_")
    digest = hashlib.sha1(f"{voice}|{say}".encode()).hexdigest()[:8]
    path = AUDIO_DIR / f"{kind}_{entry_id}_{slug}_{digest}.mp3"
    item["audioAsset"] = path.relative_to(ASSETS).as_posix()
    return path, say, voice


# edge-tts always returns 48 kbit/s, 24 kHz MP3: 144-byte frames lasting 24 ms each.
FRAME_BYTES = 144
FRAME_TICKS = 240_000  # 24 ms in the 100 ns units used by edge-tts
TAIL_FRAMES = 12


async def synthesize(text: str, voice: str) -> bytes:
    """Record `text`, dropping most of the second of silence edge-tts adds to every clip."""
    audio = bytearray()
    speech_end = 0
    async for chunk in edge_tts.Communicate(text, voice, boundary="WordBoundary").stream():
        if chunk["type"] == "audio":
            audio += chunk["data"]
        else:
            speech_end = max(speech_end, chunk["offset"] + chunk["duration"])
    if not audio or not speech_end:
        raise RuntimeError("no audio received")
    frames = math.ceil(speech_end / FRAME_TICKS) + TAIL_FRAMES
    return bytes(audio[: frames * FRAME_BYTES])


async def record(path: Path, text: str, voice: str, slots: asyncio.Semaphore) -> None:
    partial = path.with_suffix(".part")
    async with slots:
        for attempt in range(1, ATTEMPTS + 1):
            try:
                partial.write_bytes(await synthesize(text, voice))
                partial.replace(path)
                return
            except Exception as error:
                partial.unlink(missing_ok=True)
                if attempt == ATTEMPTS:
                    raise RuntimeError(f"Could not record {text!r}") from error
                await asyncio.sleep(2**attempt)


async def main() -> None:
    entries = json.loads(SEED.read_text(encoding="utf-8"))
    AUDIO_DIR.mkdir(exist_ok=True)

    clips = []
    for entry in entries:
        clips.append(plan_clip(entry, "word", entry["id"], entry["englishWord"], VOICE))
        for slang in entry["localSlang"]:
            clips.append(plan_clip(slang, "slang", entry["id"], slang["exampleEnglish"], VOICE))
        for sentence in entry["exampleSentences"]:
            clips.append(plan_clip(sentence, "sentence", entry["id"], sentence["english"], VOICE))

    wanted = {path: (text, voice) for path, text, voice in clips}
    missing = {path: clip for path, clip in wanted.items() if not path.exists()}
    print(f"{len(wanted)} clips, {len(missing)} to record")
    slots = asyncio.Semaphore(PARALLEL)
    await asyncio.gather(*(record(path, *clip, slots) for path, clip in missing.items()))

    # Only once every clip exists: update the dictionary, then drop unused recordings.
    SEED.write_text(json.dumps(entries, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for path in AUDIO_DIR.glob("*.mp3"):
        if path not in wanted:
            path.unlink()
            print(f"  removed {path.name}")

    size = sum(path.stat().st_size for path in wanted)
    print(f"Done: {len(wanted)} clips, {size / 1_000_000:.1f} MB")


if __name__ == "__main__":
    asyncio.run(main())
