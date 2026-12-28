#!/usr/bin/env python3
"""Makes the app's two sounds from scratch (no samples), so there is no outside licence.

seat_change.wav: a soft whoosh for moving between the table and a seat.
reveal.wav: a gentle two-note chime for the moment they come into view after a lean.

Run from the repo root: python3 scripts/make_sounds.py
"""
import math
import random
import struct
import wave

RATE = 44100


def write(path, samples):
    peak = max(abs(s) for s in samples) or 1.0
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(s / peak * 0.5 * 32767)) for s in samples))


def whoosh(seconds=0.45):
    rnd = random.Random(7)
    n = int(RATE * seconds)
    out, y = [], 0.0
    for i in range(n):
        p = i / n
        cutoff = 250 + 1500 * math.sin(math.pi * p)  # opens then closes
        a = 1 - math.exp(-2 * math.pi * cutoff / RATE)
        y += a * (rnd.uniform(-1, 1) - y)
        out.append(y * math.sin(math.pi * p) ** 2)
    return out


def chime(seconds=0.9):
    n = int(RATE * seconds)
    out = [0.0] * n
    for start, freq in ((0.0, 659.25), (0.12, 880.0)):
        s0 = int(start * RATE)
        for i in range(s0, n):
            t = (i - s0) / RATE
            env = math.exp(-t * 5.0) * min(1.0, t * 200)
            out[i] += env * (math.sin(2 * math.pi * freq * t) + 0.25 * math.sin(4 * math.pi * freq * t))
    return out


if __name__ == "__main__":
    write("app/src/main/res/raw/seat_change.wav", whoosh())
    write("app/src/main/res/raw/reveal.wav", chime())
    print("wrote app/src/main/res/raw/seat_change.wav and reveal.wav")
