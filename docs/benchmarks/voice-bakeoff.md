# Voice bake-off

Host-side measurements behind Cardo's voice stack: wake word, speech recognition and speech synthesis, all run
on CPU with sherpa-onnx 2.0.4 over the fixtures of `ml/voice/` (synthesized EN/ES speech, LibriSpeech, MLS Spanish,
DEMAND / generated noise). How to reproduce: `ml/voice/README.md`. Raw outputs live in `ml/voice/out/` (not committed).

## Wake

Spotters with an open vocabulary were measured first, with the phrase given as text. At 10 dB of noise the best one found 71 % of "Hey Cardo"
(GigaSpeech Zipformer) and 54 % of "Oye Cardo", before any check of the words. The target is 95 %, so Cardo has its own small network for each
language: Google's `speech_embedding` (Apache-2.0) as published and a temporal network of 33,000 weights trained here. `ml/voice/README.md` has the steps.

**How a hit is decided.** The network gives a score every 80 ms. From 0.995 the panel opens at once. Between 0.2 and 0.995 Cardo waits for
the recogniser to write something that sounds like the phrase, and shows nothing if it does not. In both cases a command is only accepted
if the words had the phrase. The table has the two steps together, with the normal limits of the app.

| | "Hey Cardo", English | "Oye Cardo", Spanish |
|---|---|---|
| Phrase and command said as one sentence, clean | 99.2 % | 94.2 % |
| 20 dB | 98.0 % | 94.2 % |
| **10 dB** | **95.1 %** | **95.8 %** |
| 5 dB | 89.8 % | 88.3 % |
| Phrase said apart, clean | 96.0 % (97.3 %) | 88.2 % (93.0 %) |
| 20 dB | 92.1 % (93.7 %) | 85.3 % (89.9 %) |
| **10 dB** | **89.4 % (90.6 %)** | **88.2 % (91.5 %)** |
| 5 dB | 81.9 % (82.5 %) | 77.9 % (81.4 %) |
| Other sentences accepted by mistake | 1.0 % | 0.4 % |
| Commands accepted by mistake in recorded speech | 0 in 16.8 h | 1 in 15.5 h |
| Panel opened by mistake, in 10 h of speech | 1.8 | 1.9 |
| Delay of the network after the end of the phrase, 90th percentile | 281 ms | 220 ms |

The value in brackets counts only the clips whose phrase the recogniser understands without noise, because some synthetic voices say it
wrong. One sentence: 244 and 240 clips for each noise level. Said apart: 227 and 136 clips where the voice said only the phrase, followed by a
command after 0 to 400 ms. Other sentences: 3,056 and 3,934 clips of
"Ricardo, ven aquí", "Hey Pardo, how are you?", "car door" and commands without the phrase. The hours of speech are LibriSpeech and AMI
meetings in English, and MLS and the European Parliament (VoxPopuli) in Spanish. The limits were chosen on these same clips, so a new set would give
slightly lower values.

**What the numbers mean.** The target of 95 % at 10 dB is met when phrase and command are one sentence, and missed by six or seven points when
the phrase is said apart. The target of one false accept in 10 h is met. **The wake phrases of this test are synthetic, and synthetic speech
flatters the result:** the voices speak clearly, close to the microphone and without hesitation. The real recall has to be measured with
people and a phone. The false accepts are measured with real speech.

- Other voices are the hardest noise. At 10 and 5 dB, with the phrase said apart, Cardo hears 60 % (English) and 50 % (Spanish) of the
  phrases with a television behind and 74 % and 66 % with a crowd. With the other noises it is 84 to 98 % and 79 to 97 %.
- Two Spanish test voices of low quality, `carlfm-x_low` and `daniela` (Argentina), are 12 % of these clips and 61 % of the misses.
- "Ricardo, ven aquí" opened Cardo in 34 of 40 clips until the training had sentences with that name and others like it. Now it is 2
  of 40. "Hey Pardo" still does it in 25 of 40.
- Calling somebody else, 24 voices for each of 32 sentences (`wake_people.py`). The first run accepted "Oye Carlos" from 8 voices, "Oye Carla" from
  5 and "Oye Carmen" from 4, so the check of the words now refuses Carlos, Carla, Carmen, Carol, Carolina and Karen, which the recogniser
  writes well. With that rule none of them passes, but the panel still opens for a moment with "Oye Carolina" (12 voices), "Oye Carlos" (6),
  "Oye Carla" (3) and "Oye Carmen" (2). "Hey Carter" passes from 11 voices and "Hey Carl" from 9, because the recogniser writes those two names for "Hey Cardo"
  too. "Hoy cargo yo con todo" passes from 3 and "Hey Harvey" from 1. The rest never do, the wake phrases of other assistants among them. The
  voices are not the same in every run: the first one had 8, 6, 8 and 0 for those four.
