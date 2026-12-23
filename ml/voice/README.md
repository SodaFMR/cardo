# cardo-voice: voice bench and models

Host-side Python tools, not shipped. They compare the candidates for Cardo's wake phrase, speech recognition, speech synthesis and
the user's voice, train the wake phrase models and make the small model files that `:voice` has in its assets. CPU only.
Results: `docs/benchmarks/voice-bakeoff.md`. Licences of what ships: `models/LICENSES.md`.

```
uv sync                                   # Python 3.12, sherpa-onnx==2.0.4
uv run pytest                             # no network needed
uv run python -m cardo_voice.models --list
uv run python -m cardo_voice.models       # fetch every candidate (3.4 GB download, ~4.9 GB extracted)
uv run python -m cardo_voice.models vits-piper-es_ES-davefx-medium   # or just one
```

`models.fetch(name) -> Path` downloads into `out/downloads/`, checks the archive's sha256, extracts to
`out/models/<name>/` (a lone top-level directory is stripped) and writes a `.sha256` marker, so repeated calls
do nothing. `out/` is git-ignored. Sherpa assets come from the `k2-fsa/sherpa-onnx` release tags `kws-models`,
`asr-models` and `tts-models` (names checked 2026-11-02, latest code release then v2.0.1). The sha256 values were
computed from our own downloads; the three KWS ones also match the release's `checksum.txt`.

## Layout

- `cardo_voice/candidates.json`: every candidate `{name, kind, url, sha256, license, langs, size_bytes, note}`.
- `data/commands/{en,es}.txt`: natural assistant commands, one per line, no wake word (the fixtures prepend
  "Cardo,", "Hey Cardo,", "Oye Cardo,"). They cover every domain of the assistant (calls, messages,
  clock, reminders, notes, calendar, apps, device, settings panels, media, local answers, hand-offs,
  conversation). Spanish uses correct accents and the opening ¿ and ¡.
- `data/hard_negatives.txt`: about 125 phrases (EN and ES) that sound like
  "Cardo" without being the wake word.
- `tests/`: pytest, offline.

## Candidates

| name | kind | langs | size | licence | note |
|---|---|---|---|---|---|
| `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` | kws | en | 18 MB | Apache-2.0 | English open-vocabulary zipformer KWS, fp32 |
| `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01-mobile` | kws | en | 16 MB | Apache-2.0 | English KWS, mobile (int8 encoder) build |
| `sherpa-onnx-kws-zipformer-zh-en-3M-2025-12-20` | kws | en,zh | 33 MB | Apache-2.0 | Chinese+English KWS, newest release |
| `silero_vad` | vad | en,es | 1 MB | MIT | Silero VAD as packaged by sherpa-onnx |
| `sherpa-onnx-whisper-tiny` | asr | en,es | 116 MB | MIT | Whisper tiny multilingual (fp32+int8 inside) |
| `sherpa-onnx-whisper-base` | asr | en,es | 208 MB | MIT | Whisper base multilingual (fp32+int8 inside) |
| `sherpa-onnx-whisper-small` | asr | en,es | 639 MB | MIT | Whisper small multilingual (fp32+int8 inside) |
| `sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8` | asr | en,es | 154 MB | CC-BY-4.0 | NeMo Canary 180M Flash, int8 |
| `sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8` | asr | en,es | 487 MB | CC-BY-4.0 | Parakeet-TDT 0.6B v3, 25 European languages, int8 |
| `sherpa-onnx-nemo-fast-conformer-ctc-en-de-es-fr-14288-int8` | asr | en,es | 103 MB | CC-BY-4.0 | NeMo FastConformer CTC en/de/es/fr, int8 |
| `sherpa-onnx-nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8` | asr | en,es | 102 MB | CC-BY-4.0 | NeMo FastConformer CTC 11 languages, int8 |
| `sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8` | asr | en | 104 MB | CC-BY-4.0 | English-only specialist, int8 (pair with an ES specialist) |
| `sherpa-onnx-nemo-fast-conformer-ctc-es-1424-int8` | asr | es | 103 MB | CC-BY-4.0 | Spanish-only specialist, int8 (pair with an EN specialist) |
| `vosk-model-small-en-us-0.15` | asr | en | 41 MB | Apache-2.0 | Vosk small EN baseline (not sherpa-onnx) |
| `vosk-model-small-es-0.42` | asr | es | 40 MB | Apache-2.0 | Vosk small ES baseline (not sherpa-onnx) |
| `kokoro-multi-lang-v1_0` | tts | en,es | 350 MB | Apache-2.0 | Kokoro v1.0 multi-lang (EN + ES voices among others) |
| `vits-piper-en_US-libritts_r-medium` | tts | en | 82 MB | CC-BY-4.0 | Piper en_US, 904 speakers |
| `vits-piper-en_US-libritts-high` | tts | en | 131 MB | CC-BY-4.0 | Piper en_US, 904 speakers |
| `vits-piper-en_GB-aru-medium` | tts | en | 80 MB | CC-BY-4.0 | Piper en_GB, 12 speakers |
| `vits-piper-en_GB-alba-medium` | tts | en | 67 MB | CC-BY-4.0 | Piper en_GB |
| `vits-piper-en_GB-vctk-medium` | tts | en | 80 MB | CC-BY-4.0 | Piper en_GB, 109 speakers |
| `vits-piper-en_US-reza_ibrahim-medium` | tts | en | 67 MB | CC0-1.0 | Piper en_US |
| `vits-piper-en_US-kathleen-low` | tts | en | 67 MB | CC0-1.0 | Piper en_US |
| `vits-piper-en_US-joe-medium` | tts | en | 67 MB | CC0-1.0 | Piper en_US |
| `vits-piper-en_US-sam-medium` | tts | en | 67 MB | Apache-2.0 | Piper en_US |
| `vits-piper-es_ES-davefx-medium` | tts | es | 67 MB | CC0-1.0 | Piper es_ES |
| `vits-piper-es_ES-sharvard-medium` | tts | es | 80 MB | CC-BY-3.0 | Piper es_ES, 2 speakers |

