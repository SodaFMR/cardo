# cardo-voice: voice bake-off bench

Host-side Python tooling (not shipped) for P4: picking Cardo's wake word engine, speech recognizer and
speech synthesizer, and generating the audio fixtures used to test `:voice`. CPU only.

```
uv sync                                   # Python 3.12, sherpa-onnx==2.0.1
uv run pytest                             # no network needed
uv run python -m cardo_voice.models --list
uv run python -m cardo_voice.models       # fetch every candidate (3.4 GB download, ~4.9 GB extracted)
uv run python -m cardo_voice.models vits-piper-es_ES-davefx-medium   # or just one
```

`models.fetch(name) -> Path` downloads into `out/downloads/`, checks the archive's sha256, extracts to
`out/models/<name>/` (a lone top-level directory is stripped) and writes a `.sha256` marker, so repeated calls
do nothing. `out/` is git-ignored. Sherpa assets come from the `k2-fsa/sherpa-onnx` release tags `kws-models`,
`asr-models` and `tts-models` (names checked 2026-11-02, latest code release v2.0.1). The sha256 values were
computed from our own downloads; the three KWS ones also match the release's `checksum.txt`.

## Layout

- `cardo_voice/candidates.json`: every candidate `{name, kind, url, sha256, license, langs, size_bytes, note}`.
- `data/commands/{en,es}.txt`: natural assistant commands, one per line, no wake word (later tasks prepend
  "Cardo,", "Hey Cardo,", "Oye Cardo,"). They cover every domain of spec section 3 (calls, messages,
  clock, reminders, notes, calendar, apps, device, settings panels, media, local answers, hand-offs,
  conversation). Spanish uses correct accents and the opening ¿ and ¡.
- `data/hard_negatives.txt`: the spec's nine near-misses plus about 115 more phrases (EN and ES) that sound like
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
| `vits-piper-es_MX-voice-high` | tts | es | 67 MB | Apache-2.0 | Piper es_MX |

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
to add back if the controller decides a public-domain dedication counts as eligible: it only needs a
`candidates.json` entry. Eligible Spanish Piper voices in the sherpa release are therefore just
`es_ES-davefx`, `es_ES-sharvard` (2 speakers) and `es_MX-voice`; that is only 4 distinct Spanish speakers.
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

## Findings that affect later tasks

1. **sherpa-onnx 2.0.x removed espeak-ng and piper-phonemize** (PR 4055, in v2.0.0). All Piper voices and Kokoro's
   Spanish voice (`em_santa`, speaker 53) need phonemes computed outside sherpa-onnx and passed in through
   `GenerationConfig.phoneme_codepoints`. With 2.0.1 and plain text, Piper returns no audio (`no lexicon, and no
   frontend available`) and Kokoro Spanish produces 0.4 s of junk. Kokoro English (lexicon) and Whisper work.
   The external phonemizer options are GPL (`espeak-ng`); `piper-phonemize` has no cp312 Linux wheel, while
   `espeakng-loader` + `phonemizer-fork` resolve for Python 3.12. This decides whether Piper/Kokoro Spanish can ship in an app.
2. Kokoro v1.0 in the sherpa packaging has only one Spanish voice.
3. Whisper, Canary, Parakeet, FastConformer and KWS models load with 2.0.1; Whisper tiny int8 transcribed its sample wav.
