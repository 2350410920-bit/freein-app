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
# The typing indicator asks the system whether animations are on and draws three still dots when
# they are not, which is the behaviour Ash asked for. A CI emulator with animation scales at 0
# would therefore photograph a deliberate still and prove nothing, so the scales are set to 1 here
# and the value is printed, so a frame set can always be read against the setting that produced it.
$A shell settings put global animator_duration_scale 1 || true
$A shell settings put global transition_animation_scale 1 || true
$A shell settings put global window_animation_scale 1 || true
echo "== animator_duration_scale: $($A shell settings get global animator_duration_scale | tr -d '\r')"

# 393x780dp, the artboard's proportions: 1080/440*160 = 392.7, 2144/440*160 = 779.6.
$A shell wm size 1080x2144 || true
$A shell wm density 440 || true

./gradlew --no-daemon --stacktrace assembleDebug assembleDebugAndroidTest || R=$?

$A install -r -t app/build/outputs/apk/debug/app-debug.apk || R=1
$A install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || R=1
$A shell am instrument -w -e class ai.freein.app.AgentFlowTest,ai.freein.app.InsetsTest,ai.freein.app.AnswerLookTest,ai.freein.app.ToolFailureTest,ai.freein.app.RetryTest ai.freein.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrumentation.txt
grep -q 'OK (' instrumentation.txt || R=1

# The insets are checked at a second configuration, because a control that clears the system bars
# at 393x780dp can still sit under a gesture bar at another size and density. His phone is 1080x2340;
# the first pass above is 1080x2144 at 440, this one matches his and uses a lower density so the dp
# viewport is a different shape too. Frames get a "-b" suffix so both sets survive.
$A shell wm size 1080x2340
$A shell wm density 400
sleep 3
# The bubble-width test runs here too: bubble widths are exactly the thing that must not be tuned
# to one screen, and this pass is a different size and density.
$A shell am instrument -w -e class ai.freein.app.InsetsTest,ai.freein.app.AgentFlowTest#bubblesHugTheirText -e frameSuffix b ai.freein.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrumentation-insets.txt
grep -q 'OK (' instrumentation-insets.txt || R=1
# back to the size the rest of this script assumes
$A shell wm size 1080x2144
$A shell wm density 440
sleep 2

# The typing indicator is motion, and a still frame cannot prove motion. One short recording of a
# held turn, with the dots running in real time, pulled with the frames so it can be watched rather
# than inferred. The test sleeps six seconds with the dots up; the recorder covers that window.
echo "=== recording the typing indicator"
$A shell screenrecord --time-limit 16 --bit-rate 5000000 --size 540x1200 /sdcard/typing.mp4 > screenrecord.txt 2>&1 &
sleep 2
$A shell am instrument -w -e class ai.freein.app.AgentFlowTest#theAnswerSideShowsTypingDotsBeforeAnythingArrives ai.freein.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrumentation-typing.txt
grep -q 'OK (' instrumentation-typing.txt || R=1
sleep 9
$A pull /sdcard/typing.mp4 shots/typing.mp4 >/dev/null 2>&1 || echo "== no recording pulled"
echo "== screenrecord said: $(cat screenrecord.txt | tr '\n' ' ' | head -c 400)"
ls -l shots/typing.mp4 2>/dev/null || true

# The motion itself: the real composable in the real app, with nothing paused. Six screencaps a few
# hundred milliseconds apart, which are assembled into a short video afterwards; screenrecord writes
# nothing on this emulator, pinned size or not.
echo "=== typing indicator: real-time frames"
mkdir -p shots
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --ez typingPreview true >/dev/null || true
sleep 3
for i in 1 2 3 4 5 6 7 8; do
  $A exec-out screencap -p > "shots/typing-t$i.png" 2>/dev/null || true
  sleep 0.15
done
ls -l shots/typing-t*.png 2>/dev/null | head -8
$A shell am force-stop ai.freein.app

# The login page, and the mascot's behaviour pool. It picks one of twelve behaviours every few
# seconds with a random gap, so a single frame proves nothing and a short burst shows at most two.
# Five bursts over about half a minute, screencap run on the device in a loop so the spacing between
# frames stays under the time a hop takes.
echo "=== login page: the still, and the mascot's behaviours"
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true >/dev/null || true
sleep 4
$A exec-out screencap -p > shots/login-still.png || true
# Ten bursts, not five: the pool picks a behaviour every one to three and a half seconds, so five
# bursts over twenty seconds caught only three of them unambiguously. A minute of bursts gives the
# frame set enough to name six or more.
mkdir -p shots
: > shots/lb-times.txt
for b in 1 2 3 4 5 6 7 8 9 10; do
  echo "$($A shell date +%s%3N) lb$b-start" >> shots/lb-times.txt
  $A shell "for i in 1 2 3 4 5 6 7 8 9 10 11 12; do screencap -p /sdcard/lb$b-\$i.png; sleep 0.1; done"
  sleep 3
