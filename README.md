# Both Seats

Describe a near miss at a junction in your own words. Both Seats rebuilds it on your table in mixed reality, then puts you in the driver's seat and the cyclist's or walker's seat at life size, so you can see what each person could actually see.

| In the driver's seat: the cyclist is hidden behind the left windscreen pillar (red outline) | After a 5 cm lean toward the middle of the car, they appear |
|---|---|
| ![Driver's seat, paused: the cyclist is shown only as a red outline behind the left windscreen pillar](docs/screenshots/lean-before.png) | ![The same moment after leaning 5 cm: the cyclist's helmet, arm and front wheel are visible past the pillar, and the panel says "They appeared after you leaned 5 cm."](docs/screenshots/lean-after.png) |

**Try it:** [two minutes on the PICO Emulator](docs/JUDGES.md) · **APK:** to be attached to this repository's Releases page · **Video:** coming soon · **Built on:** PICO Spatial SDK 6.3.4 (Kotlin, Stage and Spatial UI, room scan planes, head pose), Claude (`claude-opus-5-5`) through a small relay on Google Cloud Run · Built for Build with AI - PICO Space Program

The code, package and repository use the working name `sightline`. The app is called Both Seats.

**At a glance**

| Piece | What it does in Both Seats |
|---|---|
| PICO room scan (spatial data) | Finds a table or flat surface within 2.5 m and puts the junction on it, scaled to fit and turned so the driver's approach faces you |
| PICO head pose | In the driver's seat your real head position is the driver's eyes, so leaning changes what you can see |
| Stage and Spatial UI panels | The story panel, "What Both Seats understood" (every detail tappable), the replay controls, and a panel low over the dashboard in the driver's seat |
| Claude, through the relay | Reads the story, typed or spoken, and fills in a fixed form: what the car did, who else was there, where they came from, speeds, whether the car stopped, anything parked on the corner. Asks at most one follow-up question |
| Plain Kotlin (`core/`, no AI) | Builds the junction from the form and works out, frame by frame, what each person could see. The AI never decides visibility |
| Google Cloud Speech-to-Text | Turns a spoken story into text, through the same relay, for you to check before it is used |

From story to answer: you tell the story → Claude fills in the form → code builds the scene and checks every line of sight → one answer, with the moment that shows it → you sit in each seat, lean, or change one thing.

