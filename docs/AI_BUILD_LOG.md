# AI build log

How Sightline (now Both Seats) was built with an AI coding agent (Claude Code, model Claude Opus 5.5). Each entry: what was asked, what the agent did, what failed.

## 2026-12-27: "Fix the reveal, make every story land, then polish"

Asked: an eight-phase brief (reproduce the weak reveal, model stopping, give every story a computed verdict, be honest about guessed speeds, examples that always work, relay and release fixes, film the lean, polish, rename). Rules: the AI never decides visibility, never tune the scene to force a reveal, never assign blame, tests first in `core/` and `relay/`, one commit per phase on `fix/every-story-lands`, no pushes or cloud changes.

### Phase 0: reproduce

Did: added `StoryReportTest`, which replays the expected scene for every supported story in `stories.json` with the app's default speeds and prints the longest and total hidden time and what hid them (report in `core/build/reports/story-report.txt`). Also modelled a car pulling out from rest (front bumper at z = -3.5) for cyclist speeds 12 to 20 km/h and acceleration 1.0 to 2.5 m/s².

Result: matched the brief's numbers exactly. 4.70 s for d01, d08, c12; 0.50 s for p13; 0.15 s for d02, d07, c09, d19, d20; 0 s for the other nine. From rest: 0.00 s in all 16 cases. Every hidden frame was hidden by the cab; none was outside the look range.