done
$A shell 'ls /sdcard/lb*.png' | tr -d '\r' | while read -r f; do $A pull "$f" shots/ >/dev/null 2>&1 || true; done
$A shell 'rm -f /sdcard/lb*.png' || true
$A shell am force-stop ai.freein.app
echo "== login frames: $(ls shots/lb*.png 2>/dev/null | wc -l)"

# The character's scenes. A fall comes every three to six minutes, so the page takes a debug extra
# that plays one scene a second after it opens: same composable, same clock, no test-only drawing.
echo "=== mascot scenes: greet, walk, fall, and a tap that gets it up"
mkdir -p shots
: > shots/scene-times.txt
for scene in greet walk poke egg tobutton quarter side back; do
  $A shell am force-stop ai.freein.app
  $A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true --es loginScene $scene >/dev/null || true
  # A cold start after force-stop needs more than a second: at one second the first two shots were
  # the status bar over a black page, with the character not drawn yet.
  sleep 2.5
  for i in 1 2 3 4 5 6 7 8; do
    echo "$($A shell date +%s%3N) scene-$scene-$i" >> shots/scene-times.txt
    $A exec-out screencap -p > "shots/scene-$scene-$i.png" || true
    sleep 0.35
  done
done
# The page's own states: a sign-in waiting, and a sign-in that failed. Each is the real screen with
# the real mascot, driven by the same flags the app uses at runtime.
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true --ez loginBusy true >/dev/null || true
sleep 2
for i in 1 2 3 4 5 6; do
  $A exec-out screencap -p > "shots/scene-waiting-$i.png" || true
  sleep 0.35
done
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true --es loginError "freein could not reach Google. Try again." >/dev/null || true
sleep 1
for i in 1 2 3 4 5 6; do
  $A exec-out screencap -p > "shots/scene-failed-$i.png" || true
  sleep 0.35
done
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true --es loginScene fall >/dev/null || true
sleep 1
# It goes over at about 1.2s, wriggles, lies there with a bubble, and would get up after 12 to 18s.
for i in $(seq 1 24); do
  $A exec-out screencap -p > "shots/scene-fall-$i.png" || true
  sleep 0.35
done
# The mascot is a 132dp box, centred, near the top of the page: 540, 520 on a 1080-wide screen.
$A shell input tap 540 520 || true
for i in $(seq 25 32); do
  $A exec-out screencap -p > "shots/scene-fall-$i.png" || true
  sleep 0.35
done
$A shell am force-stop ai.freein.app
echo "== scene frames: $(ls shots/scene-*.png 2>/dev/null | wc -l)"

# One unedited session: the page as a stranger meets it, nothing forced. The frames say what it did;
# the app's own log, in the same clock as the frame timestamps, says why each change happened.
echo "=== an unedited session"
$A shell am force-stop ai.freein.app
$A logcat -c || true
$A logcat -v epoch -s freein-mascot:I > shots/session-log.txt 2>&1 &
LOGPID=$!
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true >/dev/null || true
sleep 2
: > shots/session-times.txt
for i in $(seq 1 90); do
  echo "$($A shell date +%s%3N) session-$i" >> shots/session-times.txt
  $A exec-out screencap -p > "shots/session-$i.png" || true
  sleep 0.1
done
kill $LOGPID 2>/dev/null || true
sleep 1
$A shell am force-stop ai.freein.app
echo "== session frames: $(ls shots/session-*.png 2>/dev/null | wc -l), log lines: $(wc -l < shots/session-log.txt 2>/dev/null || echo 0)"
head -5 shots/session-log.txt 2>/dev/null || true

# The same page with the phone's animations off. Nothing may move, and a tap must still change the
# face: six frames a third of a second apart, and they should be identical. Measured rather than
# eyeballed, by comparing the files afterwards.
echo "=== login page with animations off"
$A shell settings put global animator_duration_scale 0
$A shell settings put global transition_animation_scale 0
$A shell settings put global window_animation_scale 0
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --ez loginPreview true >/dev/null || true
sleep 4
for i in 1 2 3 4 5 6; do
  $A exec-out screencap -p > "shots/login-still-animoff-$i.png" || true
  sleep 0.3
done
$A shell settings put global animator_duration_scale 1
$A shell settings put global transition_animation_scale 1
$A shell settings put global window_animation_scale 1
$A shell am force-stop ai.freein.app

# Pull whatever the tests wrote. This used to be a fixed list of names, which silently dropped
# every new frame - the one taken at the moment a test failed included.
mkdir -p shots
for f in $($A shell run-as ai.freein.app ls files/shots 2>/dev/null | tr -d '\r'); do
  case "$f" in *.png) ;; *) continue ;; esac
  $A exec-out run-as ai.freein.app cat "files/shots/$f" > "shots/$f" 2>/dev/null
  [ "$(head -c 8 "shots/$f" | od -An -tx1 | tr -d ' \n')" = "89504e470d0a1a0a" ] || rm -f "shots/$f"
