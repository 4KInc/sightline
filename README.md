# Sightline

Describe a near miss at a junction, then sit in both seats and see who could see whom.

Work in progress for the Build with AI - PICO Space Program (PICO Spatial SDK 6.3.4, Kotlin).

## What works so far

- `core/`: plain Kotlin, no headset needed. A four-way stop, one car and one cyclist or
  pedestrian, the car's pillars and window line, and line-of-sight checks from the
  driver's eye. Run `./gradlew :core:test`.
- `app/`: a PICO Stage app. The junction sits on a table in front of you; buttons put you
  in the driver's seat or the cyclist's seat at life size. When the cyclist is hidden,
  a red outline shows where they are through the pillar. In the driver's seat your real
  head position is used as the driver's eyes, so leaning changes what you can see.

## Honesty notes

- The car's shape (pillar position and width, eye height) is an estimate for a generic
  family car, not a measurement of any real model.
- The replay is an illustration built from a description. It is not a record of what
  happened or of who was at fault.

## Story to scene

- `core/StoryForm.kt`: the fixed form the AI fills in from a story (who is telling it, what the car did, where the other party came from, speeds, which parts the story actually stated) and the code that turns it into a `Scenario`. Perspective changes (a cyclist saying "a car from my left") are done in code, not by the model. If the paths would never cross, or the direction is missing, the app asks one question instead of guessing. Guessed parts are marked so the app can show them as estimates.
- `core/src/test/resources/stories.json`: 20 messy test stories with the expected scene, written before any model was run on them.
- `relay/`: a tiny server that holds the API key, so it never ships in the headset app. `POST /story {"story": "..."}` returns the filled form. Stories are not stored or logged.
  - Run: `./gradlew :relay:run` (needs Java 17+, e.g. `JAVA_HOME=/opt/homebrew/opt/openjdk@21`) after `ant auth login` or with `ANTHROPIC_API_KEY` set (optional `SIGHTLINE_RELAY_TOKEN`, `HOST`, `PORT`, default `127.0.0.1:8787`; the emulator reaches it at `10.0.2.2`).
  - Eval: `./gradlew :relay:eval` runs the 20 stories (one follow-up allowed) and prints a score; results go to `local/eval/`.
- Headset: the "What happened?" panel sends the story to the relay (address from `sightline.relayUrl` in `local.properties`, default `http://10.0.2.2:8787` for the emulator), shows the one follow-up question if needed, then rebuilds the replay. Guessed details are listed on the replay panel. Debug builds can send an example story with `adb shell settings put global sightline_debug STORY:0`.
