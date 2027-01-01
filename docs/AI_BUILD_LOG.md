# AI build log

How Sightline (now Both Seats) was built with an AI coding agent (Claude Code, model Claude Opus 5.5). Each entry: what was asked, what the agent did, what failed.

## 2026-12-27: "Fix the reveal, make every story land, then polish"

Asked: an eight-phase brief (reproduce the weak reveal, model stopping, give every story a computed verdict, be honest about guessed speeds, examples that always work, relay and release fixes, film the lean, polish, rename). Rules: the AI never decides visibility, never tune the scene to force a reveal, never assign blame, tests first in `core/` and `relay/`, one commit per phase on `fix/every-story-lands`, no pushes or cloud changes.

### Phase 0: reproduce

Did: added `StoryReportTest`, which replays the expected scene for every supported story in `stories.json` with the app's default speeds and prints the longest and total hidden time and what hid them (report in `core/build/reports/story-report.txt`). Also modelled a car pulling out from rest (front bumper at z = -3.5) for cyclist speeds 12 to 20 km/h and acceleration 1.0 to 2.5 m/s².

Result: matched the brief's numbers exactly. 4.70 s for d01, d08, c12; 0.50 s for p13; 0.15 s for d02, d07, c09, d19, d20; 0 s for the other nine. From rest: 0.00 s in all 16 cases. Every hidden frame was hidden by the cab; none was outside the look range.

### Phase 1: model stopping

Did: tests first (`StopTest`, new cases in `StoryFormTest`), then:
- `car_stop` (STOPPED, ROLLED, NO_STOP, UNKNOWN) in the form, schema, parser, relay prompt, `Scenario.carStop` and a `CAR_STOP` guess chip. UNKNOWN keeps the car moving and is marked as a guess.
- Car motion behind one function, `CarMotion.sAt(secondsBeforeMeeting)`: constant speed, or wait at the stop line (front bumper on its back edge) and pull away at `DEFAULT_SETOFF_ACCEL` = 1.5 m/s² (an estimate, documented) so it reaches the crossing at the meeting moment. Works for straight, left and right with no jumps (tested).
- A rolled car keeps moving at `DEFAULT_CAR_ROLLING_KMH` = 12 km/h unless the story gives a speed.
- `carShortByM` now comes from the car's real position at the meeting moment. "Wait 1 s" shifts the whole timeline, so a stopped car sets off a second later (tested).
- The stop line and a stop sign are drawn only on the driver's approach, and only for STOPPED or ROLLED. The other three stop lines were removed, since stories don't tell us about those approaches.
- Editor: an "At the junction" row; a stopped car shows "Car: set off from a stop" with "pull-away estimated" instead of a speed slider.

Changed an existing test helper: `StoryFormTest.form()` now sends `car_stop: NO_STOP` with `CAR_STOP` stated. Without it every old test would gain a `CAR_STOP` guess, which isn't what those tests are about. No assertion was weakened.

Checked: 52 core tests pass. Seen in the emulator (through a local relay running the new prompt): story 0, "pulling out from the stop sign", came back STOPPED; the editor showed "Stopped, then went" and "Car: set off from a stop", the stop sign stood at the corner, and the replay said the cyclist was in view 6.0 s before meeting, with no lean offered, which matches Phase 0.

### Phase 2: a true answer for every story

