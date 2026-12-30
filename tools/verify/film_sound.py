#!/usr/bin/env python3
"""Adds the game's own sounds to a film made by Film.java, at the moments the game played them.

    film_sound.py picture.mp4 events.txt out.mp4      (needs ffmpeg and numpy)"""
import os
import subprocess
import sys

import numpy as np

SR = 48000
SFX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../boundary/assets/sfx")


def clip(name):
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f"{SFX}/{name}.ogg", "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32)


def sound(kind, v):
    """The same choices as SoundBank.java."""
    if kind == 4:
        return ("bat_big" if v > 0.68 else "bat_mid" if v > 0.34 else "bat_soft"), 0.55 + 0.45 * v
    return {6: ("bat_soft", .7), 5: ("edge", .8), 3: ("bounce", .45), 8: ("stumps", 1), 9: ("gather", .7), 12: ("gather", .35), 10: ("gasp", .8),
            22: ("gasp", .8), 14: ("cheer_mid", .95), 15: ("cheer_big", 1), 19: ("cheer_big", 1), 16: ("groan", .95), 20: ("groan", .95),
            13: ("claps", .5), 17: ("claps", .5)}.get(kind, (None, 0))


def main():
    picture, events, out = sys.argv[1:4]
    ev = [tuple(float(x) for x in l.split()) for l in open(events)]
    n = int(ev[-1][0] * SR) + SR
    mix = np.zeros(n, np.float32)
    crowd = clip("crowd")
    level = np.full(n, 0.30, np.float32)
    for at, kind, v in ev:
        kind = int(kind)
        name, vol = sound(kind, v)
        i = int(at * SR)
        if name:
            c = clip(name)[: n - i]
            mix[i:i + len(c)] += c * vol
        up = {15: 0.34, 19: 0.34, 14: 0.26, 4: 0.12}.get(kind, 0)          # the crowd swells, then settles
        if up:
            k = np.arange(n - i) / SR
            level[i:] = np.maximum(level[i:], 0.30 + up * np.minimum(k / 0.5, 1) * np.exp(-np.maximum(k - 1.5, 0) / 2.5))
    mix += np.resize(crowd, n) * level
    mix = np.tanh(mix * 0.9)
    mix[-SR // 2:] *= np.linspace(1, 0, SR // 2)
    p = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-i", picture, "-f", "f32le", "-ac", "1", "-ar", str(SR), "-i", "-", "-shortest",
                          "-vf", "scale=1458:648:flags=lanczos", "-c:v", "libx264", "-preset", "slow", "-crf", os.environ.get("CRF", "25"), "-pix_fmt", "yuv420p",
                          "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", out], stdin=subprocess.PIPE)
    p.communicate(mix.astype(np.float32).tobytes())
    sys.exit(p.returncode)


main()
