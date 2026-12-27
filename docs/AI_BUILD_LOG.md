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
