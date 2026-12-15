package com.mmeng.slangdictionary.ui

/** A notice the app must show for the data it ships, with the work it covers. */
internal class Licence(val work: String, val use: String, val text: String)

/** The licence of the CMU Pronouncing Dictionary, word for word. */
private val CMUDICT_LICENCE = """
    |Copyright (C) 1993-2015 Carnegie Mellon University. All rights reserved.
    |
    |Redistribution and use in source and binary forms, with or without
    |modification, are permitted provided that the following conditions
    |are met:
    |
    |1. Redistributions of source code must retain the above copyright
    |   notice, this list of conditions and the following disclaimer.
    |   The contents of this file are deemed to be source code.
    |
    |2. Redistributions in binary form must reproduce the above copyright
    |   notice, this list of conditions and the following disclaimer in
    |   the documentation and/or other materials provided with the
    |   distribution.
    |
    |This work was supported in part by funding from the Defense Advanced
    |Research Projects Agency, the Office of Naval Research and the National
    |Science Foundation of the United States of America, and by member
    |companies of the Carnegie Mellon Sphinx Speech Consortium. We acknowledge
    |the contributions of many volunteers to the expansion and improvement of
    |this dictionary.
    |
    |THIS SOFTWARE IS PROVIDED BY CARNEGIE MELLON UNIVERSITY ``AS IS'' AND
    |ANY EXPRESSED OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO,
    |THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
    |PURPOSE ARE DISCLAIMED.  IN NO EVENT SHALL CARNEGIE MELLON UNIVERSITY
    |NOR ITS EMPLOYEES BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
    |SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
    |LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
    |DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
    |THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
    |(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
    |OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
""".trimMargin()

private val NLLB_LICENCE = """
    |NLLB-200 (No Language Left Behind) — Meta AI
    |Licensed under Creative Commons Attribution-NonCommercial 4.0 International (CC BY-NC 4.0).
    |https://creativecommons.org/licenses/by-nc/4.0/
    |
    |Used offline during dictionary preparation (nllb-200-1.3B and nllb-200-distilled-600M) to generate
    |and back-translation-check Burmese translations of example sentences.
""".trimMargin()

private val TATOEBA_LICENCE = """
    |Tatoeba Corpus (https://tatoeba.org)
    |Licensed under Creative Commons Attribution 2.0 France (CC BY 2.0 FR).
    |https://creativecommons.org/licenses/by/2.0/fr/
    |
    |Example sentences in the extended dictionary are drawn from the Tatoeba sentence collection.
""".trimMargin()

private val WORDNET_LICENCE = """
    |WordNet 3.1 — Princeton University
    |Copyright (C) 2006–2012 Princeton University. All rights reserved.
    |
    |Used during dictionary preparation to validate word senses and example sentence translations.
    |https://wordnet.princeton.edu/license-and-commercial-use
""".trimMargin()

private val MYANMAR_TOOLS_LICENCE = """
    |Google Myanmar Tools (com.google.myanmartools:myanmar-tools)
    |Copyright (C) 2017 Google LLC.
    |Licensed under the Apache License, Version 2.0.
    |https://www.apache.org/licenses/LICENSE-2.0
    |
    |Used for Zawgyi detection and Zawgyi-to-Unicode conversion in search and dictionary preparation.
""".trimMargin()

// After the texts it lists: top-level values are set in the order they are written.
internal val LICENCES = listOf(
    Licence(
        work = "CMU Pronouncing Dictionary",
        use = "The English IPA pronunciations are derived from it.",
        text = CMUDICT_LICENCE
    ),
    Licence(
        work = "Meta NLLB-200",
        use = "Machine translation model used to translate and verify Burmese example sentences (CC BY-NC 4.0).",
        text = NLLB_LICENCE
    ),
    Licence(
        work = "Tatoeba",
        use = "Source of English and Burmese example sentences (CC BY 2.0 FR).",
        text = TATOEBA_LICENCE
    ),
    Licence(
        work = "Princeton WordNet",
        use = "Used to cross-check word senses during translation verification.",
        text = WORDNET_LICENCE
    ),
    Licence(
        work = "Google Myanmar Tools",
        use = "Zawgyi detection and Zawgyi-to-Unicode conversion (Apache 2.0).",
        text = MYANMAR_TOOLS_LICENCE
    )
)
