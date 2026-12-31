#!/usr/bin/env python3
"""The phone's pictures to choose from: every stadium at every time of day, and a close-up of each pitch.

    build_cards.py dir_with_stills        (tools/verify/run.sh stills makes the stills first)"""
import os
import sys

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../..")
OUT = os.path.join(ROOT, "boundary-remote/assets/img")


def main(src):
    size = 0
    for g in range(1, 13):
        for l in range(4):
            p = os.path.join(OUT, "g%d_%d.jpg" % (g, l))
            Image.open(os.path.join(src, "g%d_%d.png" % (g, l))).convert("RGB").save(p, quality=80, optimize=True, progressive=False)
            size += os.path.getsize(p)
    for i, n in enumerate(("pitch", "pitch_green", "pitch_dry", "pitch_hard")):
        im = Image.open(os.path.join(ROOT, "boundary/assets/tex/%s.png" % n)).convert("RGBA").convert("RGB")
        p = os.path.join(OUT, "pitch%d.jpg" % i)
        im.crop((70, 1290, 442, 1430)).resize((280, 204), Image.LANCZOS).save(p, quality=84, optimize=True)      # about 2.2 by 1.6 metres
        size += os.path.getsize(p)
    print("52 pictures for the phone, %d KB" % (size // 1024))


if __name__ == "__main__":
    main(sys.argv[1])