Did, tests first (`VerdictTest`, more `StoryFormTest` cases):
- Every cab blocker is tagged (left or right pillar, left or right mirror, car body). Each frame records what hid the other person: the nearest blocker on most blocked sight lines, or "outside the look range". Nothing is guessed from the angle.
- Added the right wing mirror (a mirror image of the left) to the maths and to the model.
- `Verdict` from the longest hidden stretch, with `MIN_HIDDEN_SECONDS` = 0.5: hidden by the car (names the part), hidden by something on the street (names it), behind you, or in view ("In this replay, nothing blocked your view…" plus "The app can't know about glare, distraction or other traffic"). Other causes are listed as "also hidden briefly by".
- Street objects: `street_object` (NONE, PARKED_CAR, PARKED_VAN, HEDGE_OR_WALL) and side in the form, schema, prompt and editor. The placement rule was written before looking at any result: in the corner on the side the story gives, against a kerb (vehicles) or on the corner plot (hedge or wall), clear of both paths for the whole replay (tested for every movement, approach, type and side). Size and spot are always marked as estimates, and a slider moves the object back from the corner. Objects block both people's views.
- The cyclist's seat now says what they "had a clear view of", computed, including street objects and whether the car was within a turn of their head. The fixed "hidden by the pillar" text is replaced by the real cause.
- Each verdict has its own driver's-seat moment: the middle of the car-hidden stretch with a lean only if a lean of 40 cm or less would help; the last hidden frame before they come out from behind a street object; the middle of a behind-you stretch with "look over your shoulder"; or the first visible frame with a yellow glow around them.
- The scene now draws the pillars and mirrors as the exact flat panels the maths uses (the old pillar was a 12 cm square beam that could look wider than the maths' 12 cm strip).

Failed and fixed: entering a seat from a coroutine used a stale copy of the replay and paused at the previous scene's moment. Seat changes now read the current replay.

Checked: 67 core tests pass. Seen in the emulator with debug-loaded forms: the pillar case (table headline "The left windscreen pillar hid the cyclist from you for 4.7 s", driver's seat paused at 0% "hidden by the left windscreen pillar"); a parked van on the right (headline "A parked van hid the cyclist from you for 1.2 s, and hid you from them", driver's seat paused at 0% "hidden by a parked van", cyclist's seat "had a clear view of your car for 4.3 of the last 5.7 seconds. A parked van hid it the rest of the time"); in view (paused at the first visible frame). Not seen in the emulator: the behind-you moment (no test story produces it; unit tested only). Problem left for Phase 7: in a seat, the control panel can cover someone approaching from the right.

### Phase 3: guessed speeds

Did, tests first (`SweepTest`):
- `sweepVerdicts` replays the scene at each guessed value and 25% either side (9 combinations if both speeds were guessed, 3 if one was). For a stopped car it sweeps how hard the car pulls away, not its speed. If every speed was stated, there is no sweep.
- The replay itself always uses the documented defaults, never the most dramatic combination.
- The table panel shows the result under the headline. If the verdict changes across combinations, it says so at the same size: "Speeds were guessed, and they matter: the left windscreen pillar hid them in 4 of 9 likely speed combinations." It's worked out off the UI thread.
- The 20 test stories keep their wording, follow-ups and earlier expectations (checked by a script). I added hand-written `car_stop` and `street_object` expectations so the report builds the same scene the app would. These were written from the story text before running anything.

Seen in the emulator: the pillar case shows the 4 of 9 line under the headline.

After table (the scene the app builds from each expected form, default speeds unless stated):

```
id   scene                                          stop     longest  verdict                         sweep
d01  STRAIGHT CYCLIST FROM_LEFT                     STOPPED   0.00 s  in view                         9 of 9 same
d02  LEFT CYCLIST ONCOMING                          NO_STOP   0.15 s  in view                         9 of 9 same
d03  RIGHT CYCLIST SAME_DIRECTION                   NO_STOP   0.00 s  in view                         7 of 9 same (IN_VIEW 7, BEHIND_YOU 2)
d04  STRAIGHT CYCLIST FROM_RIGHT +PARKED_VAN        NO_STOP   1.20 s  hidden by street: PARKED_VAN    9 of 9 same
d05  STRAIGHT PEDESTRIAN FROM_LEFT                  ROLLED    4.20 s  hidden by car: LEFT_PILLAR      4 of 9 same (HIDDEN_BY_CAR 4, IN_VIEW 5)
d06  STRAIGHT CYCLIST FROM_RIGHT                    STOPPED   0.65 s  hidden by car: RIGHT_PILLAR     7 of 9 same (HIDDEN_BY_CAR 7, IN_VIEW 2)
d07  LEFT CYCLIST ONCOMING                          NO_STOP   0.15 s  in view                         9 of 9 same
d08  STRAIGHT CYCLIST FROM_LEFT                     NO_STOP   4.70 s  hidden by car: LEFT_PILLAR      4 of 9 same (HIDDEN_BY_CAR 4, IN_VIEW 5)
c09  LEFT CYCLIST ONCOMING                          NO_STOP   0.15 s  in view                         9 of 9 same
c10  RIGHT CYCLIST SAME_DIRECTION                   NO_STOP   0.00 s  in view                         7 of 9 same (IN_VIEW 7, BEHIND_YOU 2)
c11  STRAIGHT CYCLIST FROM_RIGHT                    STOPPED   0.65 s  hidden by car: RIGHT_PILLAR     7 of 9 same (HIDDEN_BY_CAR 7, IN_VIEW 2)
c12  STRAIGHT CYCLIST FROM_LEFT                     NO_STOP   4.70 s  hidden by car: LEFT_PILLAR      4 of 9 same (HIDDEN_BY_CAR 4, IN_VIEW 5)
p13  LEFT PEDESTRIAN ONCOMING                       NO_STOP   0.50 s  hidden by car: LEFT_PILLAR      5 of 9 same (HIDDEN_BY_CAR 5, IN_VIEW 4)
p14  STRAIGHT PEDESTRIAN FROM_LEFT                  NO_STOP   0.00 s  in view                         9 of 9 same
d17  STRAIGHT CYCLIST FROM_RIGHT                    NO_STOP   0.00 s  in view                         speeds stated
d18  RIGHT CYCLIST FROM_LEFT                        STOPPED   0.00 s  in view                         9 of 9 same
d19  LEFT CYCLIST ONCOMING                          NO_STOP   0.15 s  in view                         9 of 9 same
d20  LEFT CYCLIST ONCOMING                          NO_STOP   0.15 s  in view                         9 of 9 same
```

What changed from Phase 0: stopped cars now set off from the stop line (d01 and d18 go from hidden or near-hidden to in view; d06 and c11 now get 0.65 s behind the right pillar as the car pulls away). d04's parked van hides the cyclist for 1.2 s, and hid the car from them. d05 "rolled" now drives at the rolling estimate and the pedestrian is behind the left pillar for 4.2 s. Several verdicts depend on the guessed speeds, and the app now says so instead of presenting one answer as certain.

### Phase 4: three examples, each a different verdict

Did, tests first (`ExamplesTest` checks the bundled forms give three different verdicts):
- Three examples, with stories written to match the brief: a cyclist from the left at a crossroads (left windscreen pillar, 4.7 s), a cyclist from the right behind a van parked on the corner (the van, 1.2 s, and it hid the car from them), and a man on foot crossing from the left (in view for 5.7 of 5.7 s). Each got the expected verdict on the first try, so no story was changed.
- The forms in `app/src/main/assets/examples.json` are real story-reader responses, saved from the local relay on 2026-12-27, not hand-written. They're used only when the example text is sent unedited; edited text goes to the relay. Verdicts are always worked out on the headset.
- One tap per example on the first screen ("Bike from the left", "Bike behind a van", "Walker from the left"). These replace the old Example button that only filled in the text.
- When the relay can't be reached, the app now shows a plain message with no address: "Sightline can't reach its story reader right now. Check the headset's internet connection and try again, or tap one of the examples: they work offline."
- Moved the "Estimated from your description…" notice to just under the title. In the walker example the panel overflowed and cut it off the bottom.

Seen in the emulator with airplane mode on: all three examples built their scenes offline, and the edited story showed the plain error. The full flow for each example is in `docs/screenshots/` (table, driver's-seat moment, and the cyclist's seat for the van).

Problem left for Phase 7: in the table view the lower "change one thing" box is still clipped at the bottom of the panel.

### Phase 5: relay and release

- **Rate limiting by caller:** the relay used the first X-Forwarded-For entry, which any client can set. It now counts from the right (`callerFrom`, 6 tests in `CallerTest`, written alongside the change). Google's load balancer docs say it appends `CLIENT_IP,LOAD_BALANCER_IP` after whatever the client sent. I couldn't find a Cloud Run page that states the format for a service reached directly, so the number of trusted entries from the right is a setting, `SIGHTLINE_TRUSTED_PROXY_HOPS`. The default is 1 (Cloud Run reached directly); set it to 2 behind an external load balancer. Not checked against live Cloud Run headers.
- **Release build:** stops with a clear message if `sightline.relayUrl` is missing, points at 10.0.2.2, localhost or 127.x, or isn't https. I ran all four cases and each one stopped. The hosted address built an unsigned APK.
- **Signing:** read from `sightline.signing.*` in the untracked local.properties. No key was created. Documented in `docs/RELEASE.md`.
- **Test stories:** added n21-n27 (stopped, rolled, no stop, parked van, hedge, parked cars, stopped then left) with expected answers. They were committed on their own before any model run. The story-count test goes from 20 to 27 for that reason.
- **Eval:** now also grades `car_stop`, `street_object` and its side, counted separately so the scene score stays comparable. The real run scored 25 of 27 overall, 27 of 27 on the scene, and 23 of 25 on stop and object. The two misses are in `docs/EVAL.md`; expectations weren't changed after the run.

### Phase 6: filming the lean

`pico-cli camera move` moves the emulator's head pose, and the app reads it as a real lean. To check, I paused the first example at the pillar moment and moved the head. Moving forward 25 cm and left 15 cm registered a lean but put the pillar back in the way. Moving 8 cm toward the middle of the car showed "There they are. You leaned 5 cm." with 75% of the cyclist in view. `scripts/demo-lean.sh` repeats this and saves `docs/screenshots/lean-before.png` and `lean-after.png`.

Not explained: the camera was told 8 cm and the app reports 5 cm. My guess is that the app measures from where the head was when the seat was entered, and the emulator pose had already drifted, but I didn't check this. Not tried on a real headset.

### Phase 7: polish (partly done)

Done and seen in the emulator:
- **Panels:** the table panel no longer cuts off its last rows. The SDK attachment seems to cap the height, so I tightened the spacing, dropped the live "You can see N%" line at the table (the headline already says what was hidden; the line stays in the driver's seat), and merged the change-one-thing hint into one line. All three examples now fit.
- **First run:** the three one-tap examples are on the first screen (Phase 4), and the starting scene's title no longer says "four-way stop" for a scene with no stop.
- **The reveal:** the pillars and mirrors are drawn as the exact panels the maths uses, and the in-view moment highlights the person (Phase 2).

Not done, with reasons:
- **Sound and better 3D models:** both need outside files (sound effects, car and bike models). I didn't download any without asking, so there's no `docs/CREDITS.md` yet. A decision for the user.
- **Lit materials:** the scene still uses unlit materials. I didn't check the SDK's lit material API against the current scene, so I'd rather not change every material without a way to compare.
- **Comfort:** no change beyond the existing fade when entering a seat.
- **Frame time:** not measured. `dumpsys gfxinfo` reports 0 frames for this app because the spatial renderer runs outside Android's normal UI pipeline, and I have no "before" number.
- **In-seat panel position:** in the driver's seat the control panel sits on the right and can cover someone approaching from the right (seen in the van example). Not moved yet.

### Phase 8: shown as "Both Seats"

- The app name and every user-visible "Sightline" now read "Both Seats". The package, app ID, modules, `X-Sightline-Token` header, theme, log tags, secret names and the Cloud Run service are unchanged.
- Deleted two template leftovers after checking nothing used them: `assets/box.usdz` and the `hello` string. The 3D icon images look like leftovers but the manifest uses them for the launcher icon, so they stay.
- README: new title, a "What it tells you" section covering the four answers, the examples and links to the eval, release and build-log docs.
- No license added: that's for the user to decide.

Checked: core 76 tests and relay 10 tests pass, the debug app builds, and the renamed text shows in the emulator.

## Follow-up (asked after the eight phases)

### 1. Main example states both speeds

- The first example now says "at about 25 mph" and "a cyclist doing about 11 mph". The bundled form is a new real story-reader response to that text (local relay, 2026-12-27): `car_speed_kmh` 40.2, `other_speed_kmh` 17.7, both in `stated`. Nothing is guessed, so there's no speed sweep.
- Verdict worked out from that form: the left windscreen pillar hid the cyclist for 5.0 s (visible for 0.65 of the last 5.65 s). New test `firstStatesBothSpeedsSoThereIsNoSweep`.
- The README says the example speeds were chosen to show the effect.
- Seen in the emulator: the headline with no sweep line, and the speeds shown as stated, not as guesses (`docs/screenshots/ex0-table.png`, `ex0-driver.png`).

### 2. Where the rolled-stop speed comes from

- The old default (`DEFAULT_CAR_ROLLING_KMH` = 12 km/h) was set in Phase 1, before verdicts existed, but no source was behind it; the code just called it an estimate.
- Replaced, without looking at verdicts first, with 1.38 m/s (4.97 km/h): the median speed at the stop sign of the "rolling stop" group (957 of 2,909 vehicles at five Montreal stop-controlled intersections) in Wen, Fu, Fu, Keung and Zhong, "Driver Behavior Classification at Stop-Controlled Intersections Using Video-Based Trajectory Data", *Sustainability* 13(3), 1404 (2021), Table 4, doi:10.3390/su13031404. The figure was checked against the article's own table.
- What changed, accepted as is: d05 (rolled through the stop, walker from the left) went from "left pillar, 4.20 s, 4 of 9 the same" to "in view, 8 of 9 the same". n22 stays in view. No other story changed.
- Limitation: the replay holds a rolled car at that speed through the crossing, while real drivers speed up again after the line.

### 3. Lean text

- New wording: "They appeared after you leaned N cm." (or, once they're out of view again, the same line plus "Lean again to look.").
- N is saved on the first paused frame where the other person goes from hidden (under 25% visible) to in view while the lean is at least 2 cm. It doesn't change if the user keeps leaning, or loses them and finds them again. It is cleared on replay, scrubbing, Play, or a change. This rule now lives in `core/LeanReveal.kt`, with tests in `LeanRevealTest` (core tests 77 -> 81).
- That explains the Phase 6 gap: `pico-cli camera move` glides the head, so the cyclist appeared partway through the 8 cm move, and the app reported the lean at that moment.
- Seen in the emulator with the new example speeds: after "move right 8 centimeters", the panel read "They appeared after you leaned 7 cm." with 41% of the cyclist visible.

### 4. Driver's-seat panels never cover the other person

- New `core/SeatPanels.kt`. It works out the other person's bearing from the driver's eye on every frame, widened by their size (1 m reach) plus a 4° margin. It then puts both panels side by side, about 25° wide each, on whichever side is clear on every frame, at the angle closest to straight ahead (at least 15°). The app places them from where the user sat down, and again whenever the replay changes in the seat. At the table they go back to where they were.
- Tests in `SeatPanelsTest` cover from the left, from the right, oncoming (car turning left), walkers, and every car movement with every crossing approach. Each checks that no panel overlaps the person on any frame (core tests 81 -> 86).
- Seen in the emulator at the driver's-seat moment (`docs/screenshots/seat-panels-*.png`):
  - from the left: panels at 15° and 45° right, cyclist's outline behind the left pillar clear
  - from the right: panels at 15° and 45° left, cyclist visible on the right
  - oncoming: panels at 43° and 73° left, cyclist ahead visible
- The panel width (0.62 m for 520 dp) is estimated from screenshots, not read from the SDK. Later frames weren't screenshotted, since entering the seat always jumps to the moment. The unit tests cover every frame. The cyclist's-seat panels are unchanged. The lean screenshots were retaken with the panels moved.

### 5. Frame time

- Debug builds now record the gap between `withFrameNanos` calls per view (not while the seat change fades) and log the median and 95th percentile under the `SightlineFrames` tag every 5 seconds. The maths is in `core/FrameGaps.kt`, with tests in `FrameGapsTest` (core tests 86 -> 88).
- Measured on the PICO emulator on a Mac, first example, a fresh launch per view, last log line after 45 s:

| View | Frames | Median | 95th percentile |
|---|---|---|---|
| Table | 2,305 | 16.67 ms | 16.67 ms |
| Driver's seat | 2,173 | 16.67 ms | 16.67 ms |
| Cyclist's seat | 2,172 | 16.67 ms | 16.67 ms |

- What this shows: the per-frame work (moving the scene, sight-line checks) keeps up with the emulator's 60 frames a second in every view. It is not headset render time, and the emulator caps at 60 Hz, so it can't show headroom. It hasn't been measured on a headset.

### 6. Polish

**6a. Car interior.** The drawn car was one box up to the window line along its whole length. A new ray test showed that this box hid close, low things the maths counts as visible, because the maths has no bonnet. New `core/CarLook.kt` describes the drawn car as boxes:
- door skins and the rear of the car
- a headliner on the maths roof
- inside the cab, all below the window line: seats and floor, a dashboard, door cards, and a steering wheel whose top is 3 cm under the window line
- a bonnet that slopes down under the line from the driver's eye (plus 5 cm, for sitting up) over the dashboard edge
- headlights and wheels

`CarLookTest` fires rays from the driver's eye and from five eyes moved 5 cm (about 61,000 rays) out to 95° each side. It checks that nothing the drawn car hides is visible to the maths. The old single box fails this test; the new car passes. Pillars and mirrors are still drawn from the exact maths quads. The rear pillars are only drawn, not counted, and sit behind the driver, outside what the answers look at. Core tests 88 -> 91. Before and after: `docs/screenshots/polish-1-interior-*.png`.

**6b. Sounds and mute.** A soft whoosh when moving between the table and a seat, and a gentle two-note chime the first time a lean shows them. Both are made from scratch by `scripts/make_sounds.py` (no downloads), and listed in `docs/CREDITS.md`. A "Sound on / Sound off" button sits next to Play and Replay in every view, and the setting is remembered.
- Checked in the emulator's audio log: the 0.45 s whoosh (19,845 samples) played at both seat changes, and the 0.9 s chime (39,690 samples) played when the lean revealed the cyclist.
- With the setting saved as off, the button read "Sound off" and no whoosh played. The button itself wasn't tapped in the emulator (the command line can't tap 3D panels). Before and after: `docs/screenshots/polish-2-sound-*.png`.

**6c. Cyclist and walker.**
- The cyclist now has a red diamond-frame bike with spoked wheels, handlebars and a saddle. The rider leans to the bars, with arms, legs on the pedals, a face and a white helmet.
- The walker is mid-stride with swinging arms, shoes, a face and hair. Both keep the orange jacket.
- Everything stays within the space the visibility maths samples: up to about 1.75 m (the top sample is 1.70 m) and within the bike's 1.75 m length. The red see-through copy shown through the pillar uses the same shapes.
- New debug-only view `sightline_debug CLOSE:n:t` stands you 3.2 m to the side of the cyclist or walker at life size, for screenshots.
- Before and after (cyclist, then walker): `docs/screenshots/polish-3-figures-*.png`.

**6d. Street and surroundings.** New `core/StreetLook.kt` lays out the street:
- **Near the junction** (the 80 m square the table shows): dashed centre lines, edge lines, kerbs and pavements along every road, and grass on the corners out to 15 m. All of it is 0.15 m tall or lower.
- **In the seats only:** the roads run on to 175 m with pavements and grass, buildings line the far ends of both roads, and trees stand out in the grass.

The maths knows only the street objects in the story, so the drawn street must never block a sight line. `StreetLookTest` enforces that in two ways:
- Nothing near is taller than 0.3 m. The lowest point the maths samples is 0.35 m up, so nothing that low can block a sight line.
- Anything taller sits where |x| + |z| is more than 160 m. The test works out the furthest any car or road user gets, across every movement, approach, kind, stop and speed limit (154.5 m), and checks there's room to spare.

It also checks that nothing but road and lines sits on the road, and that the table model stays inside 40 m. The old solid centre lines and 6 m corner blocks are gone. Core tests 91 -> 95.

- **Not counted by the maths:** the stop-sign post (6 cm wide, 2.1 m tall) on the driver's corner, from Phase 1. It is drawn but not counted.
- **Seen in the emulator:** the table, the driver's seat and the cyclist's seat, before and after (`docs/screenshots/polish-4-street-*.png`). At first the corner grass filled the whole 80 m square at the table and covered the room, so the table now shows only 15 m of it.


### 7. Story table now

Every test story, run through the current code (`StoryReportTest`, written to `core/build/reports/story-report.txt`). The only change since the Phase 3 table is d05, from item 2. The bundled examples, worked out from their saved forms: bike from the left, left pillar 5.0 s (speeds stated, so no sweep); bike behind a van, the van 1.2 s; walker from the left, in view for 5.65 of 5.65 s.

| Story | Scene | Stop | Verdict | Longest hidden | Speed sweep | Changed since Phase 3 |
|---|---|---|---|---|---|---|
| d01 | straight cyclist from left | stopped | in view | 0.00 s | 9 of 9 same |  |
| d02 | left cyclist oncoming | no stop | in view | 0.15 s | 9 of 9 same |  |
| d03 | right cyclist same direction | no stop | in view | 0.00 s | 7 of 9 same (in view 7, behind you 2) |  |
| d04 | straight cyclist from right + parked van | no stop | street: parked van | 1.20 s | 9 of 9 same |  |
| d05 | straight pedestrian from left | rolled | in view | 0.15 s | 8 of 9 same (in view 8, hidden by car 1) | was left pillar 4.20 s (4 of 9); rolled-stop speed now from a published source |
| d06 | straight cyclist from right | stopped | car: right pillar | 0.65 s | 7 of 9 same (hidden by car 7, in view 2) |  |
| d07 | left cyclist oncoming | no stop | in view | 0.15 s | 9 of 9 same |  |
| d08 | straight cyclist from left | no stop | car: left pillar | 4.70 s | 4 of 9 same (hidden by car 4, in view 5) |  |
| c09 | left cyclist oncoming | no stop | in view | 0.15 s | 9 of 9 same |  |
| c10 | right cyclist same direction | no stop | in view | 0.00 s | 7 of 9 same (in view 7, behind you 2) |  |
| c11 | straight cyclist from right | stopped | car: right pillar | 0.65 s | 7 of 9 same (hidden by car 7, in view 2) |  |
| c12 | straight cyclist from left | no stop | car: left pillar | 4.70 s | 4 of 9 same (hidden by car 4, in view 5) |  |
| p13 | left pedestrian oncoming | no stop | car: left pillar | 0.50 s | 5 of 9 same (hidden by car 5, in view 4) |  |
| p14 | straight pedestrian from left | no stop | in view | 0.00 s | 9 of 9 same |  |
| d17 | straight cyclist from right | no stop | in view | 0.00 s | speeds stated |  |
| d18 | right cyclist from left | stopped | in view | 0.00 s | 9 of 9 same |  |
| d19 | left cyclist oncoming | no stop | in view | 0.15 s | 9 of 9 same |  |
| d20 | left cyclist oncoming | no stop | in view | 0.15 s | 9 of 9 same |  |
| n21 | straight cyclist from right | stopped | car: right pillar | 0.65 s | 7 of 9 same (hidden by car 7, in view 2) |  |
| n22 | straight cyclist from left | rolled | in view | 0.00 s | 9 of 9 same |  |
| n23 | straight pedestrian from right | no stop | in view | 0.00 s | 9 of 9 same |  |
| n24 | straight cyclist from left + parked van | no stop | car: left pillar | 4.95 s | 6 of 9 same (hidden by car 6, hidden by street 3) |  |
| n25 | right cyclist from left + hedge or wall | no stop | street: hedge or wall | 1.40 s | 6 of 9 same (hidden by street 6, hidden by car 3) |  |
| n26 | straight pedestrian from right + parked car | no stop | in view | 0.00 s | 9 of 9 same |  |
| n27 | left cyclist oncoming | stopped | in view | 0.00 s | 9 of 9 same |  |

Tests now: core 95, relay 10, all passing. The debug app builds.

## Second follow-up

1. **No sight line in the driver's seat.** From the driver's eye, any piece of the line points straight at the other person, so it is hidden there instead of shortened. The red outline for a hidden person stays.
2. **Later pauses.** For hidden-by-car the pause is now the latest hidden frame with 0.5 s of hiding still to come; when nothing hid them, it's about 2 s before meeting, if they're visible then. No verdict or hidden time changed in any story. The lean offered at the pause changed with it (the story report's PAUSE section lists each one).
   - Found while checking: the driver's seat showed the frame before the pause, because a frame's own time (a sum of 0.05 s steps) turned into the previous frame number. Fixed in its own commit with `Replay.indexAt`. This is also why the in-view highlight hadn't been showing.
3. **demo-lean.sh makes the lean the app suggests.** Debug builds log the hint, and the script moves the head that way and that far. Then it moves another 3.2 cm for the after shot, because emulator screenshots are the left eye's view.
4. **Guessed stop.** When whether the car stopped was guessed, the app replays with the car stopping. If the answer differs, it says so under the headline. 5 of the 14 guessed-stop test stories differ.
5. **Driver's seat reads as a street.** The story and details panel is hidden there. Grass and sky walls at 250 m close off the view, outside the street and beyond every sight line.
6. **README** brought up to date.

Tests now: core 109, relay 10, all passing.

### Screenshots retaken, and what each shows

Each was opened and checked: wherever the text says the person is visible, can you see them?

| Screenshot | Text says | Seen |
|---|---|---|
| ex0-table | left pillar hid the cyclist for 5.0 s | the cyclist on the junction model, next to the car |
| ex0-driver, seat-panels-left, polish-1-interior-after | 0% visible, hidden by the left pillar | red outline behind the left pillar; the panel on the right, clear of them |
| ex1-table | the van hid the cyclist for 1.2 s | the van on the corner and the cyclist beside it |
| ex1-driver, seat-panels-right | hidden by a parked van | red outline over the van on the right; the panel on the left (partly behind the left pillar) |
| ex1-cyclist | the cyclist had a clear view of the car for 4.3 of 5.7 s | the car in plain view |
| ex2-table | in view for 5.7 of 5.7 s | the walker on the model, ahead of the car |
| ex2-driver | 100% visible, highlighted | the walker on the road with the yellow highlight |
| seat-panels-oncoming | 100% visible, highlighted | the cyclist ahead with the highlight; the panel on the right |
| lean-before | 0% visible | red outline behind the left pillar |
| lean-after | "They appeared after you leaned 4 cm.", 41% visible | **No part of the cyclist is on screen.** The points the app counts as seen at this lean are at the front end of the bike, 0.85 to 1.7 m up: open air in front of the drawn rider. Not fixed: it needs a change to the visibility sample points. |
| p4-firstopen | the default replay, left pillar for 4.7 s | the cyclist on the model |
| p4-offline-edited | the plain "can't reach its story reader" message | (no visibility claim) |
| polish-2-sound-after / muted | "Sound on" / "Sound off", 0% visible | the panel only (no visibility claim beyond hidden) |
| polish-3-figures-after | close-ups | the cyclist and the walker in full |
| polish-4-street-* (after halves) | as above for ex0-table, ex2-driver, ex1-cyclist | as above |

The "before" halves and images of polish 1 to 4 are kept as they were, since they show the earlier code.

## Third follow-up: the sample points sit on the drawn figure

The maths used to aim at a grid: on a cyclist, three points along the bike at four heights; on a walker, four heights on its centre line. Some of those were empty air: in front of the rider, behind the rear wheel, between the walker's legs. So the panel could say a quarter of the cyclist was visible when none of the drawn cyclist was on screen. This was fixed as a bug, not tuned. The new points were committed before any story was rerun and haven't been adjusted since.

- **Points:** the figures' shapes are defined once in `core/Figures.kt` and the app draws exactly those pieces. Cyclist, 12 points: front and rear wheel, knee, pedal foot, hips, mid-torso, shoulders, both hands, both forearms, helmet. Walker, 8 points: both shins, hips, mid-torso, shoulders, both hands, head. `FiguresTest` checks every point is inside a drawn piece.
- **Lean hints and "They appeared":** these now need a quarter of the points AND at least one of helmet or head, shoulders, or mid-torso. Verdicts still use the 25% rule alone.

### What changed when the stories were rerun

All results accepted as they came out.

| Story | Before | Now |
|---|---|---|
| **p13** left turn, walker oncoming | hidden by car: left pillar, 0.50 s | **in view** (lost for 0.45 s, under the 0.5 s minimum); sweep 5 of 9 same (hidden by car 4, in view 5) |
| **n26** straight, walker from right + parked car | in view, 0.00 s | **hidden by street: parked car, 3.15 s**; sweep 9 of 9 same |
| d01 (as told, constant speed) | left pillar 4.70 s | 5.15 s |
| d02, d07, c09, d19, d20 | in view, 0.15 s; sweep 9 of 9 | in view, 0.25 s; sweep 7 of 9 (in view 7, hidden by car 2) |
| d04 | parked van 1.20 s | 1.40 s; pause 4.80 s (was 4.75 s) |
| d05 | in view, 0.15 s | in view, 0.00 s |
| d06, c11, n21 | right pillar 0.65 s; sweep 7 of 9; lean 4 cm back | right pillar 0.80 s; sweep 9 of 9; pause 2.95 s (was 2.80 s); **lean 10 cm back** |
| d08, c12 | left pillar 4.70 s; sweep 4 of 9 hidden; pause 4.15 s | left pillar 5.15 s; sweep 5 of 9 hidden; pause 4.60 s; lean still 3 cm toward the middle |
| n24 | left pillar 4.95 s; pause 4.40 s | 5.15 s; pause 4.60 s; still no lean offered |
| **n25** right turn, cyclist from left + hedge | hedge 1.40 s; sweep 6 of 9 (street 6, car 3); pause 4.25 s | hedge **1.65 s**; sweep 7 of 9 (street 7, car 2); pause 4.30 s; still no lean offered |
| n27 | in view; sweep 9 of 9 | in view; sweep 8 of 9 (in view 8, hidden by car 1) |
| p13 stop check | same answer if stopped | differs: if stopped, left pillar 1.15 s |
| n24 stop check | if stopped, van 4.40 s | van 4.45 s |
| n26 stop check | differs: parked car 2.05 s | same answer (it's now hidden as told) |

Unchanged: d03, c10, p14, d17, d18, n22, n23 (verdicts and sweeps).

The bundled examples: bike from the left, left pillar **5.35 s** (was 5.0 s), lean **5 cm** toward the middle (was 4 cm); "Change one thing", in view before meeting: as told 0.65 s, lean 1.3 s, wait 1 s 3.45 s, car 11.2 m back (were 1.0, 1.6, 3.8, 11). Bike behind a van: the van **1.4 s** (was 1.2 s). Walker: in view 5.65 of 5.65 s (unchanged).

### Story table now

| Story | Scene | Stop | Verdict | Longest hidden | Speed sweep |
|---|---|---|---|---|---|
| d01 | straight cyclist from left | stopped | in view | 0.00 s | 9 of 9 same |
| d02 | left cyclist oncoming | no stop | in view | 0.25 s | 7 of 9 same (in view 7, hidden by car 2) |
| d03 | right cyclist same direction | no stop | in view | 0.00 s | 7 of 9 same (in view 7, behind you 2) |
| d04 | straight cyclist from right + parked van | no stop | street: parked van | 1.40 s | 9 of 9 same |
| d05 | straight pedestrian from left | rolled | in view | 0.00 s | 8 of 9 same (in view 8, hidden by car 1) |
| d06 | straight cyclist from right | stopped | car: right pillar | 0.80 s | 9 of 9 same |
| d07 | left cyclist oncoming | no stop | in view | 0.25 s | 7 of 9 same (in view 7, hidden by car 2) |
| d08 | straight cyclist from left | no stop | car: left pillar | 5.15 s | 5 of 9 same (hidden by car 5, in view 4) |
| c09 | left cyclist oncoming | no stop | in view | 0.25 s | 7 of 9 same (in view 7, hidden by car 2) |
| c10 | right cyclist same direction | no stop | in view | 0.00 s | 7 of 9 same (in view 7, behind you 2) |
| c11 | straight cyclist from right | stopped | car: right pillar | 0.80 s | 9 of 9 same |
| c12 | straight cyclist from left | no stop | car: left pillar | 5.15 s | 5 of 9 same (hidden by car 5, in view 4) |
| p13 | left pedestrian oncoming | no stop | in view | 0.45 s | 5 of 9 same (hidden by car 4, in view 5) |
| p14 | straight pedestrian from left | no stop | in view | 0.00 s | 9 of 9 same |
| d17 | straight cyclist from right | no stop | in view | 0.00 s | speeds stated |
| d18 | right cyclist from left | stopped | in view | 0.00 s | 9 of 9 same |
| d19 | left cyclist oncoming | no stop | in view | 0.25 s | 7 of 9 same (in view 7, hidden by car 2) |
| d20 | left cyclist oncoming | no stop | in view | 0.25 s | 7 of 9 same (in view 7, hidden by car 2) |
| n21 | straight cyclist from right | stopped | car: right pillar | 0.80 s | 9 of 9 same |
| n22 | straight cyclist from left | rolled | in view | 0.00 s | 9 of 9 same |
| n23 | straight pedestrian from right | no stop | in view | 0.00 s | 9 of 9 same |
| n24 | straight cyclist from left + parked van | no stop | car: left pillar | 5.15 s | 6 of 9 same (hidden by car 6, hidden by street 3) |
| n25 | right cyclist from left + hedge or wall | no stop | street: hedge or wall | 1.65 s | 7 of 9 same (hidden by street 7, hidden by car 2) |
| n26 | straight pedestrian from right + parked car | no stop | street: parked car | 3.15 s | 9 of 9 same |
| n27 | left cyclist oncoming | stopped | in view | 0.00 s | 8 of 9 same (in view 8, hidden by car 1) |

Tests: three tests that pinned exact numbers were updated to the new ones (pillar case 4.70 -> 5.15 s; leaning 15 cm forward now leaves 0.9 s hidden instead of none; p13 now 0.45 s and in view, and the "exactly 0.5 s counts as hidden" rule is now checked on a made-up ten-frame blink).

### The rest of the third follow-up

5. **Own body hidden in the other seat.** In the cyclist's or walker's seat the camera is inside their head, so their own body isn't drawn ([`ex1-cyclist.png`](screenshots/ex1-cyclist.png), [`ex2-walker.png`](screenshots/ex2-walker.png)).
6. **Table view.** It shows the middle 40 m instead of 80 m, about 1.7 times bigger on the same footprint, and the default floating spot is a little further back so all of it is in view. Anyone further out is hidden at the table and appears when they enter (fast cars start up to about 65 m back). See [`ex0-table.png`](screenshots/ex0-table.png), [`ex1-table.png`](screenshots/ex1-table.png), [`ex2-table.png`](screenshots/ex2-table.png).
7. **Pillars joined to the car.** A dark frame now runs along the roof's front edge and sides, the bottom of the windscreen and the tops of the doors. The roof pieces lie in the maths roof, and the lower ones sit just under the window line, so the ray test (`CarLookTest`) still passes. The pillars themselves are unchanged. Before and after, looking up at the left pillar: [`pillar-frame-before-after.png`](screenshots/pillar-frame-before-after.png).
8. **Van example panel.** The driver's-seat panel must now also clear both pillars as seen from the driver's eye. In the van example it moved from partly behind the left pillar to about 60 degrees left, clear of the pillar and the cyclist ([`seat-panels-right.png`](screenshots/seat-panels-right.png), head turned 45 degrees left). Straight ahead now shows just the street ([`ex1-driver.png`](screenshots/ex1-driver.png)).
9. **Lean shots retaken** with `scripts/demo-lean.sh`. The app suggests 5 cm toward the middle. In [`lean-after.png`](screenshots/lean-after.png) the cyclist's helmet, face, arm, hand and front wheel are on screen past the pillar, and the panel says "They appeared after you leaned 5 cm." and "You can see 75% of the cyclist" (at the final 8.2 cm, which includes the 3.2 cm the script adds for the left-eye screenshot). In [`lean-before.png`](screenshots/lean-before.png) the red outline is behind the pillar at 0%.

Other screenshots refreshed for the changes above: `ex0-driver`, `ex2-driver` (walker visible, highlighted), `seat-panels-left`. The `polish-*` images are kept as they were.

Tests now: core 119, relay 10, all passing.

## Two last fixes

1. **Driver's-seat panel over the dashboard.** The control panel now sits low over the dashboard, 0.42 m from the eye, in front of the steering wheel and a little right of straight ahead, tilted to face the driver, the same for every story (`core/DashPanel.kt`). Its top edge is 0.15 m below the eye, under the line of sight over the dashboard. `DashPanelTest` checks, from seven eye positions (usual, 5 cm up, down, forward, either side, and 8 cm toward the middle), that every ray through the panel (with its edges pushed out by a quarter in case it's bigger) ends on the car, so the panel can only cover what the car already hides. It also checks that nothing drawn in the car sits between the eye and the panel, and that it's within 20 degrees right and 10 to 35 degrees down. This replaces the pillar-avoiding placement from the last round, so `SeatPanels` and its test were removed. Retaken: [`ex0-driver`](screenshots/ex0-driver.png), [`ex1-driver`](screenshots/ex1-driver.png), [`ex2-driver`](screenshots/ex2-driver.png). The `seat-panels-*` images above are kept as history.
2. **Filming option for the lean.** `FILM=1 scripts/demo-lean.sh` makes the suggested lean as before (lean-before, lean-after), then keeps moving the head the same way 1 cm every 1.5 s. Debug builds now also log the share in view from the middle of the head (`SightlineLean live PCT LEAN`); once it reaches 100% the script moves 3.2 cm more for the screenshot eye plus a 2 cm margin and saves [`lean-film.png`](screenshots/lean-film.png). First example, seen in the emulator: 5 cm suggested; the share went 83, 83, 91, 91, 91, 100% over six more 1 cm steps; 19 cm of head movement in all. In lean-film the whole cyclist (helmet, jacket, both arms, legs, both wheels, frame) is clear of the left pillar, and the panel says "They appeared after you leaned 5 cm." and "You can see 100% of the cyclist". The app's numbers and text are unchanged; the new log line is debug-only.

Tests now: core 116, relay 10, all passing. The new `DashPanelTest` (4 tests) replaced `SeatPanelsTest` (7 tests), which checked the earlier panel placement that nothing uses any more.

## Wing mirrors

The wing mirrors were drawn as 6 cm deep black boxes on the maths panels. In `ex0-driver` the left one, just left of the cyclist, looked like a parked car (and an earlier description of that screenshot wrongly called it one). Each mirror is now a pale glass face (inset 1.8 cm) inside a thin dark edge (a 5 mm housing behind the panel, inset 8 mm), both from `CabGeometry.mirrorBoxes()`. The maths outline is unchanged. The existing ray test passes, and a new one, `mirrorPiecesStayInsideTheMathsOutline`, checks about 63,000 points on every face of the mirror pieces from six eye positions: every line through them is already blocked by the maths. The first, deeper housing failed it at the right mirror's inner back corner, which the driver sees at a steep angle. That's why the housing is now shallower.

No arm joining the mirrors to the door: the maths mirror's bottom edge is 3 cm above the window line, and the driver sees the street through that slit (319 of 330 sample rays through it reach the street). An arm there would hide something the maths says is visible.

Retaken: [`ex0-driver`](screenshots/ex0-driver.png). The left mirror is the pale glass rectangle with a dark edge, left of the pillar, below and left of the cyclist.

Tests now: core 117 (one new test keeps the mirror pieces inside the outline the maths uses), relay 10: 127, all passing.

## 2026-12-30: real sound and a two-hand twist

Added:
- **Real positional sound** in the seat views. Three looping sounds made from scratch by `scripts/make_sounds.py` (CC0, in `docs/CREDITS.md`): a freewheel tick for the cyclist, footsteps for the walker, an engine hum for the car. They are attached to the car and the figures with PICO object audio (`ReplayAudio.kt`). In the driver's seat you hear the other road user at half level, for the cabin, and no engine; in their seat you hear the car's engine. It is silent at the table, when paused, after the replay ends, and when muted. A walker story plays footsteps instead of the freewheel; switching story mid-replay was not tested on the emulator.
- **Levels come from a pure function in `core/`** (`replaySoundLevels`), from the seat, play state and mute only. It never reads visibility, so the pillar does not muffle anything: sound travels around a pillar, and a driver can hear a cyclist they can't see. That is the point of the feature, and it changes none of the visibility rules, the maths, the figures, the speeds or the verdicts.
- **Loudness falls as 1/distance from your eye** (full within 4 m, floor 10%). The SDK's own distance fall-off was tried first and made the cyclist almost inaudible in the driver's seat (about 0.0003 to 0.001 RMS), so the app uses the SDK only to pan and applies 1/r itself (commit e3b25fc).
- **Two-hand twist** in the table view: two hands down on the model turn it (`TableSpot.turnedBy`). A one-hand drag still moves it. It is ignored in the seat views. It uses the SDK's two-hand rotate gesture rather than the transform gesture, because the transform gesture also reacts to one hand and could take events from the drag.
- A debug-build-only `sightline_ctl` command (seat, play, pause, sound on and off) so the sound checks could change state while the app ran.

Emulator audio probe. The silent results (paused, after the end, muted, table) and the mute-then-unmute check are from the run before the 1/r change (e3b25fc); only the playing checks were re-run after it, so the numbers below mix the two runs. This is rough evidence only (the probe's own docs say it doesn't prove spatialisation). First example, 3 s capture about 1 s after each action:
- Driver's seat, playing: not silent, left 0.00141 and right 0.00041 RMS, the left ear about 10.6 dB louder, which fits a cyclist coming from the left.
- Driver's seat, paused: silent, and the log shows the loop stopped 95 ms after Pause. After the replay ends: silent.
- Cyclist's seat, playing: not silent (0.00932 and 0.00914, left and right about equal, 0.17 dB); muted: silent.
- Table: silent, and no loop started.
- Table, driver, other, driver, then play: left about 10.6 dB louder again (0.3 dB from the plain driver's-seat run), and the log shows one start per stop, so loops never stack. Mute then unmute mid-replay resumed the sound without restarting the replay.
- Walker example in the driver's seat: not silent, and the log shows footsteps starting, not the freewheel.
- Sound stops when the app is paused (added after the first review): the replay pauses with the activity, so the loops stop. On the emulator, with the driver's seat playing, putting the emulator to sleep paused the app at t = 4.97 s (the replay ends at 5.60 s); the log shows the loop stopped 0.86 s later, and a 3 s capture afterwards had no output at all (0 frames). After waking it, the replay was still paused at t = 4.97 s, and Play ran on to the end in about a second instead of starting over. On the PICO emulator the Home key leaves the app running (it stays the resumed activity), so after Home the replay plays on to its end, where the sound stops as before.

Not checked: the twist itself. The emulator has no way to drive two hands, so the twist code has never run. Only the turn arithmetic is unit-tested (6 tests in `TableSpotTest`). Separately, a one-hand drag still moved the model, and a drag in the driver's seat did nothing to the table. How fast the model turns and which way need a headset. Real 3D placement of the sound is also untried on a headset.

Tests now: core 122, relay 10: 132, all passing (plus 10 app unit tests, run with `./gradlew :app:testDebugUnitTest`).

Before merging: the two-hand twist is switched off in release builds (`BuildConfig.TWO_HAND_TWIST`, true in debug only) and taken out of the README and JUDGES.md, because it has never run on a headset. A one-hand drag is unchanged. New tests pin the distance law (full within 4 m, 1/distance beyond, never below 10%) and the turn at exactly -pi.

## 2026-12-31: real light and a real sky (scenery step 1)

What changed (drawing only; the maths, figures, car outline, pillars, eye position and speeds are untouched):
- **A real sky** in the seats: a CC0 Poly Haven sky (credited in `docs/CREDITS.md`) on a 240 m dome, unlit, in place of the four flat sky walls. Core now lays out only the grass ring (`skyLook()`), and `SkyLookTest` checks the dome is far beyond every sight line and inside the grass.
- **Lit materials**: the road, kerbs, pavements, grass, buildings, trees, car, parked vehicles, stop sign and people are physically based now, lit by one sun and by image-based light from the same sky.
- **The sun sits where it is in the sky picture**: south-east, 47.9 degrees up, fixed to the junction. That is behind and to the right of the driver, so it is never in the windscreen or beside the left pillar.
- **Soft shadows** from the car, the parked vehicles, the hedge or wall and the stop sign. The people, the red see-through outline, the sight line and the glow cast none, so no shadow can show where a hidden person is. The far buildings and trees cast none either, which keeps the near shadows sharper.
- **Kept unlit on purpose**: the front pillars (the strips the maths counts, so their edge stays sharp and dark whatever the sun does), the marks and the lamps.
- The sky picture and sky light load on a background thread after the scene appears. Loading them on the main thread at start-up had tripped Android's "not responding" check in a probe run.

Checked on the emulator before relying on each API, with a debug-only probe since removed: lit materials, the sun light, dynamic shadows, image-based light from a Radiance `.hdr`, and an unlit textured dome. The SDK's ground-shadow component was dropped (both probe runs that used it froze), and its stage lighting component showed no effect.

Checked by eye (first example, driver's seat paused where the pillar hides the cyclist): no shadow or light shows where the cyclist is, the pillar edge is as sharp and dark as before, and the red outline reads as before. Table view: a small soft shadow under the car, nothing else changed in size or place, and the 5.4 s and 5 cm answers are unchanged.

Frame times, from the app's own frame clock over about 26 s per view, 12 s of it playing (median and 95th percentile of the gap between frames):

| View | Before | After |
|---|---|---|
| Table | 16.67 / 16.67 ms | 16.67 / 16.67 ms |
| Driver's seat | 16.67 / 16.67 ms | 16.67 / 16.67 ms |
| Cyclist's seat | 16.67 / 16.67 ms | 16.67 / 16.67 ms |

This clock is the app's, not the headset's renderer, so it shows the app kept its 60 frames a second but cannot show the GPU cost of the shadows. That needs a headset. No "not responding" dialog in any of the six launches.

Tests now: core 124 (the sky wall test is replaced by three dome tests), relay 10, app 10, all passing.

## 2026-12-31: the car, inside and out (scenery step 2)

The car keeps the outline the maths uses. Everything new is a piece in core's `lookBoxes()`, so `CarLookTest` fires its rays through it from six eye positions like the rest of the car:
- **Outside:** rounded edges (the SDK's rounded box, which lies inside the sharp box the test checks, so it can only hide less), bumpers front and back, a grille, number plates, red tail lights, door and boot shut lines, bonnet shut lines 2 mm proud of a bonnet that sits 2 cm under the driver's sight line, door handles, and round tyres with silver hubs instead of square blocks.
- **Inside, all below the window line:** front seats with backrests, a rear bench, a centre console with a gear lever, a slim instrument hood with dials behind the steering wheel, a centre screen, four air vents and a glovebox outline.
- No glass was added anywhere, so nothing tints the driver's view.

New tests: every corner radius fits inside its piece, the detail is all there (four tyres, four hubs and so on), and nothing inside the cab rises above the window line. The existing ray test passed with every new piece in place, first time.

Checked by eye on the emulator: in the driver's seat, at the paused moment, the pillar, the red outline and the road ahead look as before, and the steering wheel is still visible below the new instrument hood. From the cyclist's seat the car now reads as a car: bumper, grille, plate, round wheels, shut lines. App frame clock unchanged (16.67 ms median and 95th percentile in all three views), and no "not responding" dialog.

Tests now: core 127, relay 10, app 10, all passing.

## 2026-12-31: road, pavement and grass textures (scenery step 3)

- Three CC0 Poly Haven texture sets (credited in `docs/CREDITS.md`): asphalt for the road, concrete pavement for the pavements and kerbs, leafy grass for the grass. Colour and surface-detail (normal) maps only. The app's copies add 665 KB.
- The SDK's texture settings can't repeat a texture across a big surface, and its ready-made boxes stretch one copy over each face. So ground pieces are now built from the SDK's custom-mesh call, with texture coordinates in scene metres: each texture repeats at its real size (3 m asphalt, 1.8 m pavement, 2 m grass) and lines up across neighbouring pieces. Shapes and sizes are exactly as before; only the texture coordinates differ.
- Textures load on a background thread after the scene appears, like the sky. Until they arrive, or if one fails, that surface keeps its plain lit colour.
- Two things found on the emulator and fixed. The first custom meshes vanished from some views, showing the sky dome's lower half through the road, because the SDK's bounding box takes a centre and a half size, not a minimum and maximum. And with the Poly Haven roughness maps the road looked glossy, so roughness stays a single value per surface. The grass picture has dry leaves in it and averages a tan colour, so it is tinted back towards green.

Checked by eye: the driver's-seat view at the paused moment (pillar, red outline, road ahead) is as before apart from the road surface, the cyclist's-seat road shows the asphalt's cracks, and the table model is textured at its small size without shimmering in the still. App frame clock unchanged (16.67 ms), no "not responding" dialog.

Tests: core 127, relay 10, app 10, all passing (no maths changed).

## 2026-12-31: parked vehicles and the hedge (scenery step 4)

- Parked vans and cars now have windows, wheels, lights, bumpers and door lines; the hedge is leafy green. All of it is laid out in core (`StreetObjectLook.kt`), not the app.
- The rule: the first piece drawn is the maths box itself, solid, and every detail is a panel at most 4 mm outside it. So the drawing covers everything the maths says the object hides (no gap through a window, over a bonnet or underneath), and hides next to nothing more.
- New `StreetObjectLookTest` checks both directions: every piece stays within 4 mm of the maths box, and for vans, cars and the hedge in both orientations it tries eyes all round at driver and cyclist height (over 10,000 lines the maths says are blocked) and finds every one also passes through a drawn piece.
- No models downloaded; the hedge reuses the grass picture at half size. With the grass's surface-detail map the hedge's upright sides came out nearly black on the emulator, so the hedge has none.

Checked on the emulator: van example from the driver's seat (van with a window, wheel and light, cyclist hidden behind it as the panel says), van from the cyclist's seat, the made-up hedge and parked-car stories from the driver's seat and on the table. No "not responding" dialog.

Tests: core 132 (5 new), relay 10, app 10, all passing. No maths changed.

## 2026-12-31: far buildings and trees (scenery step 5)

- The far buildings now have a roof edge, rows of windows on every side and a door in the middle of each side. The trees have three overlapping round crowns on a round trunk instead of a block. It's all laid out in core (`buildingLook` in `StreetLook.kt`).
- They stay where they were, over 160 m from the junction along both axes combined, far past any sight line. Every window, door and roof edge stands at most 0.25 m out from its wall. The existing `StreetLookTest` rule (nothing taller than 0.3 m within that distance) still covers them. Two new tests check that each detail sits on a building and that each crown is over its trunk.
- The hundreds of far boxes that share a colour (walls, windows, doors, roof edges, far road lines) are merged into one mesh per colour, so they cost a few draws, not hundreds. The frame clock stayed at 16.67 ms in the driver's and cyclist's seats on the emulator.
- No models downloaded.

Tests: core 134 (2 new), relay 10, app 10, all passing. No maths changed.

## 2027-01-01: merge, release 1.1, and a launch freeze

- `feat/graphics` merged into main. Version raised to 1.1 (code 2). README screenshots retaken with the new scene; README now describes the scene, its checks, and the CC0 sky and textures.
- **Bug found in release testing:** on a fresh install the app showed "Both Seats isn't responding". The system report named the cause: the main thread spent about 6 seconds building the scene, so when the spatial data prompt took focus the app could not answer within 5 seconds. Timing each part showed the road and street taking 3.3 s, the car 1.6 s and the people 0.9 s, at about 14 ms for each shape the SDK builds. The build before the graphics work was already at about 5.4 s; the graphics made it worse.
- **Fix:** each distinct shape is now built once and shared (`Meshes.kt`, keyed by exact size, so nothing changes shape): 128 tree crowns and trunks became 2 shapes, and the four copies of each figure share theirs. The textured ground pieces are merged into one mesh per part, like the far buildings. Scene build: 5.9 s to about 1.8 s; the longest stall at launch went from about 365 skipped frames to about 100.
- **Release test, commit 33a88ac, fresh install, spatial data refused:** all three examples, both seats, play, mute, "Lean 5 cm", "Wait 1 s", close and reopen. No "not responding" warning, no crash, and no new system report. Not repeated this time: a typed story through the relay, and airplane mode.

Tests: core 134, relay 10, app 10, all passing. No maths changed.