Total download: 3.44 GB (28 candidates)

Whisper archives contain both fp32 and int8 files; the bench uses the int8 ones. Sizes are archive sizes.
Licence strings are the model/voice licence, not the engine's. For KWS the code and releases are Apache-2.0
(icefall/sherpa-onnx), but the sherpa pages do not state a licence for the weights and the training corpora
(GigaSpeech, WenetSpeech, ...) carry their own terms: verify before shipping a KWS model.

## What was left out, and why

TTS licences must be CC0, CC-BY, MIT or Apache-2.0. Piper voice licences come from each voice's `MODEL_CARD`
in `rhasspy/piper-voices`.

| excluded | reason |
|---|---|
| `en_US-ryan-*`, `en_US-hfc_male/female-*`, `en_GB-semaine-*`, `en_US-l2arctic-*` | CC BY-NC(-SA): non-commercial |
| `en_GB-northern_english_male-*`, `en_GB-southern_english_female-low`, `es_AR-daniela-high` | CC BY-SA 4.0: share-alike, not in the allowed list |
| `en_US-lessac-*` | Blizzard 2013 licence (custom, restrictive) |
| `en_US-amy-*`, `en_US-danny-*`, `en_US-kusal-*`, `en_US-arctic-*`, `en_GB-alan-*`, `en_GB-jenny_dioco-*` | card says "See URL"/"See LICENSE file"; no clear grant in the allowed list |
| `en_US-glados*`, `es_ES-glados-medium`, `es-glados-medium` | voice of a Valve character, proprietary |
| `en_GB-sweetbbak-amy`, `en_GB-southern_english_male/female_medium`, `en_GB-dii-high`, `en_US-miro-high`, `en_GB-miro-high`, `es_ES-miro-high` | not in `rhasspy/piper-voices`, no verifiable card |
| `es_MX-ald-medium` | Unlicense. A public-domain dedication, functionally CC0 but not literally on the list |
| `es_ES-carlfm-x_low` | "Public domain", same situation; also x_low quality |
| `en_US-kristin/norman/john/bryce-*`, `en_US-ljspeech-*`, `en_GB-cori-*` | "public domain", same situation |
| `vits-mms-spa` | MMS is CC BY-NC 4.0 |
| `vits-mimic3-es_ES-m-ailabs_low` | M-AILABS licence is not on the list; also a different, older stack |

