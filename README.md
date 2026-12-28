# Both Seats

Describe a near miss at a junction, then sit in both seats and see who could see whom.

Work in progress for the Build with AI - PICO Space Program (PICO Spatial SDK 6.3.4, Kotlin). The code, package and repository still use the working name `sightline`.

## What it tells you

You tell the story by typing or speaking. The story reader (Claude, through a small relay) fills in a fixed form: what the car did, who else was there, where they came from, whether the car stopped, and anything parked or growing on the corner. Plain Kotlin then builds the junction and works out, frame by frame, what each person could see. The AI never decides visibility.

Every story gets one of four answers, worked out from the replay:
- **Hidden by the car:** names the part (left or right windscreen pillar, a wing mirror, the car body) and for how long.
- **Hidden by something on the street:** a parked car, a parked van, or a hedge or wall. These block both views, so it also says the other person couldn't see you.
- **Behind you:** outside what you can see by turning your head. The app doesn't model mirrors and says so.
- **In view:** "In this replay, nothing blocked your view", with how long they were visible, and a note that the app can't know about glare, distraction or other traffic.

Each answer has its own moment in the driver's seat: a pause late in the stretch where the pillar hid them (about half a second before they'd have come out), with a lean only when a small one would help; a pause just before they come out from behind the van; a nudge to look over your shoulder; or, when nothing hid them, a pause about 2 seconds before you'd have met, with them highlighted. From their seat, the app says what they had a clear view of. It never says who was at fault, and anything the story didn't say is shown as a guess you can change. When speeds were guessed, the headline also says how many likely speed combinations give the same answer.

**Try it without typing:** the first screen has three examples (a cyclist from the left, a cyclist behind a parked van, someone crossing on foot). Each lands a different answer. Their story-reader answers are saved in the app, so they work offline. The first example states both speeds (a car at about 25 mph, a bike at about 11 mph). Those speeds were chosen to show the effect: at them the cyclist stays behind the left pillar for 5.4 seconds. At other speeds the pillar can hide them for less time or not at all. Screenshots of each are in [`docs/screenshots/`](docs/screenshots/).

- How the story reader scores on 27 hand-written stories: [`docs/EVAL.md`](docs/EVAL.md)
- Building a release APK: [`docs/RELEASE.md`](docs/RELEASE.md)
- How this was built with AI, step by step: [`docs/AI_BUILD_LOG.md`](docs/AI_BUILD_LOG.md)
- Filming the lean on the emulator: `scripts/demo-lean.sh`

## What works so far

- `core/`: plain Kotlin, no headset needed. A crossroads (with a stop line only on the side where the story has one), one car and one cyclist or
  pedestrian, the car's pillars and window line, and line-of-sight checks from the
  driver's eye. Run `./gradlew :core:test`.
- `app/`: a PICO Stage app. The junction model sits in front of you; buttons put you
  in the driver's seat or the cyclist's seat at life size. When the cyclist is hidden,
  a red outline shows where they are through the pillar. In the driver's seat your real
  head position is used as the driver's eyes, so leaning changes what you can see.

## On your table

- On launch the app asks for room-scan access (`com.picovr.permission.SPATIAL_DATA`), reads the planes from the system's room scan and puts the junction on a table or flat surface within 2.5 m, scaled to fit it and turned so the driver's approach faces you. With no surface in reach, or without the permission, it floats in front of you. "Find my table" searches again.
- The table shows the middle 40 m of the junction, big enough to read the car and the people. Anyone who starts further out appears when they enter it.
- Pinch and drag the junction to move it. On a real surface it slides along the surface; floating, it moves freely.
- Checked in the PICO Emulator's bedroom scene (57 scanned planes): its tables are smaller than 45 cm and 4 to 5 m away, so the app correctly falls back to floating there. Placement was checked once with a test build that allowed the bed as a surface: the model landed on the bed. It has not been tried on a real headset or a real table.
- The emulator's scan reports some tabletops as facing down, so both horizontal orientations are accepted; height is measured from the scanned floor.
- Debug builds can widen the search: `adb shell settings put global sightline_reach 8`.

## Looking around the pillar

- Stepping into the driver's seat fades the view to dark and back (under half a second) and
  stops the replay at the moment that fits the answer (see "What it tells you" above). A
  button jumps back there after you play or scrub.
