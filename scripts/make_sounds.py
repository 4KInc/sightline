#!/usr/bin/env python3
"""Makes the app's sounds from scratch (no samples), so there is no outside licence.

seat_change.wav: a soft whoosh for moving between the table and a seat.
reveal.wav: a gentle two-note chime for the moment they come into view after a lean.
freewheel.wav, footsteps.wav, engine.wav: seamless loops for the cyclist, the walker and the car.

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


def freewheel(seconds=1.0):
    """Bicycle freewheel: about 12 short high-passed noise clicks a second, slightly uneven."""
    rnd = random.Random(11)
    n = int(RATE * seconds)
    out = [0.0] * n
    clicks = int(12 * seconds)
    for k in range(clicks):
        start = int((k + 0.5) / clicks * n + rnd.uniform(-0.008, 0.008) * RATE)
        amp = rnd.uniform(0.6, 1.0)
        prev = 0.0
        for j in range(int(0.04 * RATE)):
            if start + j >= n:
                break
            x = rnd.uniform(-1, 1)
            out[start + j] += amp * (x - prev) * math.exp(-j / (0.004 * RATE))  # differenced noise = high-passed
            prev = x
    out[0] = 0.0
    return out


def footsteps(seconds=1.2):
    """Two soft low thuds per loop, about 0.55 s apart."""
    rnd = random.Random(13)
    n = int(RATE * seconds)
    out = [0.0] * n
    for start_s, amp in ((0.05, 1.0), (0.60, 0.85)):
        s0 = int(start_s * RATE)
        y = 0.0
        for j in range(int(0.3 * RATE)):
            t = j / RATE
            y += 0.15 * (rnd.uniform(-1, 1) - y)  # low-passed noise for the scuff
            env = math.exp(-t * 28.0) * min(1.0, t * 400)
            out[s0 + j] += amp * env * (math.sin(2 * math.pi * 75 * t) + 0.5 * y)
    return out


def engine(seconds=1.0):
    """Low hum near 45 Hz with harmonics and a gentle 2 Hz wobble; whole cycles only, so it loops."""
    n = int(RATE * seconds)
    base = 45
    out = []
    for i in range(n):
        t = i / RATE
        wobble = 1 + 0.25 * math.sin(2 * math.pi * 2 * t)
        v = sum(a * math.sin(2 * math.pi * base * h * t) for h, a in ((1, 1.0), (2, 0.5), (3, 0.3), (4, 0.15)))
        out.append(v * wobble)
    return out


if __name__ == "__main__":
    write("app/src/main/res/raw/seat_change.wav", whoosh())
    write("app/src/main/res/raw/reveal.wav", chime())
    write("app/src/main/res/raw/freewheel.wav", freewheel())
    write("app/src/main/res/raw/footsteps.wav", footsteps())
    write("app/src/main/res/raw/engine.wav", engine())
    print("wrote seat_change, reveal, freewheel, footsteps and engine in app/src/main/res/raw/")
