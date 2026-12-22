# Voice bake-off

Host-side measurements behind Cardo's voice stack: wake word, speech recognition and speech synthesis, all run
on CPU with sherpa-onnx 2.0.4 over the fixtures of `ml/voice/` (synthesized EN/ES speech, LibriSpeech, MLS Spanish,
DEMAND / generated noise). How to reproduce: `ml/voice/README.md`. Raw outputs live in `ml/voice/out/` (not committed).

## Wake

Pending.

## ASR

One recogniser per language, so models of 600 million parameters (Nemotron, Parakeet 0.6B; about 600 MB each) were left out: both languages ship
inside the APK. Each cell is WER % and the share of clips written without a single error.

| Set | What it is |
|---|---|
| Commands | 408 synthesized commands per language, many voices, clean |
| Noisy | The same clips with café, street, living room, babble or television noise at 10 dB |
| Car | The same clips through a hands-free link (8 kHz, mu-law) with car noise at 10 dB |
| Names | Contact and artist names, a third of them from the other language |
| Phone | MInDS-14 (CC BY 4.0), real people on the telephone at 8 kHz. Its reference texts have mistakes |
| Read | FLEURS dev (CC BY 4.0), real people reading. The Spanish is Latin American |

ASR-TABLE

**Choice.** Parakeet TDT 110M for English and FastConformer 1424 for Spanish, both from NVIDIA under CC BY 4.0. Neither streams, so the app
reads the audio again every 300 ms while the user talks and shows the text of each pass. This beats the streaming models where it matters
most in Cardo, which is commands, the car and names. Kroko is better in Spanish with background noise (15.3 % against 18.4 %) and in English
with noise (18.6 % against 24.8 %).

**Speed.** With two threads the last pass over a command of 2.5 to 4.5 s takes 126 ms in Spanish and 156 ms in English on the host, a Ryzen 7
6800H with other work running. The estimate for a Pixel 9 doubles that: about 250 ms and 310 ms. The factor comes from two facts. In Geekbench 6 the two
processors score about the same with one core (1,842 for the 6800H; 1,653 to 1,787 in published Pixel 9 runs). A phone has a single core of that speed, so the
second thread runs on a slower one, and heat lowers both. It has not been measured on a phone.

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

| Voice | UTMOS mean (lowest) | WER % | First audio, ms | RTF | Result |
|---|---|---|---|---|---|
| **Pocket TTS `jane`** | 4.36 (4.08) | 0.0 | 92 | 0.36 | **Chosen** |
| Pocket TTS `alba` | 4.35 (4.20) | 1.1 | 100 | 0.39 | |
| Pocket TTS `vera` | 4.31 (4.14) | 1.1 | 130 | 0.53 | |
| Pocket TTS `michael` | 4.24 (3.90) | 0.0 | 86 | 0.34 | Best male voice |
| Pocket TTS `george` | 4.24 (3.65) | 0.0 | 112 | 0.43 | |
| Pocket TTS `anna` | 4.19 (3.91) | 0.6 | 100 | 0.41 | |
| Kokoro `af_heart` | 4.44 (4.36) | 1.1 | 2679 | 0.90 | First audio far too late |
| Kokoro `af_bella` | 3.96 (3.68) | 1.1 | 3099 | 1.03 | Slower than real time |
| Piper `libritts_r` | 4.20 (3.82) | 5.1 | 219 | 0.08 | |
| Piper `alba` | 4.16 (3.82) | 2.8 | 342 | 0.11 | |
| Piper `joe` | 4.12 (3.83) | 2.3 | 285 | 0.10 | |
| Supertonic 3 | 4.11 (3.41) | 0.0 | 1218 | 0.37 | OpenRAIL licence, late first audio |

`jane` also read 48 clips (16 sentences, three times each) from the voice file that ships. A recogniser wrote all of them correctly, apart from one
"to morrow" and the American spelling of "kilometres". `jane` is speaker p339 of VCTK. Another Pocket voice only needs another `voice.bin` (3.7 MB).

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