done

# P0 acceptance: the operator console is gone from the end-user app. The invite gate is
# passed by now (the test above accepted a code), so this is the shell a real person sees.
echo "=== P0 acceptance: no operator console in the end-user app"
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity >/dev/null || R=1
sleep 4
$A exec-out screencap -p > shots/p0-home.png
# dumpsys prints the same activity twice, as .MainActivity and as the fully qualified name, so
# normalise to the class name before comparing.
SURFACES=$($A shell dumpsys activity activities | grep -oE 'ai\.freein\.app/[A-Za-z0-9_.]*Activity' | sed 's|.*/||; s|^.*\.||' | sort -u | tr '\n' ' ')
echo "surfaces: ${SURFACES}"
if [ "${SURFACES}" = "MainActivity " ]; then
  echo "P0-OK one surface only, no second activity and no web shell"
else
  echo "P0-FAIL the app put up more than MainActivity: ${SURFACES}"; R=1
fi
# The old test-only extra used to open the console. It must now do nothing at all.
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity --es freein.openBot x >/dev/null || true
sleep 4
$A exec-out screencap -p > shots/p0-old-extra.png
AFTER=$($A shell dumpsys activity activities | grep -oE 'ai\.freein\.app/[A-Za-z0-9_.]*Activity' | sed 's|.*/||; s|^.*\.||' | sort -u | tr '\n' ' ')
echo "surfaces after the old openBot extra: ${AFTER}"
if [ "${AFTER}" = "MainActivity " ]; then
  echo "P0-OK the old openBot extra opens nothing else"
else
  echo "P0-FAIL the old openBot extra still reaches: ${AFTER}"; R=1
fi
# No web engine left in the app at all: the console page was the only thing that used one.
if grep -rq 'android.webkit\|WebView' app/src/main/java; then
  echo "P0-FAIL a WebView is still in the app's source"; R=1
else
  echo "P0-OK no WebView anywhere in the app's source"
fi

# Motion, photographed from outside the test process. The in-process screenshot API returns a
# frame that does not contain an animation in flight - a five-frame burst across a held press came
# back byte-identical to the resting frame - so a press and a transition can only be caught here.
# Coordinates are for 1080x2144 at 440dpi, which is what the section above restores: the menu
# circle is 48dp = 132px centred on (120, 243), the avatar 40dp = 110px centred on (969, 243).
echo "=== motion: a held press and the transitions, from adb"
$A shell am force-stop ai.freein.app
$A shell am start -n ai.freein.app/.MainActivity >/dev/null || true
sleep 4
$A exec-out screencap -p > shots/60-motion-rest.png || true
# Two seconds of hold, so a screencap round trip cannot miss the pressed state.
$A shell input swipe 120 243 120 243 2000 &
HOLD=$!
for i in 0 1 2; do
  sleep 0.3
  $A exec-out screencap -p > "shots/61-press-$i.png" || true
done
wait $HOLD
# Releasing the press opens the recent sheet, so this catches its arrival. The tap and the burst
# are one adb command on purpose: an exec-out screencap round trip is slower than the 200ms slide
# and every frame came back after the sheet had already settled. On the device the burst runs at
# screencap speed, so the early frames are inside the animation.
$A shell 'input tap 120 243; for i in 1 2 3 4 5 6; do screencap -p /sdcard/sheet$i.png; done' || true
sleep 2
$A shell screencap -p /sdcard/sheet-settled.png || true
# Dismiss the sheet on the scrim, then tap the avatar and catch Settings arriving, same way.
$A shell 'input tap 540 420' || true
sleep 2
$A shell 'input tap 969 243; for i in 1 2 3 4 5 6; do screencap -p /sdcard/settings$i.png; done' || true
sleep 2
$A shell screencap -p /sdcard/settings-settled.png || true
for n in sheet1 sheet2 sheet3 sheet4 sheet5 sheet6 sheet-settled settings1 settings2 settings3 settings4 settings5 settings6 settings-settled; do
  $A exec-out cat "/sdcard/$n.png" > "shots/62-$n.png" 2>/dev/null || true
  [ "$(head -c 8 "shots/62-$n.png" | od -An -tx1 | tr -d ' \n')" = "89504e470d0a1a0a" ] || rm -f "shots/62-$n.png"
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

# The launcher's own drawing of our icon, which is the only honest way to see the adaptive mask.
$A shell input keyevent KEYCODE_HOME || true
sleep 4
$A exec-out screencap -p > shots/30-launcher.png || true

$A logcat -d -t 4000 > logcat.txt
ls -la shots
exit $R
