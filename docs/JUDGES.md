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

On first launch the system asks to let "Both Seats" access spatial data. Choose **Allow** so it can find a table to put the junction on. If it finds none, the junction floats in front of you and the panel says so.

## 2. Watch an example (about 30 seconds, works offline)

The app opens on the first example: a cyclist from your left at a crossroads, with the junction on the table. The right panel says the left windscreen pillar hid the cyclist from you for 5.4 s.

![The app on launch](screenshots/judges-open.png)

- **Play** runs the replay at the table.
- **Driver's seat** puts you behind the wheel, paused where the pillar hides them. The panel over the dashboard says "You can see 0% of the cyclist".
- **Cyclist's seat** shows what they could see of you.
- The other two examples, **Bike behind a van** and **Walker from the left**, are on the "What happened?" panel (tap **Back to my story** if the details panel is showing). All three use saved answers and work with no internet.

## 3. Lean around the pillar (about 30 seconds)

In the driver's seat of the first example, the panel suggests leaning about 5 cm toward the middle of the car. The emulator has no body to lean, so move its head with `pico-cli`. The app reads that head pose like a real lean:

```
pico-cli camera move --text "move right 5 centimeters"
```

The panel changes to "They appeared after you leaned 5 cm." and shows how much of the cyclist you can now see.

![After leaning 5 cm](screenshots/judges-lean.png)

An emulator screenshot is one eye's view, about 3.2 cm left of the middle of the head that the app measures from. To see in the screenshot what the app counts, move another 3.2 cm: `pico-cli camera move --text "move right 3.2 centimeters"`. To see the whole cyclist clear of the pillar, keep going a centimetre at a time. Put the head back with `pico-cli camera reset`.

## 4. Tell your own story (about 30 seconds, needs internet)

Type a near miss into the "What happened?" panel and tap **Show me**, for example:

> I stopped at the stop sign, then pulled out to go straight across, and a cyclist doing about 12 mph came from my left.

The story goes to the Both Seats relay, which asks Claude to fill in a fixed form (where they came from, speeds, whether you stopped, anything parked in the way). The app builds the scene from that form and works out what each person could see in code; the model never decides visibility. Tap any detail on "What Both Seats understood" to correct it. **Change one thing** replays the same moment with one change (for example **Wait 1 s**).

Without a connection, an edited or new story shows: "Both Seats can't reach its story reader right now. Check the headset's internet connection and try again, or tap one of the examples: they work offline."

## What was tested

The signed release APK was tested on the PICO Emulator: all three examples with airplane mode on (table and driver's seat), a typed story online through the table, both seats and "Change one thing", an edited story offline (the error above), the lean with a real head move, and closing and reopening the app. It has not been tested on a physical headset.
