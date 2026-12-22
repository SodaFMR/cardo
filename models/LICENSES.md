# Licences of the models in the app

Every file below is inside the APK. `artifacts.lock.json` has the address and the SHA-256 of the ones that are downloaded. The app must
show these credits, because most of the licences ask for it.

| Files in `voice/src/main/assets/voice/` | What it is | Made by | Licence |
|---|---|---|---|
| `silero_vad.onnx` | Speech detection | [Silero](https://github.com/snakers4/silero-vad) | MIT |
| `speaker.onnx` | Tells the enrolled voice from others: CAM++ trained on Mandarin and English speakers | [3D-Speaker](https://github.com/modelscope/3D-Speaker) | Apache-2.0 |
| `en/words/` | English recognition: Parakeet TDT-CTC 110M, converted to int8 by sherpa-onnx | [NVIDIA](https://huggingface.co/nvidia/parakeet-tdt_ctc-110m) | CC BY 4.0 |
| `es/words/` | Spanish recognition: FastConformer Hybrid Large, converted to int8 by sherpa-onnx | [NVIDIA](https://huggingface.co/nvidia/stt_es_fastconformer_hybrid_large_pc) | CC BY 4.0 |
| `en/speech/` | English speech synthesis: Pocket TTS, [converted to ONNX](https://huggingface.co/rxdtech/pocket-tts-onnx) | [Kyutai](https://huggingface.co/kyutai/pocket-tts-without-voice-cloning) | CC BY 4.0 |
| `en/voice.bin` | The English voice: what Pocket TTS remembers of speaker p339 of VCTK ([`jane`](https://huggingface.co/kyutai/tts-voices/tree/main/vctk)), made with `ml/voice/cardo_voice/pocket_voice.py` | [VCTK, University of Edinburgh](https://datashare.ed.ac.uk/handle/10283/3443) and Kyutai | CC BY 4.0 |
| `es/speech/` | Spanish speech synthesis: Piper voice [`es_ES-carlfm-medium`](https://huggingface.co/rhasspy/piper-voices/tree/97f2183611472245675bc257b5849a85ad0e853e/es/es_ES/carlfm/medium), trained on LibriVox readings of Galdós and started from a voice with CC0 data | [Piper voices](https://huggingface.co/rhasspy/piper-voices), [recordings](https://github.com/carlfm01/my-speech-datasets) | MIT (the model), public domain (the recordings) |
| `en/wake.onnx`, `es/wake.onnx` and their `.state` files | Wake phrase: a small network trained in `ml/voice`, on top of [speech_embedding](https://www.kaggle.com/models/google/speech-embedding) | Google (the embedding), this project (the rest) | Apache-2.0 |

## Data used to train the wake phrase models

No recording is in the app. The training audio was made or taken from these sources.

| Source | Use | Licence |
|---|---|---|
| Pocket TTS with 228 [donated voices](https://huggingface.co/kyutai/tts-voices) and 106 VCTK speakers | Speech with the wake phrase | CC BY 4.0 (the model), CC0 and CC BY 4.0 (the voices) |
| Piper voices `en_US-libritts_r`, `en_GB-vctk` | English speech with the wake phrase, and strong accents in Spanish | CC BY 4.0 |
| [Piper voices](https://huggingface.co/rhasspy/piper-voices) `es_ES-davefx`, `it_IT-paola`, `pt_BR-cadu`, `ro_RO-mihai` | Spanish speech with the wake phrase | CC0 |
| Piper voices `eu_ES-antton`, `eu_ES-maider`, `it_IT-serena`, `pt_BR-edresson` | Spanish speech with the wake phrase | CC BY 4.0 |
| Piper voice `es_MX-ald` | Spanish speech with the wake phrase | Unlicense |
| Kokoro v1.0 | Speech with the wake phrase | Apache-2.0 |
| [LibriSpeech](https://www.openslr.org/12) train-clean-100 | English speech without the phrase | CC BY 4.0 |
| [Multilingual LibriSpeech](https://www.openslr.org/94/), Spanish | Spanish speech without the phrase | CC BY 4.0 |
| [DEMAND](https://zenodo.org/records/1227121) | Background noise | CC BY 4.0 |
| [RIRs and noises](https://www.openslr.org/28/) | Rooms and noises | Apache-2.0 |

The training of `en_US-libritts_r` and `en_GB-vctk` started from the voice `en_US-lessac`, whose recordings have
[a research licence](https://www.cstr.ed.ac.uk/projects/blizzard/2013/lessac_blizzard2013/license.html). The app has no part of those voices,
only a network that learned from audio made with them. The other Piper voices are the versions of December 2026, which do not have that origin.