The public-domain ones (`es_MX-ald-medium`, `es_ES-carlfm-x_low`, the English public-domain voices) are the first
to add back if a public-domain dedication counts as eligible: it only needs a
`candidates.json` entry. Eligible Spanish Piper voices in the sherpa release are therefore just
`es_ES-davefx` and `es_ES-sharvard` (2 speakers); that is only 3 distinct Spanish speakers.
`rhasspy/piper-voices` also has `es_ES-mls_9972-low` and `es_ES-mls_10246-low` (CC BY 4.0, from MLS) which sherpa
does not package; adding them needs a manual tokens.txt/metadata conversion (not done).

Also not included:

- Piper voices were fine-tuned from the Blizzard-licensed `lessac` checkpoint (davefx, sharvard and libritts_r
  say so on their cards). The cards license the dataset, not the base checkpoint; flag this for the final TTS pick.
- `kokoro-multi-lang-v1_1` is zh+en only; `kokoro-en-v0_19`, `kitten-*` are EN only.
- sherpa KWS `wenetspeech-3.3M` (Chinese only).
- `sherpa-onnx-whisper-*.en`, distil, turbo, medium, large: English-only or too big for a phone.
- Dolphin (Eastern languages), SenseVoice (zh/en/ja/ko/yue), Moonshine (EN only), `streaming-zipformer-es-kroko` (ES only).
- A third-party Spanish KWS exists on Hugging Face (`jguerrisi/sherpa-onnx-kws-zipformer-es-3M-2026-08-08`,
  Apache-2.0, trained for distress phrases). It is a loose set of files, not an archive, and not part of the
  official release, so it is not a candidate; revisit if the English/zh-en KWS models do badly on Spanish "Oye Cardo".

## Findings

1. **sherpa-onnx 2.0.x removed espeak-ng and piper-phonemize** (PR 4055, in v2.0.0). All Piper voices and Kokoro's
   Spanish voice (`em_santa`, speaker 53) need phonemes computed outside sherpa-onnx and passed in through
   `GenerationConfig.phoneme_codepoints`. With 2.0.1 and plain text, Piper returns no audio (`no lexicon, and no
   frontend available`) and Kokoro Spanish produces 0.4 s of junk. Kokoro English (lexicon) and Whisper work.
   The external phonemizer options are GPL (`espeak-ng`); `piper-phonemize` has no cp312 Linux wheel, while
   `espeakng-loader` + `phonemizer-fork` resolve for Python 3.12. This decides whether Piper/Kokoro Spanish can ship in an app.
2. Kokoro v1.0 in the sherpa packaging has only one Spanish voice.
3. Whisper, Canary, Parakeet, FastConformer and KWS models load with 2.0.1 and 2.0.4; Whisper tiny int8 transcribed its sample wav.

## Test fixtures

Everything lands in `out/fixtures/` (git-ignored; ~4.4 GB, plus ~0.13 GB noise in `out/noise/`). Fixed seeds, resumable.

```
uv run python -m cardo_voice.corpora            # LibriSpeech dev/test-clean, MLS Spanish dev+test subset, DEMAND noise
uv run python -m cardo_voice.synth prepare      # fixture-only voices (+ Kokoro, Whisper small)
uv run python -m cardo_voice.synth sanity       # render every voice, transcribe with Whisper small, write voice_sanity.json
uv run python -m cardo_voice.synth noise        # babble + TV-like tracks
uv run python -m cardo_voice.synth clips        # positives, hard negatives, commands (+ noisy copies); ~30 min on 6 cores
uv run python -m cardo_voice.synth manifest     # positives.jsonl, negatives.jsonl, stats.json
```

Manifests (`out/fixtures/{positives,negatives}.jsonl`, one JSON object per line, `path` relative to `out/fixtures/`):
`path, text, lang, speaker, snr, wake_end_s` plus `kind` (`positive`/`hard_negative`/`command`/`corpus`), `id`, `base_id`
(the clean clip a noisy copy was made from), `voice`, `noise`/`noise_type`, `pause_ms`, `wake_text`, `wake_start_s`,
`command_start_s`, `speed`, `pitch_st`, `duration_s`. `snr` is null for clean clips, `wake_end_s` null for negatives.
Audio is 16 kHz mono PCM16 wav. `stats.json` has the counts (per lang / kind / SNR), hours, speakers and licences.

