# Story reader eval

`./gradlew :relay:eval` runs every story in `core/src/test/resources/stories.json` through the story reader and grades what comes back. It allows at most one follow-up question, answered from the story's `followup`. The expected answers were written by hand before any model saw the stories. Stories n21-n27 were committed in their own commit (507737c), before this run.

## Run on 2026-12-27 (claude-opus-5-5, local relay, 29 model calls)

| What's graded | Result |
|---|---|
| Overall | 25 of 27 |
| Scene: car movement, road user, where they came from, stated speeds within 15%, out-of-scope stories turned down | 27 of 27 |
| Stop and street object (`car_stop`, `street_object`, `street_object_side`), exact match | 23 of 25 stories that have them |

The two misses, both on `car_stop`:
- **p14** "I was walking across at the corner and a car from my right just kept going straight, didn't see me at all." Expected NO_STOP, got UNKNOWN.
- **d18** "I was pulling out of the side street onto the main road, turning right…" Expected STOPPED, got UNKNOWN.

Both are readings a person could argue with. The expectations were left as written, not changed after the run. The app treats UNKNOWN as "didn't stop" and marks it as a guess the user can change. So for p14 the scene is the same and only the label differs. For d18 the replay shows a rolling car instead of one setting off from the line.

The full per-story output, including every form the model returned, is saved locally under `local/eval/` (not committed).
