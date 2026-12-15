<p align="center">
  <img src="docs/icon.svg" alt="MyanLex icon" width="96" height="96" />
</p>

<h1 align="center">MyanLex — Offline English–Myanmar Dictionary</h1>

<p align="center">
  Fast, offline-first Android dictionary for English, Burmese (Unicode &amp; Zawgyi), IPA pronunciations, everyday slang, and natural-voice audio.
</p>

<p align="center">
  <img src="docs/screenshots/home.png" alt="MyanLex Home" width="240" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/search.png" alt="MyanLex Search" width="240" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/detail.png" alt="MyanLex Word Detail" width="240" />
</p>

## Highlights

- **Bilingual Offline Dictionary:** 1,273 curated core entries (with local slang, idioms, formal/casual pairs, and practical sentences) plus an optional 27,183-word extended English–Burmese lexicon (`extended_words.tsv`).
- **97.44% English IPA Coverage:** 26,486 of 27,183 extended headwords carry American English IPA pronunciations generated from CMUdict, morphological prefix/suffix/phrase rules (`android/tools/pronunciation.py`), and 1,072 curated overrides (`android/tools/pronunciations.tsv`).
- **Offline Audio + Automatic `TextToSpeech` Fallback:**
  1. Bundled natural-voice MP3s (`assets/audio/`) and the optional 63,048-entry `assets/audio_pack/` play instantaneously via Media3 ExoPlayer.
  2. When a clip is not present in `audio_pack` (including fresh GitHub clones without `audio_pack`), MyanLex automatically falls back to Android's offline English (`Locale.US`) `TextToSpeech` engine with normal (`1.0x`) and slow (`0.75x`) playback rates and proper lifecycle cleanup.
- **Unicode & Zawgyi Search:** Automatically detects and converts Zawgyi queries via Google Myanmar Tools, with instant suggestions, related words, bookmarks, search history, and missing-word tracking.

## Getting Started (Android)

### Prerequisites
- Android Studio / Android SDK (compileSdk 35, minSdk 24)
- JDK 17

### Build & Test (GitHub Clone)
Large generated assets (`android/app/src/main/assets/audio_pack/` and `android/app/src/main/assets/extended_words.tsv`) are excluded from git. A fresh clone builds and runs out of the box using the bundled seed dictionary (`dictionary_seed.json` + `assets/audio/`) and falls back to offline Android `TextToSpeech` for any unbundled clips.

```bash
cd android
./gradlew testDebugUnitTest
./gradlew installDebug
```

### Release Signing (External / USB Keystore)
Release keystores and passwords are **never committed** (`*.jks`, `*.keystore`, `*.p12`, `keystore.properties`, and `signing.properties` are gitignored).

To build a signed release APK (`./gradlew assembleRelease`), provide signing credentials using either:

1. **Local gitignored properties file** (`android/keystore.properties`), or a custom path via `MYANLEX_SIGNING_PROPS`:
   ```properties
   storeFile=/path/to/myanlex-release.jks
   storePassword=...
   keyAlias=myanlex
   keyPassword=...
   ```
2. **Environment variables:**
   ```bash
   export MYANLEX_STORE_FILE=/path/to/myanlex-release.jks
   export MYANLEX_STORE_PASSWORD=...
   export MYANLEX_KEY_ALIAS=myanlex
   export MYANLEX_KEY_PASSWORD=...
   cd android && ./gradlew assembleRelease
   ```

When no signing config is present, Gradle still syncs and builds cleanly (unsigned release).

## Data, Models & Licences

Third-party notices are also displayed in-app under **Settings → Licences** (`android/app/src/main/java/com/mmeng/slangdictionary/ui/Licences.kt`):

- **CMU Pronouncing Dictionary** — 2-Clause BSD Licence (source of English IPA pronunciations).
- **Meta NLLB-200** (`nllb-200-1.3B` / `nllb-200-distilled-600M`) — [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/) (used offline in `android/tools/translate_examples.py` to generate and back-translate Burmese example sentences).
- **Tatoeba** — [CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/) (English and Burmese example sentences).
- **Princeton WordNet 3.1** — WordNet Licence (used for sense & translation verification).
- **Google Myanmar Tools** — Apache License 2.0 (Zawgyi detection and Unicode conversion).
- **Ornagai-V2 (`entab.tsv`)** — Used only for generating the local personal-use `extended_words.tsv` (excluded from git; verify dictionary rights before public redistribution).