**Proof you can check**
- Open the app: the first example says *"The left windscreen pillar hid the cyclist from you for 5.4 s."* Tap **Driver's seat**: the replay pauses with the cyclist behind the pillar, and the dashboard panel says *"You can see 0% of the cyclist"*.
- Lean 5 cm on the emulator (`pico-cli camera move --text "move right 5 centimeters"`): the panel changes to *"They appeared after you leaned 5 cm."* Lean on to 19 cm and the whole cyclist is clear of the pillar ([steps](docs/JUDGES.md#3-lean-around-the-pillar-about-30-seconds)).
- The three examples land three different answers and work with no internet: the left pillar (5.4 s), a parked van that hid each of you from the other (1.4 s), and a walker who was in view the whole time (5.7 of 5.7 s).
- `./gradlew :core:test :relay:test`: **132 tests, 0 failed** (core 122, relay 10). They include the line-of-sight model, the lean search, the story form, and a check from seven eye positions that the dashboard panel never covers the road or a person.
- The story reader was scored on 27 hand-written stories whose expected answers were written before any model saw them: **25 of 27** fully right, **27 of 27** on the scene itself ([how it was scored](docs/EVAL.md)).

## The problem

After a near miss, each person usually tells it from their own seat. The driver says the cyclist came out of nowhere. The cyclist says the driver never looked. Often both are telling the truth: a windscreen pillar, a parked van or a hedge can hide someone for seconds while they have a clear view of you. That is hard to explain in words and easy to show from inside each person's head. Both Seats is for the driver or rider who wants to understand what happened, and for anyone teaching road safety who wants to show it rather than describe it.

## One near miss, start to finish

The first example: *"I was driving straight through a crossroads at about 25 mph with no stop sign on my side when a cyclist doing about 11 mph came from my left, and I braked hard."*

1. **The scene is built on your table.** The junction appears on a scanned table (or floating in front of you) with the car, the cyclist and their paths. The panel says what Both Seats understood; any detail can be tapped and changed.

   ![The junction on the table, with the story on the right and "What Both Seats understood" on the left](docs/screenshots/ex0-table.png)

2. **One answer.** The code replays the approach frame by frame from the driver's eyes and finds that the left windscreen pillar hid the cyclist for 5.4 seconds.
3. **Sit in the driver's seat.** The view fades to dark and back and pauses late in the stretch where the pillar hides them, about half a second before they would have come out. A red outline shows where they are, through the pillar.

   ![Driver's seat: the windscreen, the left pillar, and the panel low over the dashboard](docs/screenshots/ex0-driver.png)

4. **Lean to look.** The panel suggests the smallest lean that would have shown them at that moment (5 cm toward the middle of the car), worked out from the same model. Lean, and it says when they appeared.
5. **Sit in the cyclist's seat.** The view is from inside their head, so their own body isn't drawn. The panel says what they had a clear view of, and for how long.

6. **Change one thing.** Replay the same moment leaning 5 cm, or with the car setting off 1 second later, and compare how long before you met the cyclist came into view and stayed in view: 0.6 s as told, 1.3 s leaning, 3.4 s waiting (the car is then still about 11 m back when the cyclist reaches its path).

It never says who was at fault.

## What it does

**Four kinds of answer.** Every story gets one of them, worked out from the replay:

| Answer | What the app says | The moment it shows in the driver's seat |
|---|---|---|
| Hidden by the car | Names the part (left or right windscreen pillar, a wing mirror, the car body) and for how long | Paused late in the hidden stretch, with a lean suggested only when a small one would help |
| Hidden by something on the street | A parked car, a parked van, or a hedge or wall. These block both views, so it also says the other person couldn't see you | Paused just before they come out from behind it |
| Behind you | Outside what you can see by turning your head. The app doesn't model mirrors and says so | A nudge to look over your shoulder |
| In view | "In this replay, nothing blocked your view", with how long they were visible, and a note that the app can't know about glare, distraction or other traffic | Paused about 2 seconds before you would have met, with them highlighted |

| Parked van: the red outline shows the cyclist behind it | Walker: in view, highlighted | From the cyclist's seat (van example) |
|---|---|---|
| ![Driver's seat: a red outline over the van parked on the right, where the cyclist is](docs/screenshots/ex1-driver.png) | ![Driver's seat: the walker on the road ahead with a yellow highlight](docs/screenshots/ex2-driver.png) | ![Cyclist's seat: the car in plain view](docs/screenshots/ex1-cyclist.png) |

**Guesses are marked.** Anything the story didn't say (a speed, whether you stopped) is shown as a guess you can change. When speeds were guessed, the app replays nine likely speed combinations and says how many give the same answer, for example *"Speeds were guessed, but the result is the same in all 9 likely speed combinations."*

**Your story, typed or spoken.** Type into "What happened?", or tap **Speak**, tell it, and tap **Stop**. The words land in the text box to check and fix before **Show me**. If the story leaves out where the other person came from, or the paths would never cross, the app asks one question instead of guessing. A cyclist saying "a car from my left" works too: changes of perspective are done in code, not by the model.

**On your table.** The app reads the planes from the system's room scan and puts the junction on a table or flat surface within 2.5 m. The table shows the middle 40 m of the junction. Pinch and drag to move it; on a real surface it slides along the surface. With no surface in reach, or without the permission, it floats in front of you and says so. **Find my table** searches again.

**Looking around the pillar.** In the driver's seat only the control panel shows, low over the dashboard and tilted toward you, in the same place for every story. The panel shows how far you have moved your head from where you sat down, and when they came into view: *"They appeared after you leaned N cm."* It also says how small a lean would have been enough: each direction (forward, toward the window, toward the middle, back) is tried a centimetre at a time, up to 40 cm, with the same rule for "visible".

**What "visible" means.** The app aims at fixed points on the drawn figure: 12 on a cyclist (front and rear wheel, knee, pedal foot, hips, mid-torso, shoulders, both hands, both forearms, helmet) and 8 on a walker (both shins, hips, mid-torso, shoulders, both hands, head). Under a quarter of them in view counts as hidden, and a person only counts as visible when some of their head, shoulders or body is in view. The figure's shape is defined once in `core/` and the app draws exactly that, so every point is on something you can see (`FiguresTest`).

**Sound.** A soft sound when you change seats and when the person comes into view, with a mute button. In the seats you also hear the replay. The cyclist's freewheel tick or the walker's footsteps come from where they really are, a little quieter inside the car, and in their seat you hear the car's engine. It is quiet at the table, when paused, after the replay ends, and when muted. Loudness falls as 1/distance from your eye (full within 4 m, never below 10%). Sound travels around the windscreen pillar, so you can hear them while the pillar hides them, and the sound never shows what is visible: it is worked out from the seat, play state and mute only. The sounds were made from scratch for this project ([credits](docs/CREDITS.md)).

**The scene.** The junction is lit by a sun and a real photographed sky, with soft shadows. The car has rounded edges, lights, wheels, seats and a dashboard; the road, pavements and grass use photo textures at their real size; parked cars, vans and hedges are detailed; and far off there are buildings with windows and trees. None of this changes the answer. Every part of the car that can hide someone is drawn exactly on the outline the maths uses, anything a parked vehicle or hedge hides in the maths is covered by its drawing too (`StreetObjectLookTest`), and the far scenery stands more than 160 m away, past any sight line. In the driver's seat the pillar stays a flat, sharp black, and shadows are switched off on the people so they can't give away someone who is hidden.

## What is real, and what is not

- **Real:** the story reader, the relay (hosted on Cloud Run), voice input, the table placement from the room scan, the line-of-sight model, the lean, both seats and "Change one thing" all run in the app. The signed release APK (version 1.1) built from commit 33a88ac, with the sound and the lit scene, was tested on the official PICO Emulator after a fresh install with spatial data refused: all three examples, both seats, play and mute, "Lean 5 cm" and "Wait 1 s", and closing and reopening. On a fresh install the app first opened with a "not responding" warning, because building the scene held up the app for about 6 seconds while the permission prompt appeared; building each shape once brought that to under 2 seconds, and the warning no longer appears. A typed story through the relay was last tried on the earlier release build, commit 548b547.
- **Estimated:** the car's shape (pillar position and width, eye height) is an estimate for a generic family car, not a measurement of any real model. The suggested lean is a figure from that model, not a measurement of a real car.
- **An illustration, not a record:** the replay is built from a description. It is not a record of what happened or of who was at fault. "Change one thing" shows the same estimated scene with one difference; it is not a prediction of what would really have happened.
- **Not yet tried on a physical headset:** real leaning, the live microphone (voice was checked with a recorded clip fed in place of the microphone), and placement on a real table. A two-hand twist to turn the model is in the code but switched off in release builds, because the emulator can't make two hands and it has never been tried on a headset. The new lighting, textures and scenery kept the emulator at 60 frames a second (16.7 ms a frame) in both seats; frame rate on a headset has not been measured. Positional sound was checked only roughly on the emulator. In the driver's seat the cyclist from the left measured about 10.6 dB louder in the left ear, which does not prove 3D placement. In the emulator's bedroom scene the tables are smaller than 45 cm and 4 to 5 m away, so the app correctly floats the junction there; a test build that allowed the bed as a surface put the model on the bed.
- **AI's role is limited.** Claude fills in the form. It never decides who could see whom, the answer, the timings or the lean. Same form, same answer, every time.

## Try it (judges)

[docs/JUDGES.md](docs/JUDGES.md) gets it running on the official PICO Emulator in two minutes: install, watch an example offline, lean around the pillar with `pico-cli`, and tell your own story.

```
pico-cli emulator start
pico-cli app install path/to/both-seats.apk
pico-cli app launch com.heartlinmachado.sightline
```

![The app on launch in the PICO Emulator](docs/screenshots/judges-open.png)

## How it is built

```
 headset app (app/, PICO Spatial SDK)                       relay (relay/, Cloud Run)
 ┌───────────────────────────────────────────┐   story    ┌──────────────────────────────┐
 │ StoryPanel: type or Speak                 │ ─────────> │ POST /story  → Claude        │
 │ RelayClient                               │ <───────── │   fills in the fixed form    │
 │                                           │    form    │ POST /transcribe → Speech-   │
 │ core/ (plain Kotlin, no AI, no headset)   │            │   to-Text (audio not kept)   │
 │   StoryForm → Scenario → Replay           │            │ caps: 300 a day, 6 a minute  │
 │   line of sight from the driver's eye     │            └──────────────────────────────┘
 │   Verdict, LeanReveal, DashPanel, Figures │
 │                                           │
 │ JunctionScene: the model on the table     │
 │ TablePlacement: room scan planes          │
 │ head pose → driver's eyes                 │
 └───────────────────────────────────────────┘
```

- **`core/`**: plain Kotlin, no headset needed. The fixed form the AI fills in (`StoryForm.kt`) and the code that turns it into a `Scenario`; the crossroads (with a stop line only on the side where the story has one), the car, the cyclist or pedestrian and their paths (`Paths.kt`, `Replay.kt`); the car's pillars, mirrors and window line (`Vehicle.kt`, `CarLook.kt`); parked cars, vans and hedges (`Street.kt`); line-of-sight checks from the driver's eye (`Geometry.kt`); the four answers (`Verdict.kt`); the smallest lean (`LeanReveal.kt`); the figures and their sample points (`Figures.kt`); where the dashboard panel may go (`DashPanel.kt`).
- **`app/`**: the PICO app. `HomeStage.kt` (panels and seats), `JunctionScene.kt` (the model), `TablePlacement.kt` (room scan), `StoryPanel.kt`, `SceneEditor.kt` (tap a detail to change it), `RelayClient.kt`, `VoiceRecorder.kt`, `Sounds.kt`.
- **`relay/`**: a small server that holds the API key, so it never ships in the headset app. `POST /story {"story": "..."}` returns the filled form; `POST /transcribe` takes up to 55 seconds of 16 kHz audio and returns text, using Google Cloud Speech-to-Text as the Cloud Run service's own account (no second key). Stories and audio are not stored or logged.
- **Three examples** are saved in the app with their story-reader answers, so they work offline. The first states both speeds (a car at about 25 mph, a bike at about 11 mph). Those speeds were chosen to show the effect: at them the cyclist stays behind the left pillar for 5.4 seconds; at other speeds the pillar can hide them for less time or not at all.

## Run, test, deploy

Needs Java 17 or later (for example `JAVA_HOME=/opt/homebrew/opt/openjdk@21`) and the PICO Spatial SDK tools.

| Task | Command |
|---|---|
| All tests (132) | `./gradlew :core:test :relay:test` |
| App unit tests (5, the table turn) | `./gradlew :app:testDebugUnitTest` |
| Run the relay locally | `./gradlew :relay:run` after `ant auth login`, or with `ANTHROPIC_API_KEY` set. Defaults to `127.0.0.1:8787`; the emulator reaches it at `10.0.2.2`. Optional: `SIGHTLINE_RELAY_TOKEN`, `HOST`, `PORT` |
| Score the story reader | `./gradlew :relay:eval` runs the 27 stories (one follow-up allowed); results go to `local/eval/` |
| Deploy the relay | `relay/deploy.sh PROJECT_ID` builds it and deploys it to Cloud Run (one instance at most), reading the API key and relay token from Secret Manager (`sightline-anthropic-key`, `sightline-relay-token`) |
| Build a release APK | See [docs/RELEASE.md](docs/RELEASE.md). The build stops if signing isn't set up, or if `sightline.relayUrl` is missing, local or not https |
| Film the lean | `scripts/demo-lean.sh` makes the lean the app suggests; `FILM=1` keeps leaning until the whole cyclist is clear |

Point a build at a relay with `sightline.relayUrl` and `sightline.relayToken` in `local.properties` (never committed). The token ships inside the app, so it only keeps out casual traffic; what bounds the cost is the relay's cap of 300 stories a day and 6 a minute per caller (`SIGHTLINE_DAILY_CAP`, `SIGHTLINE_PER_MINUTE`). Over a cap, the relay answers 429 with a plain message.

Debug builds only: `adb shell settings put global sightline_debug STORY:0` sends an example story, `sightline_debug VOICE` reads a recorded clip from `/data/local/tmp/story.pcm` in place of the microphone, `sightline_lean 0.07,0,0` shifts only the computed head position, `sightline_reach 8` widens the table search, and `sightline_fade_ms` slows the seat fade, and `adb shell settings put global sightline_ctl 7:DRIVER` (the number before the colon just has to change each time) presses a button while the app runs: `TABLE`, `DRIVER` or `OTHER` for the seat, `PLAY`, `PAUSE`, `SOUND_ON` or `SOUND_OFF`.

## How it was built with AI

Built with Claude Code: it wrote the Kotlin, ran the emulator and checked its own screenshots, while I decided what to build and what it wasn't allowed to change (the visibility rules, the pillar size, the eye position and the speeds). Every step, with the test counts and the story table at each stage, is in [docs/AI_BUILD_LOG.md](docs/AI_BUILD_LOG.md).

## Privacy and credits

- Stories and audio go to the relay only when you tap **Show me** or **Speak**. The relay passes them to Claude or Speech-to-Text and does not store or log them. The examples never leave the headset.
- Room scan data stays on the headset; the app reads plane positions only to place the model.
- Sounds, the sky picture, the ground textures and research sources: [docs/CREDITS.md](docs/CREDITS.md). The sky and textures are CC0 files from Poly Haven. No 3D models were downloaded: the car, people, vehicles, buildings and trees are built in code.
- No licence has been chosen yet.