- Most English voices cannot say "Oye Cardo". The recogniser understood none of 90 such clips, so the Spanish training speech comes from
  voices of Spanish, Basque, Italian, Portuguese and Romanian and from donated voices that were cloned, and every training phrase was checked.

**The name alone** is an option and is off at the start. At 10 dB it is heard in 67 % (English) and 76 % (Spanish) of the clips, with no false
accept in 16.8 h of English and one in 15.5 h of Spanish.

## ASR

One recogniser per language, so models of 600 million parameters (Nemotron, Parakeet 0.6B; about 600 MB each) were left out, because both languages ship
inside the APK. Each cell is WER % and the share of clips written without a single error.

| Set | What it is |
|---|---|
| Commands | 408 synthesized commands per language, many voices, clean |
| Noisy | The same clips with café, street, living room, babble or television noise at 10 dB |
| Car | The same clips through a hands-free link (8 kHz, mu-law) with car noise at 10 dB |
| Names | Contact and artist names, a third of them from the other language |
| Phone | MInDS-14 (CC BY 4.0), real people on the telephone at 8 kHz. Its reference texts have mistakes |
| Read | FLEURS dev (CC BY 4.0), real people reading. The Spanish is Latin American |

| Spanish (100 clips per set) | Streams | Commands | Noisy | Car | Names | Phone | Read | Size, MB | Last pass, ms |
|---|---|---|---|---|---|---|---|---|---|
| **FastConformer 1424** | no | 11.6 / 67 | 18.4 / 58 | 10.6 / 71 | 25.4 / 42 | 13.4 / 36 | 4.7 / 47 | 136 | 142 |
| Kroko | yes | 12.9 / 61 | 15.3 / 55 | 13.5 / 63 | 31.7 / 31 | 12.6 / 35 | 3.3 / 58 | 149 | |
| Canary 180M (60 clips per set) | no | 7.1 / 80 | 12.1 / 75 | 7.8 / 75 | 17.8 / 47 | 10.1 / 45 | 3.5 / 55 | 207 | 380 |
| FastConformer 1424, the same 60 | no | 10.6 / 72 | 18.3 / 60 | 10.2 / 75 | 21.9 / 45 | 11.6 / 38 | 5.6 / 45 | 136 | 142 |

| English (60 clips per set) | Streams | Commands | Noisy | Car | Names | Phone | Read | Size, MB | Last pass, ms |
|---|---|---|---|---|---|---|---|---|---|
| **Parakeet TDT 110M** | no | 16.5 / 62 | 24.8 / 47 | 17.4 / 57 | 24.6 / 43 | 19.6 / 42 | 4.7 / 57 | 136 | 101 |
| Canary 180M | no | 12.7 / 60 | 20.8 / 50 | 15.8 / 63 | 31.2 / 32 | 20.7 / 43 | 4.2 / 62 | 207 | 363 |
| Kroko | yes | 16.8 / 53 | 18.6 / 53 | 16.5 / 55 | 36.3 / 23 | 23.2 / 32 | 11.4 / 35 | 68 | |
| FastConformer 480 ms (100 clips) | yes | 18.9 / 61 | 35.6 / 36 | 19.1 / 57 | 41.8 / 22 | | | 132 | |
| Moonshine base | no | 66.8 / 22 | 64.0 / 32 | 55.9 / 30 | 36.7 / 33 | 45.1 / 20 | 18.4 / 35 | 135 | |

**Choice.** Parakeet TDT 110M for English and FastConformer 1424 for Spanish, both from NVIDIA under CC BY 4.0. Neither streams, so the app
reads the audio again every 300 ms while the user talks and shows the text of each pass. They beat the streaming models on names in both
languages, and in Spanish on commands and car audio too. Kroko is better with background noise in both languages (15.3 % against 18.4 % in
Spanish, 18.6 % against 24.8 % in English).

Canary 180M makes fewer mistakes in Spanish, but each pass takes 2.7 times longer in Spanish and 3.6 times longer in English, which breaks the limit
of 300 ms on a phone. It also invents text now and then. It wrote "Llama a mamá" as one syllable repeated a hundred times.

**Lists of preferred words.** sherpa-onnx can favour a list of words with a beam search. With 33 command openings and 85 contact names, among them the
right ones, the Spanish names stayed at 45 % of clips without errors (WER 21.6 % against 21.9 %) and each pass took three times longer. The app
does not use it. What the recogniser writes for a name it does not know sounds like the name ("Llama Taqui" for "Llama a Paqui"), so
contacts should be searched by sound.

