#!/bin/zsh
# Films the driver's-seat lean on the PICO emulator, for the demo video.
# 1. Opens the first bundled example (cyclist from the left) in the driver's seat, paused where
#    the left windscreen pillar hides them.
# 2. Leans the emulator's head 8 cm toward the middle of the car with `pico-cli camera move`,
#    which moves the same head pose the app reads, so the app sees a real lean.
# 3. Saves before and after screenshots, then resets the camera.
# Needs: a debug build installed, the emulator running, pico-cli and adb on PATH.
set -e
DEV=${DEV:-emulator-5554}
OUT=${OUT:-docs/screenshots}
PKG=com.heartlinmachado.sightline
export ANDROID_SERIAL=$DEV
mkdir -p "$OUT"
pico-cli camera reset --device "$DEV" >/dev/null
adb shell settings put global sightline_debug "STORY:0::DRIVER"
adb shell am force-stop $PKG
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 18
adb exec-out screencap -p > "$OUT/lean-before.png"
pico-cli camera move --device "$DEV" --text "move right 8 centimeters" --format plain >/dev/null
sleep 3
adb exec-out screencap -p > "$OUT/lean-after.png"
pico-cli camera reset --device "$DEV" >/dev/null
adb shell settings delete global sightline_debug >/dev/null
echo "Saved $OUT/lean-before.png and $OUT/lean-after.png"