- **Positives**: 1,600 clean clips per language, plus a copy at 20, 10 and 5 dB each (12,800 files). `lead-in (0.5-1.5 s of
  -80..-65 dBFS room tone) + wake + pause + command + tail`; the wake phrase and the command are rendered separately, so
  `wake_end_s` is the exact sample boundary (checked by transcribing the two halves with Whisper small). Pause is 0 ms for
  25% of clips (run-together "Cardoponuntemporizador"), else 50-400 ms in 50 ms steps. EN: "Cardo"/"Hey Cardo"; ES:
  "Cardo" 55% / "Oye Cardo" 35% / "Hey Cardo" 10%. Commands come from `data/commands/*.txt`.
- **Negatives**: LibriSpeech dev-clean + test-clean (10.79 h, CC BY 4.0, 80 speakers) and a seeded 10.00 h subset of MLS
  Spanish dev+test (CC BY 4.0, 40 speakers), 23.3 h in all with synthesized ones; every hard-negative line x 20 speakers
  (a bare word such as "Ricardo" is rendered in both languages), every command without the wake word. Each synthesized
  negative also has one noisy copy (SNR cycling 20/10/5). The read-speech corpora are clean only.
- **Noise** (`mix.mix(clean, noise, snr_db)`): SNR = active-speech power of the clean clip (25 ms frames within 35 dB of the
  loudest) over the full power of the noise segment; noise is looped/cropped; if the sum would clip, speech and noise are
  scaled together (SNR preserved). Sources: generated pink and brown noise; DEMAND cafe (PCAFETER), street traffic
  (STRAFFIC), car (TCAR), living room (DLIVING), town square (SPSQUARE), 16 kHz, channels 1 and 9, licence CC BY 4.0
  per Zenodo record 1227121 (the original DEMAND release was CC BY-SA 3.0; attribution to Thiemann, Ito and Vincent);
  `babble` (4-5 overlapped synthetic talkers, 40 s) and `tv` (two synthetic talkers in turn, band-limited 250-5500 Hz,
  soft-clipped, over a synthetic chord bed, 60 s), 8 + 4 tracks per language. A babble/TV track is only chosen if it does
  not contain the clip's own voice. Each noisy copy's noise type rotates over the nine types, so every SNR sees all of them.

### Speakers, and how many are real

A *pair* is (voice, speaker id); a *speaker* in the manifest is a pair plus a fixed (pitch shift, base speed) variant,
`<voice>[:<sid>]@p<pitch>s<speed>` (pitch within +-2 semitones, speed 0.85-1.2, +-3% jitter per clip). Variants are
used only where a language lacks 60 pairs.

| | EN | ES |
|---|---|---|
| true (voice, sid) pairs | 122 | **16** |
| distinct TTS voices/models (Kokoro voices counted singly) | 34 | **6** |
| speaker-variants used (target >= 60) | 122 (1 per pair) | 80 (5 per pair) |

EN pairs: Kokoro 27 voices, Piper libritts_r 40 of 904 speakers, vctk 30 of 109, aru 12, three single-speaker Piper voices,
Supertonic 10. ES pairs: Supertonic 10 styles (one model), Piper sharvard 2, carlfm, daniela, Kokoro em_alex, em_santa.
So the Spanish fixtures hold **16 real voices from 6 models, and 10 of the 16 are one TTS model**; the other 64 ES speaker-variants are
pitch/speed shifts of those. The Spanish wake-word recall numbers therefore under-represent speaker diversity.
Hard negatives use 20 consecutive speaker-variants (variant-major order), 16 distinct pairs in Spanish.

Fixture-only voices (never in `candidates.json`; `cardo_voice/fixture_voices.json`):

