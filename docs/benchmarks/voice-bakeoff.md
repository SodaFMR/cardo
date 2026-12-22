# Voice bake-off

Host-side measurements behind Cardo's voice stack: wake word, speech recognition and speech synthesis, all run
on CPU with sherpa-onnx 2.0.4 over the fixtures of `ml/voice/` (synthesized EN/ES speech, LibriSpeech, MLS Spanish,
DEMAND / generated noise). How to reproduce: `ml/voice/README.md`. Raw outputs live in `ml/voice/out/` (not committed).

## Wake

Pending.

## ASR

Pending.

## TTS

18 sentences per language with what Cardo says most: confirmations, times, names, places and questions. UTMOS22 predicts a naturalness
score from 1 to 5. It learned mostly from English and Mandarin listeners, so its Spanish values only rank the voices. WER is the lower
error of two recognisers that read the audio back. Times are processor time with one thread on a loaded machine.

### Spanish

| Voice | UTMOS mean (lowest) | WER % | First audio, ms | RTF | Result |
|---|---|---|---|---|---|
| **Piper `carlfm`, 2026** | 3.50 (3.19) | 1.0 | 194 | 0.19 | **Chosen** |
| Piper `sharvard` F, 2026 | 3.62 (3.08) | 0.0 | 170 | 0.18 | Says questions like statements |
| Piper `sharvard` M, 2026 | 2.91 (2.37) | 0.0 | 166 | 0.18 | |
| Piper `davefx`, 2026 | 2.65 (2.40) | 4.2 | 179 | 0.20 | |
| Kokoro `ef_dora` | 3.27 (2.62) | 1.6 | 3663 | 1.11 | Slower than real time |
| Supertonic 3 | 3.28 (2.69) | 1.0 | 1620 | 0.49 | OpenRAIL licence, late first audio |
| Pocket TTS, best of five speakers | 3.19 (2.74) | 14.6 | 181 | 0.71 | Unreliable, see below |

**Pocket TTS in Spanish.** A second test spoke 36 clips per setting. With the `davefx` recording, 10 of 36 clips had more than 30 % of
their words wrong (WER 19.5 %), and 12 of 36 with a lower temperature (22.9 %). With a donated recording WER was 10.2 %. Some clips stopped after
three words and others ran on for ten seconds. The same test in English gave WER 0.6 % over 32 clips, with none cut.

**Questions.** `bench_questions` says six phrases as a question and as a statement, six times each. A question ends 2.3 ± 0.4
semitones higher in `carlfm`, 2.9 ± 0.4 in `davefx` and −0.1 ± 0.3 in `sharvard` F, whose training text has no questions.

**Accent.** A phoneme recogniser (wav2vec2, 26 cases) hears the "z" and the soft "c" as in Spain in 69 % of the cases for `carlfm`, 73 % for
`sharvard` F and 69 % for the older `davefx`, whose speaker is from Spain. It hears an "s" instead in 77 % for Kokoro and 54 % for
Supertonic. The recogniser makes mistakes of its own, so only the difference between voices counts.

**First audio.** The Piper model is cut before its decoder and the audio comes in pieces that match the whole sentence exactly. With two
threads, as in the app, the first piece of `carlfm` is ready in 136 ms (median; 161 ms for the 90th percentile) with other work running
on the machine. Without the cut, a Piper voice needs the whole sentence, about 0.4 s.

**Pronunciation.** The app writes the phonemes with its own rules. On the 1,638 words of the bench texts, 1,615 are the same as with
espeak-ng 1.52. Most of the others are foreign names, some of them changed on purpose (WhatsApp, YouTube, Bluetooth).

### English

Pending.

## Owner voice

100 people reading in English (LibriSpeech) and 72 in Spanish (Multilingual LibriSpeech). Each one enrols with five recordings, as in the
app, and is compared with all the others. "Own voice rejected" is the share of the person's own trials that fail when one stranger in
20, or one in 100, gets in.

| Model | Licence | EN 1 s | EN 1 s, noise | EN 3 s | ES 1 s | ES 1 s, noise | ES 3 s | RTF |
|---|---|---|---|---|---|---|---|---|
| **CAM++ Mandarin and English (3D-Speaker)** | Apache-2.0 | 0.5 / 1.5 | 0.3 / 2.7 | 0.2 / 0.3 | 0.5 / 3.0 | 0.9 / 6.5 | 0.5 / 0.5 | 0.026 |
| CAM++ VoxCeleb (3D-Speaker) | Apache-2.0 | 0.7 / 4.3 | 1.8 / 6.8 | 0.2 / 0.3 | 1.4 / 4.2 | 2.1 / 7.4 | 0.5 / 0.5 | 0.026 |
| ResNet34-LM (WeSpeaker) | CC BY 4.0 | 0.7 / 3.2 | 1.2 / 5.7 | 0.5 / 1.2 | 1.2 / 4.2 | 1.6 / 7.4 | 0.5 / 0.5 | 0.061 |
| CAM++-LM (WeSpeaker) | CC BY 4.0 | 2.2 / 5.3 | 2.3 / 8.7 | 0.2 / 1.2 | 1.4 / 5.8 | 1.6 / 8.8 | 0.5 / 1.4 | 0.022 |

Each cell has the two rates in %, for one stranger in 20 and for one in 100. Noise is at 10 dB.

Limits in the app, the same for both languages:

| Setting | Speech | Limit | Strangers accepted, EN / ES | Own voice rejected, EN / ES | Own voice rejected with noise, EN / ES |
|---|---|---|---|---|---|
| Normal | Phrase only (1 s) | 0.27 | 1.8 % / 4.5 % | 1.0 % / 0.7 % | 2.2 % / 1.4 % |
| Normal | Phrase and command (3 s) | 0.34 | 1.3 % / 4.7 % | 0.3 % / 0.5 % | 0.5 % / 0.5 % |
| Strict | Phrase only (1 s) | 0.34 | 0.3 % / 0.7 % | 5.0 % / 4.2 % | 10.2 % / 8.1 % |
| Strict | Phrase and command (3 s) | 0.42 | 0.2 % / 0.8 % | 1.3 % / 0.5 % | 1.8 % / 0.9 % |

These are readings at home, and enrolment and test often share the microphone, so a phone across the room will do worse. The strangers
are men and women mixed. A relative with a similar voice gets in more often than these numbers say.