**Speed.** The last pass over a command of 2.5 to 4.5 s, with two threads, takes 142 ms in Spanish and 101 ms in English on the host (Ryzen 7
6800H, median of 12 commands, other work running). An earlier run with a busier machine gave 126 ms and 156 ms. The estimate for a Pixel 9 doubles the worst
run: about 285 ms in Spanish and 310 ms in English. The factor comes from two facts. In Geekbench 6 the two processors score about the same
with one core ([1,842](https://browser.geekbench.com/processors/amd-ryzen-7-6800h) for the 6800H, 1,672 and
[1,787](https://browser.geekbench.com/v6/cpu/baseline/18889579) in two published runs of a Pixel 9). A phone has a single core of that speed, so the second
thread runs on a slower one, and heat lowers both. Nothing has been measured on a phone.

The user waits less than that. The app decides that a command has ended after 600 ms of silence, and a pass that starts 200 ms or more into that silence
already has every word. If a pass takes 310 ms, the final text is ready at most 230 ms after the decision.

## TTS

18 sentences per language with what Cardo says most: confirmations, times, names, places and questions. UTMOS22 predicts a naturalness
score from 1 to 5. It learned mostly from English and Mandarin listeners, so its Spanish values only rank the voices. WER is the lower
error of two recognisers that read the audio back. Times are processor time with one thread on a loaded machine.

### Spanish

| Voice | UTMOS mean (lowest) | WER % | First audio, ms | RTF | Result |
|---|---|---|---|---|---|
| **Pocket TTS trained again, man** | 3.75 (3.10) | 0.0 | 65 | 0.26 | **Chosen** |
| **Pocket TTS trained again, woman** | 3.91 (3.28) | 2.1 | 65 | 0.26 | **Chosen** |
| Piper `carlfm`, 2026 | 3.50 (3.19) | 1.0 | 194 | 0.19 | The voice of the first versions |
| Piper `sharvard` F, 2026 | 3.62 (3.08) | 0.0 | 170 | 0.18 | Says questions like statements |
| Piper `sharvard` M, 2026 | 2.91 (2.37) | 0.0 | 166 | 0.18 | |
| Piper `davefx`, 2026 | 2.65 (2.40) | 4.2 | 179 | 0.20 | |
| Kokoro `ef_dora` | 3.27 (2.62) | 1.6 | 3663 | 1.11 | Slower than real time |
| Supertonic 3 | 3.28 (2.69) | 1.0 | 1620 | 0.49 | OpenRAIL licence, late first audio |
| Pocket TTS of April, best of five speakers | 3.19 (2.74) | 14.6 | 181 | 0.71 | Unreliable, see below |

**Pocket TTS in Spanish.** The model of April was unreliable. With the `davefx` recording, 10 of 36 clips had more than 30 % of their words
wrong (WER 19.5 %). Kyutai published a new Spanish model in October that reads well (WER 0 to 3 % with eight voices), but its "z" is an "s" in 16 to 21 of the 26
cases, as in Latin America. So Cardo trains it again on 5.8 hours of speech with the accent of Spain. The steps are in `ml/voice/README.md`.
The two chosen rows were measured later than the others, on the same computer with less work running, so their times are not comparable.

60 sentences that the training never saw, read by the int8 model as in the app:

| Voice | "z" as in Spain | "z" heard as "s" | WER % | UTMOS mean |
|---|---|---|---|---|
| Woman | 77 % | 2 % | 0.0 | 3.92 |
| Man | 77 % | 4 % | 0.3 | 3.83 |
| The big model that made the training speech, woman and man | 84 %, 89 % | 2 %, 1 % | 3.0, 3.1 | |

The values of the big model are for the 778 clips of each voice, before the ones with mistakes were thrown away. The rest of the "z" were heard as another
sound. The voices were chosen by ear between one man and three women. An earlier training, with calm speech of another model, had similar values and was rejected
by ear: the woman sounded like a man and both had noise. So the values only serve to find mistakes.

**The end of the speech.** The model says when it has finished. With the published limit, −4, the woman left out the last question in 3 of 48 readings, because the
signal passed −4 in the pause before it. In 121 sentences with the two Spanish voices the signal passed 8 at the end, and in the false ends seen it stayed under 0.
The limit of the Spanish model is 3, and 180 of 180 readings were whole. The signal of the English model grows little by little, so it keeps −4.

**Questions.** Measured with the Piper voices only. `bench_questions` says six phrases as a question and as a statement, six times each. A question ends 2.3 ± 0.4
semitones higher in `carlfm`, 2.9 ± 0.4 in `davefx` and −0.1 ± 0.3 in `sharvard` F, whose training text has no questions.

**Accent.** A phoneme recogniser (wav2vec2, 26 cases) hears the "z" and the soft "c" as in Spain in 69 % of the cases for `carlfm`, 73 % for
`sharvard` F and 69 % for the older `davefx`, whose speaker is from Spain. It hears an "s" instead in 77 % for Kokoro and 54 % for
Supertonic. The recogniser makes mistakes of its own, so only the difference between voices counts.

**First audio.** Cardo joins whole sentences until the limit of the model, 50 tokens, and plays the audio as it comes. With one thread the
first piece is ready in 130 ms.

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