| voice | licence |
|---|---|
| Piper es_ES-carlfm-x_low | Public domain |
| Piper es_AR-daniela-high | CC BY-SA 4.0 (fine-tuned from the Blizzard-licensed lessac checkpoint) |
| Supertonic 3 (sherpa int8 build), EN+ES | OpenRAIL-M weights, MIT code |
| Piper es_MX-ald-medium (Unlicense) | fetched but **excluded**: Whisper-small mean WER 0.69 on four sentences (> 0.6 gate) |
| rhasspy es_ES-mls_9972-low / mls_10246-low (CC BY 4.0) | tried and dropped: converted by hand for sherpa, mean WER about 1.9, unintelligible |

Everything else used is a listed candidate (Kokoro Apache-2.0, Piper libritts_r / vctk / aru CC BY 4.0, kathleen / reza_ibrahim
CC0, sam Apache-2.0, sharvard CC BY 3.0). libritts-high is skipped (same speakers as libritts_r).

**Held-back ship pool** (`synth.HELD_BACK`; fixtures and noise never use these): EN `kokoro/af_heart`,
`piper/en_GB-alba-medium`, `piper/en_US-joe-medium`; ES `kokoro/ef_dora`, `piper/es_ES-davefx-medium`.
Chosen from the model cards and community listening notes, not measured. If the shipped voice is
outside this list, drop its clips with `voice_of(row["speaker"]) == <voice id>` (equivalently, the `speaker` string starts
with the voice id: `kokoro/af_bella`, `piper/en_US-libritts_r-medium:`, ...).

### Phonemes

sherpa-onnx 2.x has no espeak-ng, so `synth.py` phonemizes with espeak-ng 1.52 (`phonemizer-fork` + `espeakng-loader`) and
passes `GenerationConfig.phoneme_codepoints`. Piper: the voice's own espeak voice from its `.onnx.json`, NFD-normalised,
characters not in `tokens.txt` dropped (only the Spanish `¿`). Kokoro ES: espeak `es` as is; Kokoro EN: espeak `en-us`/`en-gb`
mapped to Kokoro's set (`eɪ`->`A`, `aɪ`->`I`, `oʊ`->`O`, `aʊ`->`W`, `ɔɪ`->`Y`, `tʃ`->`ʧ`, `ɚ`->`əɹ`, no length marks), because the
lexicon route silently skips unknown words. Supertonic takes plain text plus `extra={"lang": ...}`. `synth sanity` checks all of it:
every EN voice scores mean WER <= 0.13 with Whisper small, ES voices 0.06-0.46.
Whisper often hears a lone "Cardo" as "Carlos"/"Carto"; the wake phrase is a short, hard word for small TTS voices.

## Wake-word bench

Results and operating points: `docs/benchmarks/voice-bakeoff.md` (Wake section). Raw hits, transcripts and tables stay in
`out/wake/` (git-ignored).

```
uv run python -m cardo_voice.bench_wake keywords                  # keyword files via sherpa-onnx text2token -> out/wake/kw/
uv run python -m cardo_voice.bench_wake sweep --set posq --models giga-int8 es-int8 --kwsets K2 --boosts 1 \
    --thresholds 0.05 0.15 0.3                                     # first stage; one cached hits file per config
uv run python -m cardo_voice.bench_wake stage2 --asr whisper-small --set posq \
    --configs 'giga-int8__K2__b1__t0.05+es-int8__K2__b1__t0.05'     # second stage (resumable transcript cache per ASR)
uv run python -m cardo_voice.bench_wake report --pos-set posq --asr whisper-small --families 'giga-int8__K2__b1'
uv run python -m cardo_voice.bench_wake analyze --pos-set posq --asr whisper-small --config <id>   # pre-roll, misspellings
uv run python -m cardo_voice.bench_wake rtf --config <id>         # 1-thread RTF of KWS + silero VAD
```

- Config id `model__kwset__bBOOST__tTHRESHOLD`; `a+b` is two spotters side by side (union of hits). Keyword sets: `K1`
  (`CARDO`), `K2` (+ `HEY CARDO`, `OYE CARDO`), `K3` (K2 + phonetic spellings), `S:<name>` (one spelling).
- Sets: `pos` (positives minus degenerate wake renders < 0.25 s), `posq` / `pos16` (every 4th / 16th clip with all its SNR
  copies), `corpus` (LibriSpeech + MLS), `synth` (hard negatives + wake-free commands).
