# Cardo

A private voice assistant for Android, in English and Spanish. Your voice is processed on your phone and never leaves it.

[![CI](https://github.com/SodaFMR/cardo/actions/workflows/ci.yml/badge.svg)](https://github.com/SodaFMR/cardo/actions/workflows/ci.yml)
[![Licence: Apache-2.0](https://img.shields.io/badge/licence-Apache--2.0-blue.svg)](LICENSE)

> **In development. There is no release yet.** What is in `main` works on an emulator and has not been tried on a real phone. The first version will appear under [Releases](https://github.com/SodaFMR/cardo/releases).

## What it does

Say "Hey Cardo" (or "Oye Cardo" in Spanish), use the assistant gesture, or type. A thistle bloom opens at the bottom of the screen and Cardo handles calls, messages, alarms, timers, reminders, notes, calendar, apps, music, maps and phone settings. When something is missing it asks one short question, and it confirms before it sends a message or dials a number you dictated.

Cardo also opens creations, which are small apps that run inside it. It comes with five: a bill splitter, a workout log, a quiz, a shopping list and a month of habits. You can add others from a file, keep up to 20 versions of each one and put them on the home screen. They have no internet and cannot see anything else on the phone. Cardo Offline does not have them.

You can connect an AI account of your own (ChatGPT, OpenRouter, OpenAI or Claude). Cardo sends it the requests that it cannot answer by itself and reads you the answer. The AI can also propose reminders, events or messages for you to accept, and write small tools that you ask for. You pay your provider with your own account, and Cardo has no server in between. [docs/your-ai.md](docs/your-ai.md) says how it works.

The app starts in English. You can choose Spanish on the first screen or in settings. Each language has two voices, a woman and a man. In Spanish they are the ones of Google's text-to-speech app, which run on the phone and have the accent of Spain. Cardo has two of its own for phones without that app and for those who turn it off.

Requires Android 12 or newer on a 64-bit ARM phone.

## Privacy

The full list of what can leave the phone is in [PRIVACY.md](PRIVACY.md).

- The wake word, speech recognition, understanding and the voice all run on the phone. In Spanish, Google's text-to-speech app receives the text of the answers, unless you turn it off.
- Audio stays in a short memory buffer that is overwritten. It is never saved.
- No account of its own, analytics, telemetry, crash reporting or ads. The build fails if a library adds a telemetry component.
- Reminders, notes and settings stay in the app's private storage.
- Some questions, such as the weather, need the internet. Cardo asks before it goes online for the first time and sends only the city or search term to a short list of public services. It never sends your voice, contacts, messages or calendar. You can switch this off in settings, and everything else keeps working.
- Your own AI is off until you connect an account and choose that mode. The panel says "Sent to" and the name of the provider before anything leaves.

There are two apps:

| App | Application ID | Internet |
| --- | --- | --- |
| Cardo | `io.github.sodafmr.cardo` | Off until you accept it. Only the hosts in [`gradle/privacy/hosts.txt`](gradle/privacy/hosts.txt), always encrypted |
| Cardo Offline | `io.github.sodafmr.cardo.offline` | No internet permission and no network code |

Both can be installed at the same time. Reminders, notes and settings do not move from one to the other. [`gradle/privacy/`](gradle/privacy) lists the exact permissions of each app, and the build fails if an APK asks for anything else.

## Status

| Part | State |
| --- | --- |
| Project base, command schema, assistant registration, CI | Done |
| Understanding rules, dates, numbers, contact matching, conversation | Done |
| Trained language model (English and Spanish) | Done |
| Wake word | Done |
| Speech recognition and voice | Done |
| Bloom animation, panel, onboarding, settings, reminders and notes | Done |
| Calls, messages, alarms, calendar and the other actions | Done |
| Car voice button over Bluetooth, use alongside Android Auto | Built, not tried in a car yet |
| Spoken answers from the internet | Done |
| Creations, small apps in a closed box | Done |
| Your own AI account: conversation, proposals, small tools | Built and tested against a simulated provider, not with a real account yet |
| Integration and end-to-end tests | In progress |

A part is marked done when it works in the app. So far everything has been tested on an emulator, not on a real phone.

## How it works

1. A microphone service listens for the wake word on a short audio buffer in memory.
2. The bloom opens. Cardo waits until you stop talking, transcribes the sentence and checks the wake word a second time to discard false alarms.
3. A small trained model and exact rules for dates, numbers and names turn the sentence into one of Cardo's known commands.
4. Cardo asks if something is missing, runs the command, and answers on screen and aloud.

| Module | Contents |
| --- | --- |
| `:brain` | Commands, understanding, rules, name matching and conversation, in plain Kotlin |
| `:voice` | Microphone, wake word, speech recognition and speech |
| `:actions` | What each command does on the phone |
| `:net-api` | What the app may ask the internet for, without any network code |
| `:net` | The only code that connects. It is not part of Cardo Offline |
| `:app` | Assistant service, screens, bloom and settings |
| `ml/` | Python tools for training and benchmarks, not shipped |

Speech runs on [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and ONNX Runtime. The models of both languages are inside the APK, which takes about 650 MB. [`models/LICENSES.md`](models/LICENSES.md) says who made each one and under which licence.

## Install and update

When the first release is out:

1. Download the APK of Cardo or Cardo Offline from [the latest release](https://github.com/SodaFMR/cardo/releases/latest) and open it.
2. Choose Cardo under Settings, Apps, Default apps, Digital assistant app.
3. Set Cardo's battery use to Unrestricted so it can hear the wake word with the screen off.

Each release includes a `SHA256SUMS` file. The fingerprint of the signing certificate is in [`scripts/release-cert.sha256`](scripts/release-cert.sha256) and is the same for every version. To check a download:

```
sha256sum -c SHA256SUMS
apksigner verify --print-certs cardo-<version>.apk
```

[Obtainium](https://github.com/ImranR98/Obtainium) can install new versions for you. Add `https://github.com/SodaFMR/cardo` as an app.

## Build

You need JDK 17 and the Android SDK with platform `android-37.0` and build-tools `37.0.0`. Set `sdk.dir` in `local.properties` or define `ANDROID_HOME`.

```
./gradlew build
```

The first build downloads sherpa-onnx and the speech models, about 540 MB, and checks the hash of every file. Release APKs come out unsigned, because only `scripts/release.sh` has the key.

- `scripts/emulator.sh start|stop` runs the test emulator.
- `scripts/set-assistant.sh` makes Cardo the default assistant on the connected device. Pass `io.github.sodafmr.cardo.offline` for Cardo Offline.
- `scripts/box-check.sh` attacks the box that creations run in, on a phone or an emulator that is connected, and says which attacks each wall stops.
- `scripts/release.sh <version>` builds, signs and checks both APKs. Add `--publish` to create the GitHub release. The signing key lives in `~/.cardo-keys/`, outside the repository. Back it up, because without it installed copies cannot be updated.

## Contributing

Issues and pull requests are welcome. Please report security problems as [SECURITY.md](SECURITY.md) explains. Run `./gradlew build` first, and keep analytics and proprietary SDKs out.

## Licence

[Apache-2.0](LICENSE)
