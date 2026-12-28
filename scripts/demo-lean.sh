#!/bin/zsh
# Films the driver's-seat lean on the PICO emulator, for the demo video.
# 1. Opens the first bundled example (cyclist from the left) in the driver's seat, paused where
#    the left windscreen pillar hides them.
# 2. Reads the lean the app suggests there (debug builds log it as "SightlineLean hint DIRECTION CM")
#    and makes exactly that lean with `pico-cli camera move`, which moves the same head pose the
#    app reads, so the app sees a real lean.
#    Then it moves another EYE_CM (3.2 cm by default) the same way before the after shot. The app
#    measures from the middle of the head, but an emulator screenshot is one eye's view, about
#    3.2 cm to the left of that middle (half the usual distance between the eyes). After the extra
#    move, that eye has leaned the suggested distance too, so the screenshot shows what the app
#    counts. The app's "They appeared after you leaned N cm" is saved at the moment they first
#    appear, so it still gives the lean the app needed.
# 3. Saves before and after screenshots, then resets the camera.
# Filming option, FILM=1: after the after shot it keeps leaning the same way, STEP_CM (1 cm) every
#    STEP_S (1.5 s) seconds, so a screen recording shows the cyclist sliding out from behind the
#    pillar. Debug builds log the share in view from the middle of the head ("SightlineLean live
#    PCT LEAN"). Once that reaches 100%, it moves EYE_CM more so the screenshot eye is there too,
#    plus MARGIN_CM (2 cm) so the edges of the drawn cyclist clear the pillar as well, and saves
#    lean-film.png. The app's numbers and text are untouched; this only moves the head further.
# Needs: a debug build installed, the emulator running, pico-cli and adb on PATH.
set -e
DEV=${DEV:-emulator-5554}
OUT=${OUT:-docs/screenshots}
STORY=${STORY:-0}
EYE_CM=${EYE_CM:-3.2}
FILM=${FILM:-0}
STEP_CM=${STEP_CM:-1}
STEP_S=${STEP_S:-1.5}
MARGIN_CM=${MARGIN_CM:-2}
MAX_STEPS=${MAX_STEPS:-40}
PKG=com.heartlinmachado.sightline
export ANDROID_SERIAL=$DEV
mkdir -p "$OUT"
pico-cli camera reset --device "$DEV" >/dev/null
adb logcat -c
adb shell settings put global sightline_debug "STORY:$STORY::DRIVER"
adb shell am force-stop $PKG
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 18
hint=$(adb logcat -d -s SightlineLean:I | grep -o 'hint .*' | tail -1)
set -- ${=hint}
if [[ "$2" == "" || "$2" == none ]]; then
  echo "The app suggests no lean for story $STORY, so there is nothing to film." >&2
  exit 1
fi
case $2 in
  TOWARD_MIDDLE) way=right ;;   # the driver sits on the left, so the middle of the car is to the right
  TOWARD_WINDOW) way=left ;;
  FORWARD) way=forward ;;
  BACK) way=back ;;
  *) echo "Unknown lean direction $2" >&2; exit 1 ;;
esac
echo "The app suggests leaning $3 cm $2: moving the head $way $3 cm."
adb exec-out screencap -p > "$OUT/lean-before.png"
pico-cli camera move --device "$DEV" --text "move $way $3 centimeters" --format plain >/dev/null
sleep 3
# Same direction for the screenshot eye; the eye sits to the left of the middle of the head.
case $way in
  right) pico-cli camera move --device "$DEV" --text "move right $EYE_CM centimeters" --format plain >/dev/null ;;
  left) echo "Leaning left: the left eye is already ahead of the middle of the head, no extra move." ;;
  *) pico-cli camera move --device "$DEV" --text "move right $EYE_CM centimeters" --format plain >/dev/null ;;
esac
sleep 3
adb exec-out screencap -p > "$OUT/lean-after.png"
if [[ $FILM == 1 ]]; then
  steps=0
  pct=$(adb logcat -d -s SightlineLean:I | grep -o 'live [0-9]* [0-9]*' | tail -1 | cut -d' ' -f2)
  while [[ ${pct:-0} -lt 100 ]]; do
    if (( steps >= MAX_STEPS )); then
      echo "Still ${pct:-0}% after $MAX_STEPS more steps; stopping without lean-film.png." >&2
      pico-cli camera reset --device "$DEV" >/dev/null
      exit 1
    fi
    pico-cli camera move --device "$DEV" --text "move $way $STEP_CM centimeters" --format plain >/dev/null
    sleep $STEP_S
    steps=$((steps + 1))
    pct=$(adb logcat -d -s SightlineLean:I | grep -o 'live [0-9]* [0-9]*' | tail -1 | cut -d' ' -f2)
    echo "  +$steps x $STEP_CM cm: ${pct:-?}% in view from the middle of the head"
  done
  extra=$MARGIN_CM
  [[ $way != left ]] && extra=$(echo "$EYE_CM + $MARGIN_CM" | bc)
  pico-cli camera move --device "$DEV" --text "move $way $extra centimeters" --format plain >/dev/null
  sleep 3
  adb exec-out screencap -p > "$OUT/lean-film.png"
  lean=$(adb logcat -d -s SightlineLean:I | grep -o 'live [0-9]* [0-9]*' | tail -1 | cut -d' ' -f3)
  echo "Whole cyclist clear: head moved ${lean:-?} cm in all. Saved $OUT/lean-film.png"
fi
pico-cli camera reset --device "$DEV" >/dev/null
adb shell settings delete global sightline_debug >/dev/null
echo "Saved $OUT/lean-before.png and $OUT/lean-after.png"
