# Credits

Every sound and model in the app, and where it came from.

## Sounds

| File | Source | Licence |
|---|---|---|
| `app/src/main/res/raw/seat_change.wav` | Made from scratch by `scripts/make_sounds.py` (filtered noise), no samples | CC0 1.0, dedicated by this project |
| `app/src/main/res/raw/reveal.wav` | Made from scratch by `scripts/make_sounds.py` (two sine tones), no samples | CC0 1.0, dedicated by this project |
| `app/src/main/res/raw/freewheel.wav` | Made from scratch by `scripts/make_sounds.py` (filtered noise clicks), no samples | CC0 1.0, dedicated by this project |
| `app/src/main/res/raw/footsteps.wav` | Made from scratch by `scripts/make_sounds.py` (low sine thuds and filtered noise), no samples | CC0 1.0, dedicated by this project |
| `app/src/main/res/raw/engine.wav` | Made from scratch by `scripts/make_sounds.py` (sine hum and harmonics), no samples | CC0 1.0, dedicated by this project |

## Models

None downloaded. The car, the cyclist, the walker and the street are built in code from boxes, cylinders, capsules and spheres (`app/.../JunctionScene.kt`, `core/.../CarLook.kt`).

## Sky

| File | Source | Licence |
|---|---|---|
| `app/src/main/assets/sky/sky_light_1k.hdr` (lighting) and `app/src/main/assets/sky/sky_4k.jpg` (the sky you see) | Made from "Kloofendal 48d Partly Cloudy (Pure Sky)" by Greg Zaal and Jarod Guest, [Poly Haven](https://polyhaven.com/a/kloofendal_48d_partly_cloudy_puresky), 4K HDR. The original is not in the repo or the app. Decoded with `ffmpeg -i <original>.hdr -pix_fmt gbrpf32le -f rawvideo sky4k.raw`, then `scripts/sky_convert.py` (1024x512 HDR, and a tone-mapped image), then `scripts/sky_dome_layout.py` (laid out for the SDK's sphere, sun turned to the south-east) and `ffmpeg -q:v 2` to JPEG. | CC0 1.0 |

## Research

- Rolled-stop speed: Wen, Fu, Fu, Keung and Zhong, "Driver Behavior Classification at Stop-Controlled Intersections Using Video-Based Trajectory Data", *Sustainability* 13(3), 1404 (2021), doi:10.3390/su13031404.