- `cardo_voice/normalize.py` and `wakecheck.py` mirror the Kotlin `TextNormalizer` and `WakeWord`; `tests/data/normalize.tsv`
  is a verbatim copy of the `:brain` golden file. Add an ASR to `bench_wake.ASR_MODELS` and rerun `stage2` + `report`.
- `es-int8` is the third-party Spanish KWS `jguerrisi/sherpa-onnx-kws-zipformer-es-3M-2026-08-08` (Hugging Face, Apache-2.0
  on its card, trained on MLS Spanish train + Piper-synthesized keywords). It is loose files, so it is fetched by hand into
  `out/models/sherpa-onnx-kws-zipformer-es-3M-2026-08-08/` (`curl -L .../resolve/main/<file>`) and checked against the sha256
  values in `bench_wake.ESKWS_FILES`; it is not in `candidates.json`.
- The separate `-mobile` gigaspeech archive does not run in sherpa-onnx 2.0.1 (static-shape Reshape error in
  `/downsample`), so `giga-int8` (the int8 encoder + joiner shipped in the main archive) stands in for it.

## Wake phrase models

The open-vocabulary spotters above miss too many wake phrases, so Cardo has its own small network for each language. It runs on
Google's `speech_embedding` (Apache-2.0), which stays as published.

```
uv run python -m cardo_voice.wake_data [--lang es] [--engines latin accent kokoro pocket names]   # synthetic speech
uv run python -m cardo_voice.wake_audit --lang es                # which clips the recogniser understands, --table to see them
uv run python -m cardo_voice.wake_embed --caches                 # one file of noise and one of rooms
uv run python -m cardo_voice.wake_embed --what voices speech noise [--part 0/4]
uv run python -m cardo_voice.wake_train extra                    # extra test audio
uv run python -m cardo_voice.wake_train testset [--part 0/6]
uv run python -m cardo_voice.wake_train train --lang es
uv run python -m cardo_voice.wake_train eval --lang es           # the network alone
uv run python -m cardo_voice.wake_confirm read --lang es         # what the recogniser writes after each hit
uv run python -m cardo_voice.wake_confirm clean --lang es        # which test phrases it understands without noise
uv run python -m cardo_voice.wake_confirm table --lang es        # network and recogniser together, as in the app
uv run python -m cardo_voice.wake_people es                      # "Oye Carlos" and other sentences said to somebody else
uv run python -m cardo_voice.wake_export en es                   # out/wake/export/, copied to the assets of :voice
```

`data/wake/near_*.txt` has sentences that share sounds with the phrase and `data/wake/names_*.txt` the names closest to it, such as
"Ricardo, dime" for "Oye Cardo". None of them is in the test list `data/hard_negatives.txt`.

Training and test never share a speaker or a noise recording. Every step skips what is already done. `wake_embed` leaves out the
clips that the recogniser did not understand, because some voices say the phrase wrong: English voices given Spanish phonemes said
something else in all 90 clips that were checked. `wake_text.py` compares a transcript with the phrase by sound. `WakeText.kt` is the same code, and
both read the cases of `voice/src/test/resources/wake_text.tsv`.

## Speech recognition, speaker verification and speech synthesis

```
uv run python -m cardo_voice.asr_sets                            # commands, noisy, car, names, phone and read
uv run python -m cardo_voice.bench_asr run --model fastconformer-es --lang es
uv run python -m cardo_voice.bench_speaker clips --lang es
uv run python -m cardo_voice.bench_speaker run --lang es --model campplus-en
uv run python -m cardo_voice.bench_tts render --lang es --system piper2-carlfm
uv run python -m cardo_voice.bench_questions                         # does the voice raise its tone in a question?
uv run python -m cardo_voice.piper out/models/hf-piper-es_ES-carlfm-medium   # time to the first audio, and the seams
uv run python -m cardo_voice.spanish_phonemes                        # our pronunciation rules against espeak-ng
uv run python -m cardo_voice.pocket_voice en <voice> woman.bin       # a voice file like the ones that ship
```

