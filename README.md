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
