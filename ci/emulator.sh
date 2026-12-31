#!/usr/bin/env bash
# Runs on the booted emulator inside reactivecircus/android-emulator-runner.
#
# It lives in a file because that action runs each line of an inline `script` as its own
# `sh -c`, so a variable set on one line is gone on the next - which is how an earlier
# version ended up calling coreutils `install -r` instead of adb.
set -uo pipefail

A=/usr/local/lib/android/sdk/platform-tools/adb
R=0

$A shell settings put global hide_error_dialogs 1 || true

# 393x780dp, the artboard's proportions: 1080/440*160 = 392.7, 2144/440*160 = 779.6.
$A shell wm size 1080x2144 || true
$A shell wm density 440 || true

./gradlew --no-daemon --stacktrace assembleDebug assembleDebugAndroidTest || R=$?

$A install -r -t app/build/outputs/apk/debug/app-debug.apk || R=1
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || R=1
$A shell am instrument -w -e class ai.freein.app.AgentFlowTest ai.freein.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrumentation.txt
grep -q 'OK (' instrumentation.txt || R=1

mkdir -p shots
for f in 0-home 1-streaming 2-approval 3-done 4-failure 4a-no-stream 5-empty-portrait 6-empty-landscape 7-empty-keyboard 8-bot-message 9-invite-wrong 10-invite-rejected 11a-after-good-code 11-invite-accepted 12-bot-tap 13-bot-loaded 14-bot-direct 15-bot-direct-loaded 16-console-running 16b-console-mid 17-console-done 18-recent 19-menu 20-settings 21-chat 22-after-signout 22-signed-out 23-typed 23-second-code 24-after-second-code; do
  $A exec-out run-as ai.freein.app cat "files/shots/$f.png" > "shots/$f.png" 2>/dev/null
  [ "$(head -c 8 "shots/$f.png" | od -An -tx1 | tr -d ' \n')" = "89504e470d0a1a0a" ] || rm -f "shots/$f.png"
done

# Can the release build install over the debug build people already have? Same signing
# key -> yes. A different one -> everyone who installed it must uninstall first.
echo "=== install-over test"
$A uninstall ai.freein.app || true
# Whatever release is live right now: during a tag run the new one does not exist yet, so
# this is the previous build, which is exactly the thing the new one has to install over.
PREV=$(curl -fsSL "https://api.github.com/repos/${GITHUB_REPOSITORY}/releases/latest" | jq -r '.assets[0].browser_download_url // empty')
echo "previous release asset: ${PREV:-none}"
if [ -n "$PREV" ] && curl -fsSL -o /tmp/published-debug.apk "$PREV"; then
  ls -l /tmp/published-debug.apk
  if $A install -r -t /tmp/published-debug.apk; then
    echo "STEP1-OK installed the previously published build"
  else
    echo "STEP1-FAILED could not install the previously published build"; R=1
  fi
  echo "--- on device before the upgrade:"
  $A shell dumpsys package ai.freein.app | grep -E 'versionName|versionCode' | head -2
  if $A install -r release-apk/app-release.apk; then
    echo "UPGRADE-OK the release build installed over the previous release"
  else
    echo "UPGRADE-FAILED Android refused the release over the previous release"
    R=1
  fi
  echo "--- on device after the upgrade:"
  $A shell dumpsys package ai.freein.app | grep -E 'versionName|versionCode' | head -2
else
  # A rate-limited or missing API answer is not a reason to fail the app's build; the
  # upgrade proof is skipped and the log says so.
  echo "STEP1-SKIPPED could not fetch the previous release to install over"
fi

$A logcat -d -t 4000 > logcat.txt
ls -la shots
exit $R