`bench_asr`, `bench_speaker` and `bench_tts` have a `table` command. Pocket TTS is not an archive, so it is not in
`candidates.json`: `artifacts.lock.json` has the address of each file, plus `mimi_encoder.onnx` and `bos_before_voice.npy` from the same
folder, which are only needed to make a voice. They go in `out/models/pocket-spanish/` and `out/models/pocket-english_2026-10/`.

The Piper voices of 2026 were the Spanish voice of the first versions. The `.onnx` and `.onnx.json` files of each one go in
`out/models/hf-piper-<voice>/`. They start from bases with CC0 or CC BY data; the older copies in the sherpa-onnx archives start from a voice with a
research licence. `piper.py` cuts the model before its decoder, so that the audio comes in pieces, and `spanish_phonemes.py` writes the
pronunciation without espeak-ng, which is GPL. The app no longer has them, and `bench_accent` still uses the pronunciation rules.

## Training the voices

The Spanish voices of the app come from here. A model makes voices from a description, a bigger one reads sentences with them, with emotion, a recogniser
throws away the clips with mistakes or without the accent of Spain, and the small model of the phone learns from the rest. It needs a card with 6 GB and
about four hours. `W` is a work folder and everything else has these versions:

- [Qwen3-TTS](https://github.com/QwenLM/Qwen3-TTS) 1.7B VoiceDesign and Base, in an environment with `qwen-tts`.
- [Chatterbox Multilingual](https://github.com/resemble-ai/chatterbox) V3 with [its weights for Spain](https://huggingface.co/ResembleAI/Chatterbox-Multilingual-es-es)
  as `t3_mtl23ls_v3.safetensors`, in an environment of its own.
- [pocket-tts](https://github.com/kyutai-labs/pocket-tts) at `796abfa`, with the packages of its `training/README.md`. With 6 GB,
  `MimiModel.encode_to_latent` has to work on four clips at a time.
- `mimi_encoder.onnx` of [this English conversion](https://huggingface.co/rxdtech/pocket-tts-onnx), and the fp32 graphs and the bundle of
  [this Spanish one](https://huggingface.co/CaiThuocLa25/pocket-tts-onnx-web).

```
python training/voices.py <VoiceDesign> W/takes                      # choose by ear, then W/voices/woman.wav, woman.txt, man.wav, man.txt
python training/texts_es.py spa.tsv W/texts.txt                      # everyday sentences; spa.tsv is the export of Tatoeba
python training/texts_lively.py >> W/texts.txt                       # what Cardo says, with exclamations, jokes and doubts
python training/speak.py <Base> W Spanish 5                          # a clip of the man with a clear "z" is W/way.wav, the way of speaking; then empty W/speech/
python training/lively.py <Chatterbox> W 20                          # again until there is enough; 800 sentences are 2 hours of each voice
uv run --with transformers python training/check.py es W/speech/woman W/texts.txt 0/1 <phoneme recogniser>   # and man
python training/weights.py spanish <revision> mimi_encoder.onnx W/start.safetensors
cp pocket_tts/config/spanish.yaml W/model.yaml                       # with weights_path: W/start.safetensors
python training/manifest.py W W/model.yaml
python -m training.scripts.align_data W/train_raw.jsonl W/train.jsonl --model jonatasgrosman/wav2vec2-large-xlsr-53-spanish   # and valid
sed 's#WORK#W#; s#STEPS#900#; s#EVERY#300#' training/finetune.yaml > W/finetune.yaml
python training/train.py W/finetune.yaml                             # in the folder of pocket-tts, like align_data
python training/export.py W/run/model.safetensors <fp32> <bundle> mimi_encoder.onnx W/phone
```

The bundle goes to `voice/src/main/assets/voice/es/speech/` and to `out/models/pocket-spanish/`, where `pocket_voice` finds it to make `woman.bin` and
`man.bin` with `--seconds 10`, each from a lively clip of its voice that passed the check. The model of the app learned from 5.8 hours of four voices, the two that
ship and two more women, chosen by ear between the ones the first script makes. The error on the validation clips stays the same from step 300 to 900. In longer
trainings with less speech the model starts to copy the clips by heart, and `training/step.py` takes the weights of an earlier step.