- In the driver's seat only the control panel shows; the story and the details the app
  understood come back at the table. The street runs on to grass, trees, buildings and sky.
  The control panel sits low over the dashboard, in front of the steering wheel and tilted
  toward you, in the same place for every story. It's below the line of sight over the
  dashboard, so it never covers the road or a person (`DashPanelTest` checks this from seven
  eye positions, and that the steering wheel doesn't cover it).
- In the cyclist's or walker's seat their own body isn't drawn, since the view is from inside
  their head.
- The panel shows how far you have moved your head from where you sat down. When leaning
  brings them into view (a quarter of the points on their body or more, including some of their
  head, shoulders or body), it says "They appeared after you leaned N cm." N is saved at the frame they first come into view, so leaning further doesn't
  change it.
- It also says how small a lean would have been enough at that moment, worked out from the
  same line-of-sight model: each direction (forward, toward the window, toward the middle,
  back) is tried a centimetre at a time, up to 40 cm, with the same rule: a quarter of the
  points, including head, shoulders or body. In the first example it is 5 cm toward the middle
  of the car. This is a figure from the model, not a measurement of a real car.
- Checked in the emulator with real head moves: `pico-cli camera move` moves the head pose the
  app reads, and `scripts/demo-lean.sh` makes the lean the app suggests. In the first example,
  after 5 cm toward the middle the panel says "They appeared after you leaned 5 cm.", and the
  cyclist's helmet, face, arm and front wheel are on screen past the pillar
  ([`lean-after.png`](docs/screenshots/lean-after.png)). For filming, `FILM=1` keeps leaning
  the same way 1 cm at a time until the whole cyclist is clear of the pillar; in the first
  example that took 19 cm of head movement in all
  ([`lean-film.png`](docs/screenshots/lean-film.png)). The app's suggestion and text don't
  change: it still says 5 cm, the lean at which the cyclist first counts as visible.
- What "visible" means: the app aims at fixed points on the drawn figure, 12 on a cyclist (front
  and rear wheel, knee, pedal foot, hips, mid-torso, shoulders, both hands, both forearms,
  helmet) and 8 on a walker (both shins, hips, mid-torso, shoulders, both hands, head). Under a
  quarter of them in view counts as hidden. The figure's shape is defined once in `core/` and
  the app draws exactly that, so every point is on something you can see (`FiguresTest`).
- A limit that showed up while checking:
  - An emulator screenshot is one eye's view, about 3.2 cm left of the middle of the head that
    the app measures from. The script moves the head another 3.2 cm before the after shot.
- Debug builds can also shift only the computed head position, without moving the camera
  (`adb shell settings put global sightline_lean 0.07,0,0`). Real leaning on a headset has not
  been tried yet.
- The fade was checked with a slowed debug setting (`sightline_fade_ms`).

## Change one thing

- In the table view, "Change one thing" replays the same near miss with one difference and
  compares it with the story as told:
  - **Lean N cm**: the driver leans by the smallest amount that showed the other road user
    at the hidden moment, for the whole approach.
  - **Wait 1 s**: the car sets off one second later.
- The comparison is "in view N s before you met": how long before the meeting moment they came
  into view and stayed in view. In the first example: as told, 0.6 s; leaning 5 cm toward
  the middle, 1.3 s; waiting 1 s, 3.4 s, with the car still about 11 m back when the cyclist
  reaches its path.
- These come from the same estimated scene and line-of-sight model. They are not a prediction
  of what would really have happened. Checked by core tests and by tapping each option in the
  emulator.

## Honesty notes

- The car's shape (pillar position and width, eye height) is an estimate for a generic
  family car, not a measurement of any real model.
- The replay is an illustration built from a description. It is not a record of what
  happened or of who was at fault.

## Story to scene

- `core/StoryForm.kt`: the fixed form the AI fills in from a story (who is telling it, what the car did, where the other party came from, speeds, which parts the story actually stated) and the code that turns it into a `Scenario`. Perspective changes (a cyclist saying "a car from my left") are done in code, not by the model. If the paths would never cross, or the direction is missing, the app asks one question instead of guessing. Guessed parts are marked so the app can show them as estimates.
- `core/src/test/resources/stories.json`: 27 messy test stories with the expected scene, written before any model was run on them.
- `relay/`: a tiny server that holds the API key, so it never ships in the headset app. `POST /story {"story": "..."}` returns the filled form. Stories are not stored or logged.
  - Run: `./gradlew :relay:run` (needs Java 17+, e.g. `JAVA_HOME=/opt/homebrew/opt/openjdk@21`) after `ant auth login` or with `ANTHROPIC_API_KEY` set (optional `SIGHTLINE_RELAY_TOKEN`, `HOST`, `PORT`, default `127.0.0.1:8787`; the emulator reaches it at `10.0.2.2`).
  - Hosted: `relay/deploy.sh PROJECT_ID` builds it and deploys it to Cloud Run (one instance at most). It reads the API key and the relay token from Secret Manager (`sightline-anthropic-key`, `sightline-relay-token`). Point a headset build at it with `sightline.relayUrl=https://…` and `sightline.relayToken=…` in `local.properties`.
  - Limits: the token ships inside the app, so it only keeps out casual traffic. What bounds the cost is a cap of 300 stories a day and 6 a minute per caller (`SIGHTLINE_DAILY_CAP`, `SIGHTLINE_PER_MINUTE`). Over a cap, the relay answers 429 with a plain message.
  - Eval: `./gradlew :relay:eval` runs the 27 stories (one follow-up allowed) and prints a score; results go to `local/eval/`.
- Voice: tap **Speak**, tell the story, tap **Stop**. The app records up to 55 seconds of 16 kHz audio in memory and sends it to the relay's `POST /transcribe`, which passes it to Google Cloud Speech-to-Text (v1, synchronous) as the Cloud Run service's own account, so there's no second key. The words land in the text box to check and fix before **Show me**. Audio isn't saved or logged by the app or the relay. Checked on the emulator with a recorded clip fed in place of the microphone (`adb shell settings put global sightline_debug VOICE` reads `/data/local/tmp/story.pcm`, debug builds only); the live microphone path hasn't been tried on a headset yet.
- Headset: the "What happened?" panel sends the story to the relay (address from `sightline.relayUrl` in `local.properties`, default `http://10.0.2.2:8787` for the emulator), shows the one follow-up question if needed, then rebuilds the replay. Guessed details are listed on the replay panel. Debug builds can send an example story with `adb shell settings put global sightline_debug STORY:0`.
