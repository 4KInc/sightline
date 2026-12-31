# Trying Both Seats in two minutes

Both Seats replays a near miss between a car and a cyclist or pedestrian from both seats, and shows in code what each person could see. This page gets it running on the official PICO Emulator.

## 1. Install (about 30 seconds)

You need the PICO Emulator running and `pico-cli` (or `adb`) on your PATH.

```
pico-cli emulator start
pico-cli app install path/to/both-seats.apk
pico-cli app launch com.heartlinmachado.sightline
```

`adb install path/to/both-seats.apk` works too. If an older copy signed with a different key is installed, uninstall it first: `pico-cli app uninstall com.heartlinmachado.sightline`.

On first launch the system asks to let "Both Seats" access spatial data. With **Allow** it looks for a table to put the junction on. With **Don't allow**, or if it finds no table, the junction floats in front of you and the panel says so; everything else works the same.

## 2. Watch an example (about 30 seconds, works offline)

The app opens on the first example: a cyclist from your left at a crossroads, with the junction on the table. The right panel says the left windscreen pillar hid the cyclist from you for 5.4 s.

![The app on launch](screenshots/judges-open.png)

- **Play** runs the replay at the table.
- **Driver's seat** puts you behind the wheel, paused where the pillar hides them. The panel over the dashboard says "You can see 0% of the cyclist".
- **Cyclist's seat** shows what they could see of you.
- Make sure sound is on and listen in the driver's seat while it plays: the cyclist's freewheel tick is heard on the left, faint at first and louder as they close in, while the pillar hides them. Sound doesn't depend on what you can see. (The emulator's audio can only be checked roughly.)
- On a headset, put both hands down on the model at the table and twist to turn it. The emulator can't do two hands.
- The other two examples, **Bike behind a van** and **Walker from the left**, are on the "What happened?" panel (tap **Back to my story** if the details panel is showing). All three use saved answers and work with no internet.

## 3. Lean around the pillar (about 30 seconds)

In the driver's seat of the first example, the panel suggests leaning about 5 cm toward the middle of the car. The emulator has no body to lean, so move its head with `pico-cli`. The app reads that head pose like a real lean:

```
pico-cli camera move --text "move right 5 centimeters"
```

The panel changes to "They appeared after you leaned 5 cm." The app counts the cyclist as visible once a quarter of them, including their upper body, is in view, so it says 25% here.

To see the whole cyclist come out from behind the pillar, keep leaning the same way, 19 cm in all:

```
pico-cli camera move --text "move right 14 centimeters"
```

The panel now says "You can see 100% of the cyclist", and the whole bike and rider are clear of the pillar.

![After leaning 19 cm in all](screenshots/judges-lean.png)

Put the head back where it started with:

```
pico-cli camera reset
```

The cyclist is hidden again and the panel says "Lean again to look."

## 4. Tell your own story (about 30 seconds, needs internet)

Type a near miss into the "What happened?" panel and tap **Show me**, for example:

> I stopped at the stop sign, then pulled out to go straight across, and a cyclist doing about 12 mph came from my left.

The story goes to the Both Seats relay, which asks Claude to fill in a fixed form (where they came from, speeds, whether you stopped, anything parked in the way). The app builds the scene from that form and works out what each person could see in code; the model never decides visibility. Tap any detail on "What Both Seats understood" to correct it. **Change one thing** replays the same moment with one change (for example **Wait 1 s**).

Without a connection, an edited or new story shows: "Both Seats can't reach its story reader right now. Check the headset's internet connection and try again, or tap one of the examples: they work offline."

## What was tested

The signed release APK built from commit 548b547, before the sound and the two-hand twist were added, was tested on the PICO Emulator: all three examples with airplane mode on (table and driver's seat), a typed story online through the table, both seats and "Change one thing", an edited story offline (the error above), spatial data allowed and not allowed, the lean with the commands above, run exactly as written, and closing and reopening the app. The sound and the twist were checked only on a debug build; the release APK will be checked again on the emulator when it is rebuilt with them. It has not been tested on a physical headset.
