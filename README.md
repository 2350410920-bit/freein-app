# freein app

A small coding agent for Android. It talks to any OpenAI-compatible endpoint (freein by
default), streams the answer, and works inside one folder on your phone.

- Kotlin + Jetpack Compose, minSdk 26, no native code.
- No ads, no accounts, no analytics, no third-party SDKs beyond OkHttp and
  kotlinx-serialization. The only network calls are the ones you point it at.

## What it does

- **Chat** with streaming answers from `POST {endpoint}/chat/completions`.
- **Model picker** filled from the live `GET {endpoint}/models` list.
- **Agent loop** with four tools: `list_files`, `read_file`, `write_file`, `run_shell`.
- **Approval** before every write and every shell command, showing the command or the
  exact diff of the file change.
- **Tool log** under the conversation: every call, its arguments and its result.
- **Stops on failure.** A failed tool call or a network error shows the error and ends
  the run; it never retries in a loop.

## The workspace

Everything happens in `filesDir/workspace` inside the app's private storage. Paths are
resolved to canonical files and checked against that root, so `..` and absolute paths
cannot escape it. The shell tool runs `/system/bin/sh` with the workspace as its working
directory and `HOME`, as the app's own user: Android's app sandbox is what keeps it out
of other apps and of shared storage (the app asks for no storage permission).

## Setup

1. Install the debug APK.
2. Tap the gear, paste your freein key (`https://freein-ai.pages.dev`, Get a key).
3. Pick a model, ask for something.

## Build

```
./gradlew assembleDebug          # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # JVM tests: diff, workspace confinement
./gradlew connectedDebugAndroidTest   # emulator: streams, reads, writes with approval
```

CI runs all three on every push. The debug APK is signed with a fixed key stored in the
repository's Actions secrets, so a new build installs over the previous one.

## Not in this version

Ads, accounts, sign-in, billing, Termux/proot, background execution, voice, telemetry.
