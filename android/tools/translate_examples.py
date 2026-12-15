"""Translates the English-only example sentences of extended_words.tsv into Burmese, on this computer.

    python3 -I translate_examples.py <packages> <models> <eng_sentences.tsv> [limit]

<packages> holds ctranslate2 and sentencepiece, <models> holds nllb1300 (to Burmese) and nllb600 (back).
Every line added to example_translations.tsv is: English, Burmese, that Burmese translated back to English.
The way back shows which translations lost the meaning; see trusted() in ornagai_extras.py. The most common
words go first, and a stopped run continues where it left off. All sentences take over a day this way;
make_translation_notebook.py does the same on a Google Colab GPU.
"""

import gc
import re
import sys
import time
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORDS = HERE.parent / "app/src/main/assets/extended_words.tsv"
OUTPUT = HERE / "example_translations.tsv"
CHUNK = 400


def pending(corpus: Path, skip_done: bool = True) -> list[str]:
    common = Counter()
    for line in corpus.open(encoding="utf-8"):
        common.update(set(re.findall(r"[a-z']+", line.split("\t")[6].lower())))
    ranked: dict[str, tuple] = {}
    for line in WORDS.open(encoding="utf-8"):
        fields = line.rstrip("\n").split("\t")
        headword, slang, sentences = fields[0], fields[5], fields[6]
        found = [(i, *item.split("~")) for i, item in enumerate(sentences.split("|")) if item]
        found += [(2, *item.split("~")[4:6]) for item in slang.split("|") if item]
        words = headword.lower().split()
        uses = min((common[word] for word in words), default=0)
        for order, english, burmese in found:
            if english and not burmese:
                rank = (order, -uses, english)
                ranked[english] = min(rank, ranked.get(english, rank))
    done = {line.split("\t")[0] for line in OUTPUT.open(encoding="utf-8")} if skip_done and OUTPUT.exists() else set()
    return sorted((text for text in ranked if text not in done), key=ranked.get)


def translate(model: Path, texts: list[str], source: str, target: str) -> list[str]:
    import ctranslate2
    import sentencepiece

    pieces = sentencepiece.SentencePieceProcessor(model_file=str(model / "sentencepiece.bpe.model"))
    translator = ctranslate2.Translator(str(model), device="cpu", compute_type="int8", intra_threads=4)
    results = translator.translate_batch(
        [[source, *pieces.encode(text, out_type=str), "</s>"] for text in texts],
        target_prefix=[[target]] * len(texts), beam_size=2, max_batch_size=16, max_decoding_length=100,
        repetition_penalty=1.1)
    translated = [" ".join(pieces.decode(result.hypotheses[0][1:]).split()) for result in results]
    del translator
    gc.collect()
    return translated


def main() -> None:
    sys.path.insert(0, sys.argv[1])
    models = Path(sys.argv[2])
    todo = pending(Path(sys.argv[3]))
    if len(sys.argv) > 4:
        todo = todo[:int(sys.argv[4])]
    print(len(todo), "sentences to translate", flush=True)
    for start in range(0, len(todo), CHUNK):
        began = time.time()
        english = todo[start:start + CHUNK]
        burmese = translate(models / "nllb1300", english, "eng_Latn", "mya_Mymr")
        back = translate(models / "nllb600", burmese, "mya_Mymr", "eng_Latn")
        with OUTPUT.open("a", encoding="utf-8") as output:
            output.writelines("\t".join(row) + "\n" for row in zip(english, burmese, back))
        print(start + len(english), f"{(time.time() - began) / len(english):.2f} s per sentence", flush=True)


if __name__ == "__main__":
    main()
