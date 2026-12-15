"""Writes translate_examples.ipynb, which translates the example sentences on a free Google Colab GPU.

    python3 make_translation_notebook.py <eng_sentences.tsv>

The sentences are packed inside the notebook, so it is the only file to upload. It gives back
example_translations.json, which import_translations.py adds to example_translations.tsv.
"""

import base64
import json
import sys
import zlib
from pathlib import Path

from translate_examples import pending

OUTPUT = Path(__file__).with_name("translate_examples.ipynb")

INTRO = """# Translate the dictionary's example sentences into Burmese

1. Menu **Runtime → Change runtime type → T4 GPU → Save**
2. Menu **Runtime → Run all**
3. Keep this tab open. `example_translations.json` downloads by itself at the end.

The most common words come first. To finish early, press ■ on the last cell, change `STOP_HERE` to
`True` in it and run it again: that downloads what is done so far. If your browser blocks the
download, use the folder icon on the left."""

SETUP = """# 1. Install the translator and fetch the models
!pip install -q ctranslate2 sentencepiece huggingface_hub nvidia-cublas-cu12
import ctypes, glob, site
for folder in site.getsitepackages():
    for library in sorted(glob.glob(folder + "/nvidia/cublas/lib/libcublas*.so.12"), reverse=True):
        ctypes.CDLL(library, mode=ctypes.RTLD_GLOBAL)
import ctranslate2
assert ctranslate2.get_cuda_device_count(), "No GPU: choose Runtime > Change runtime type > T4 GPU, then Run all again"
from huggingface_hub import snapshot_download
TO_BURMESE = snapshot_download("OpenNMT/nllb-200-3.3B-ct2-int8")
TO_ENGLISH = snapshot_download("JustFrederik/nllb-200-distilled-1.3B-ct2-int8")
DEVICE, COMPUTE = "cuda", "int8_float16"
"""

DATA = """# 2. The sentences
import base64, json, zlib
RESULT = "%s"
SENTENCES = json.loads(zlib.decompress(base64.b64decode("%s")))
print(len(SENTENCES), "sentences")
"""

RUN = """# 3. Translate, and translate back so that mistakes can be found
STOP_HERE = False
import os, time
import sentencepiece
CHUNK = 1000
done = json.load(open(RESULT, encoding="utf-8")) if os.path.exists(RESULT) else []

if not STOP_HERE:
    pieces = sentencepiece.SentencePieceProcessor(model_file=TO_ENGLISH + "/sentencepiece.bpe.model")
    forward = ctranslate2.Translator(TO_BURMESE, device=DEVICE, compute_type=COMPUTE)
    backward = ctranslate2.Translator(TO_ENGLISH, device=DEVICE, compute_type=COMPUTE)

    def translate(model, texts, source, target):
        results = model.translate_batch(
            [[source, *pieces.encode(text, out_type=str), "</s>"] for text in texts],
            target_prefix=[[target]] * len(texts), beam_size=4, max_batch_size=64, max_decoding_length=100,
            repetition_penalty=1.1)
        return [" ".join(pieces.decode(result.hypotheses[0][1:]).split()) for result in results]

    finished = {row[0] for row in done}
    todo = [text for text in SENTENCES if text not in finished]
    began = time.time()
    for start in range(0, len(todo), CHUNK):
        english = todo[start:start + CHUNK]
        burmese = translate(forward, english, "eng_Latn", "mya_Mymr")
        back = translate(backward, burmese, "mya_Mymr", "eng_Latn")
        done += [list(row) for row in zip(english, burmese, back)]
        with open(RESULT + ".part", "w", encoding="utf-8") as file:
            json.dump(done, file, ensure_ascii=False)
        os.replace(RESULT + ".part", RESULT)
        count = start + len(english)
        print(f"{count}/{len(todo)} done, about {(time.time() - began) / count * (len(todo) - count) / 60:.0f} min left", flush=True)

print(len(done), "translations saved")
from google.colab import files
files.download(RESULT)
"""


def lines(text: str) -> list[str]:
    return text.strip().splitlines(keepends=True)


def code(text: str) -> dict:
    return {"cell_type": "code", "metadata": {}, "execution_count": None, "outputs": [], "source": lines(text)}


def build(sentences: list[str], output: Path, result: str, intro: str = INTRO) -> None:
    """Writes a notebook that translates the sentences and downloads them as the result file."""
    packed = base64.b64encode(zlib.compress(json.dumps(sentences).encode(), 9)).decode()
    notebook = {
        "nbformat": 4, "nbformat_minor": 0,
        "metadata": {"accelerator": "GPU", "colab": {"gpuType": "T4", "provenance": []},
                     "kernelspec": {"name": "python3", "display_name": "Python 3"}},
        "cells": [{"cell_type": "markdown", "metadata": {}, "source": lines(intro)},
                  code(SETUP), code(DATA % (result, packed)), code(RUN)],
    }
    output.write_text(json.dumps(notebook), encoding="utf-8")
    print(f"{len(sentences)} sentences, {output.stat().st_size // 1024} KB: {output}")


def main() -> None:
    build(pending(Path(sys.argv[1]), skip_done=False), OUTPUT, "example_translations.json")


if __name__ == "__main__":
    main()
