# freein app

A small coding agent for Android. It talks to any OpenAI-compatible endpoint (freein by
default), streams the answer, and works inside one folder on your phone.

- Kotlin + Jetpack Compose, minSdk 26, no native code.
- No ads, no accounts, no analytics, no third-party SDKs beyond OkHttp and
  kotlinx-serialization. The only network calls are the ones you point it at.

## What it does

- **Chat** with streaming answers from `POST {endpoint}/chat/completions`.
- **Console**: the bot's own console (`/bot` on the worker) in a shell, so a real turn on the
  runner can be started and watched from the phone. It is the same page the browser gets, with
  the same invite gate and the same live card; the app adds no engine of its own there.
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

CI runs all three on every push. Both the debug and the release APK are signed with the
same upload key, which is what lets a new build install over the previous one.

## The signing key

- It lives in this repository's Actions secrets: `SIGNING_KEYSTORE_B64` (the keystore,
  base64), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.
  GitHub secrets are write-only, so these cannot be read back - the backup below is the
  way to get the key out.
- Certificate SHA-256 of that key:

      f7cec787b6c44f45f323e21ecce7f8c4253095644117f8b425b70eada94d6beb

  `assembleRelease` is pinned to it: a release signed by anything else fails the build.
- A second copy of the keystore and its passwords is in the private repo
  `2350410920-bit/freein-app-signing` (the alias is in its `key-alias.txt`, and its
  README says how to check the keystore opens and reports the digest above).

Losing the key means the next build needs a new signature and everyone who has the app
installed must uninstall before they can update.

## Not in this version

Ads, accounts, sign-in, billing, Termux/proot, background execution, voice, telemetry.
