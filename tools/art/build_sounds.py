#!/usr/bin/env python3
"""Synthesises every sound in the game (no samples, nothing to license).

    python3 tools/art/build_sounds.py   ->   boundary/assets/sfx/*.ogg   (needs ffmpeg)"""
import os
import subprocess
import sys

import numpy as np

SR = 32000
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../boundary/assets/sfx")
rng = np.random.default_rng(11)


def t(d):
    return np.arange(int(SR * d)) / SR


def band(x, lo, hi, soft=0.25):
    """Zero-phase band-pass with soft edges; circular, so loops stay seamless."""
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR) + 1e-6
    g = 1 / (1 + (lo / f) ** (2 / soft)) / (1 + (f / hi) ** (2 / soft))
    return np.fft.irfft(X * g, len(x))


def ring(d, f, decay, amp=1.0, ph=0.0):
    x = t(d)
    return amp * np.sin(2 * np.pi * f * x + ph) * np.exp(-x / decay)


def noise(d):
    return rng.standard_normal(int(SR * d))


def place(dst, src, at, amp=1.0):
    i = int(at * SR)
    n = min(len(src), len(dst) - i)
    if n > 0:
        dst[i:i + n] += src[:n] * amp


def oneshot(x, lo, hi, soft=0.25):
    """band() for a sound that starts sharply: padded, so nothing wraps round to the end."""
    n = 4096
    return band(np.concatenate([np.zeros(n), x, np.zeros(n)]), lo, hi, soft)[n:-n]


def room(x, d=0.9, wet=0.16):
    """A big open ground: soft slaps off the stands, each more blurred than the last, then a dark tail."""
    ir = np.zeros(int(SR * d))
    for dl, a, w in ((0.026, .30, .0035), (0.047, .24, .006), (0.085, .19, .011), (0.142, .13, .019), (0.225, .08, .030)):
        b = noise(w * 5) * np.exp(-t(w * 5) / w)
        place(ir, b / np.sqrt((b * b).sum()), dl, a)
    late = noise(d) * np.exp(-t(d) / 0.19) * np.clip((t(d) - 0.03) / 0.05, 0, 1)
    ir += late / np.sqrt((late * late).sum()) * 0.20
    ir = oneshot(ir, 180, 2400)
    n = len(x) + len(ir)
    out = np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(ir, n), n) * wet / 0.16
    out[:len(x)] += x
    return out * np.clip((n / SR - t(n / SR)[:n]) / 0.08, 0, 1)


def bat(power):
    d = 0.22
    click = band(noise(d), 1800, 7000) * np.exp(-t(d) / 0.0045) * (0.9 + power)
    wood = ring(d, 395, 0.030, .8) + ring(d, 910, 0.020, .9) + ring(d, 1530, 0.013, .7) + ring(d, 2350, 0.008, .5)
    body = ring(d, 150, 0.045, .6 * power)
    return room(click * 0.8 + wood + body, 0.7, 0.10 + 0.14 * power)


def voices(d, n, f0, f1, vowel, bend, jitter=0.25):
    """A crowd of voices: detuned glottal buzz pushed through vowel formants."""
    x = t(d)
    out = np.zeros(len(x))
    for _ in range(n):
        st = rng.uniform(0, jitter)
        base = np.exp(rng.uniform(np.log(f0), np.log(f1)))
        k = np.clip((x - st) / d, 0, 1)
        f = base * (1 + bend(k) + 0.012 * np.sin(2 * np.pi * rng.uniform(4, 6.5) * x + rng.uniform(0, 6)))
        ph = 2 * np.pi * np.cumsum(f) / SR + rng.uniform(0, 6)
        s = sum(np.sin(h * ph) / h ** 1.15 for h in range(1, 9))
        env = np.clip((x - st) / rng.uniform(0.08, 0.25), 0, 1) * np.clip((d - x) / rng.uniform(0.3, 0.9), 0, 1)
        out += s * env * rng.uniform(0.4, 1.0)
    return sum(band(out, c * 0.80, c * 1.22, 0.18) * a for c, a in vowel) / n ** 0.5


OH = ((480, 1.0), (860, .8), (2500, .12))
AH = ((760, 1.0), (1250, .8), (2700, .25))


def claps(d, rate, env):
    out = np.zeros(int(SR * d))
    for _ in range(int(rate * d)):
        at = rng.uniform(0, d)
        c = band(noise(0.03), rng.uniform(700, 1300), rng.uniform(2200, 4200)) * np.exp(-t(0.03) / rng.uniform(0.003, 0.007))
        place(out, c, at, rng.uniform(0.15, 1.0) * env(at / d))
    return out


def roar(d, attack, hold):
    x = t(d)
    e = np.clip(x / attack, 0, 1) ** 1.3 * np.exp(-np.clip(x - hold, 0, None) / (d * 0.28)) * np.clip((d - x) / 0.5, 0, 1)
    n = band(noise(d), 350, 1500) + 0.5 * band(noise(d), 1200, 3600)
    return n * e


def crowd_loop(d=12.0):
    n = int(SR * d)
    a = band(rng.standard_normal(n), 220, 900) + 0.35 * band(rng.standard_normal(n), 900, 2600)
    x = np.arange(n) / n * 2 * np.pi
    a *= 1 + 0.20 * np.sin(x * 2 + 1) + 0.14 * np.sin(x * 5) + 0.10 * np.sin(x * 11 + 2)
    out = a / np.abs(a).max()
    buf = np.zeros(n * 2)
    for _ in range(46):                                   # scattered shouts and chatter
        v = voices(rng.uniform(0.35, 0.9), 2, 130, 330, AH if rng.random() < .5 else OH, lambda k: 0.12 * np.sin(k * 3))
        place(buf, v / np.abs(v).max(), rng.uniform(0, d), rng.uniform(0.02, 0.11))
    out = out * 0.5 + buf[:n] + buf[n:]                   # wrap the overhang so it loops
    c = claps(d, 9, lambda q: 1.0) * 0.06
    return out + c


def birds(d=14.0):
    """A summer morning: sparrows, a blackbird's phrases, a far wood pigeon and a little wind."""
    n = int(SR * d)
    buf = np.zeros(n * 2)

    def whistle(f0, f1, w, wob=0.0, rate=0.0):
        x = t(w)
        f = f0 + (f1 - f0) * (x / w) + wob * np.sin(2 * np.pi * rate * x)
        return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * x / w) ** 0.8

    for _ in range(34):                                   # sparrows chatter in little bursts
        at, f, a = rng.uniform(0, d), rng.uniform(3300, 5200), rng.uniform(0.05, 0.28)
        for k in range(rng.integers(1, 5)):
            place(buf, whistle(f * rng.uniform(1.05, 1.25), f * rng.uniform(0.80, 0.95), rng.uniform(0.035, 0.075)), at + k * rng.uniform(0.09, 0.16), a)
    for at in (1.2, 5.4, 9.7, 12.2):                      # blackbird
        a = rng.uniform(0.22, 0.36)
        for k in range(rng.integers(4, 7)):
            f = rng.uniform(1700, 2900)
            place(buf, whistle(f, f * rng.uniform(0.82, 1.22), rng.uniform(0.10, 0.24), rng.uniform(0, 90), rng.uniform(18, 34)), at, a)
            at += rng.uniform(0.15, 0.27)
        place(buf, whistle(5200, 4300, 0.16, 380, 60), at, a * 0.4)
    for at in (3.3, 10.9):                                # coo, COO, coo, cu-coo
        for dt, w, a in ((0, .24, .5), (.34, .46, 1), (.92, .28, .7), (1.32, .15, .5), (1.52, .28, .7)):
            place(buf, whistle(455, 425, w), at + dt, 0.11 * a)
    out = buf[:n] + buf[n:]
    x = np.arange(n) / n * 2 * np.pi
    wind = band(rng.standard_normal(n), 120, 700)
    out += wind / np.abs(wind).max() * 0.035 * (1 + 0.5 * np.sin(x * 2) + 0.3 * np.sin(x * 3 + 1))
    echo = np.roll(out, int(0.11 * SR)) * 0.20 + np.roll(out, int(0.23 * SR)) * 0.10      # off the trees
    return out + band(echo, 200, 3200)


def crickets(d=14.0):
    """A warm night: field crickets near and far, a tree cricket's soft trill, and an owl in the wood."""
    n = int(SR * d)
    buf = np.zeros(n * 2)

    def pulse(f, w):
        x = t(w)
        return np.sin(2 * np.pi * f * x + 0.5 * np.sin(2 * np.pi * 2 * f * x) * 0.2) * np.sin(np.pi * x / w) ** 1.5

    for f, a, every, beats in ((4350, .30, .46, 4), (4120, .20, .53, 3), (4620, .15, .41, 4), (4480, .11, .60, 3), (3980, .09, .49, 4)):
        at = rng.uniform(0, 0.4)
        while at < d:
            if (at * 0.23 + a * 7) % 1 < 0.86:                # each one rests now and then
                for k in range(beats):
                    place(buf, pulse(f * rng.uniform(0.997, 1.003), 0.017), at + k * 0.030, a * (0.75 + 0.25 * k / beats) * rng.uniform(0.85, 1.05))
            at += every * rng.uniform(0.94, 1.08)
    for at in (4.1, 11.3):                                    # hoo ... hu, hu-hoooo
        for dt, w, a in ((0, .42, .8), (1.15, .13, .4), (1.40, .80, 1)):
            x = t(w)
            f = 372 + 16 * np.sin(np.pi * x / w) + 5 * np.sin(2 * np.pi * 5.5 * x)
            place(buf, np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * x / w) ** 0.7, at + dt, 0.13 * a)
    out = buf[:n] + buf[n:]
    x = np.arange(n) / SR
    out += 0.035 * np.sin(2 * np.pi * 3050 * x) * (0.5 + 0.5 * np.sin(2 * np.pi * 44 * x)) * (0.7 + 0.3 * np.sin(2 * np.pi * 2 * x / d))
    wind = band(rng.standard_normal(n), 100, 520)
    out += wind / np.abs(wind).max() * 0.030
    echo = np.roll(out, int(0.13 * SR)) * 0.16 + np.roll(out, int(0.27 * SR)) * 0.08
    out = out + band(echo, 200, 5200)
    w = int(0.04 * SR)
    busy = np.convolve(np.resize(np.abs(out), n + w), np.ones(w), "valid")[:n]
    return np.roll(out, -(int(busy.argmin()) + w // 2))      # the loop joins in the quietest moment


def bell(f, d=1.3):
    x = t(d)
    return sum(a * np.sin(2 * np.pi * f * k * x) * np.exp(-x / c) for k, a, c in ((1, 1, .42), (2.0, .42, .30), (3.01, .22, .16), (4.17, .12, .09), (5.43, .07, .05))) * np.clip(x / 0.002, 0, 1) * np.clip((d - x) / 0.25, 0, 1)


def fanfare():
    """Level complete: a rising run of bells over a warm chord."""
    d = 3.4
    out = np.zeros(int(SR * d))
    for i, f in enumerate((392.0, 493.9, 587.3, 784.0)):
        place(out, bell(f * 2, 1.6), 0.13 * i, 0.55 + 0.12 * i)
    x = t(d - 0.5)
    env = np.clip(x / 0.10, 0, 1) * np.exp(-np.clip(x - 0.7, 0, None) / 0.65) * np.clip((d - 0.5 - x) / 0.3, 0, 1)
    pad = sum(np.sin(2 * np.pi * f * k * x + k + f) * a / k ** 1.3 for f, a in ((196.0, .8), (293.7, .7), (392.0, .7), (493.9, .5)) for k in (1, 2, 3, 4, 5))
    place(out, band(pad * env, 120, 2600), 0.5, 0.20)
    return room(out, 0.8, 0.10)


def norm(x, peak):
    return x / np.abs(x).max() * peak


def save(name, x, peak=0.9, q=4):
    os.makedirs(OUT, exist_ok=True)
    pcm = (np.clip(norm(x, peak), -1, 1) * 32767).astype("<i2").tobytes()
    p = os.path.join(OUT, name + ".ogg")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", str(q), p],
                   input=pcm, check=True)
    print("%-12s %.1fs %d KB" % (name, len(x) / SR, os.path.getsize(p) // 1024))


def main():
    if sys.argv[1:] == ["crickets"]:                          # the others come out as they are: each draws on the same dice
        save("crickets", crickets(), 0.50, 3)
        return
    save("bat_big", bat(1.0), 0.95)
    save("bat_mid", bat(0.45), 0.8)
    save("bat_soft", band(bat(0.1), 100, 2600), 0.5)
    e = band(noise(0.12), 2600, 8000) * np.exp(-t(0.12) / 0.004) + ring(0.12, 2900, 0.006, .6)
    save("edge", room(e, 0.4, 0.08), 0.6)
    b = ring(0.2, 96, 0.035, 1.0) + band(noise(0.2), 200, 1200) * np.exp(-t(0.2) / 0.012) * 0.5
    save("bounce", room(b, 0.3, 0.05), 0.45)
    g = band(noise(0.2), 150, 1500) * np.exp(-t(0.2) / 0.016) + ring(0.2, 170, 0.025, .7)
    save("gather", room(g, 0.3, 0.06), 0.5)
    s = np.zeros(int(SR * 0.6))
    for at, f, a in ((0, 780, 1.0), (0.018, 1130, .8), (0.047, 920, .7), (0.083, 1420, .5), (0.150, 1010, .35), (0.240, 1290, .22), (0.33, 870, .14)):
        k = ring(0.12, f, 0.016, 1) + ring(0.12, f * 2.41, 0.008, .6) + band(noise(0.12), 1500, 6000) * np.exp(-t(0.12) / 0.003)
        place(s, k, at, a)
    save("stumps", room(s, 0.7, 0.18), 0.95)
    d = 5.2
    big = 1.0 * roar(d, 0.28, 1.6) + 1.5 * voices(d, 70, 150, 420, AH, lambda k: 0.10 * np.exp(-k * 3) - 0.10 * k) * np.exp(-np.clip(t(d) - 1.5, 0, None) / 1.4) \
        + 0.5 * claps(d, 120, lambda q: min(1, q * 5) * (1 - q) ** 0.6)
    for _ in range(9):
        w = 0.35 + 0.4 * rng.random()
        x = t(w)
        f = 2100 + 900 * rng.random()
        wh = np.sin(2 * np.pi * np.cumsum(f + 500 * np.sin(np.pi * x / w)) / SR) * np.sin(np.pi * x / w) ** 2
        place(big, wh, rng.uniform(0.4, 3.0), 0.05)
    save("cheer_big", big, 0.95)
    d = 3.0
    save("cheer_mid", 0.7 * roar(d, 0.25, 0.7) + 0.8 * voices(d, 40, 150, 380, AH, lambda k: -0.10 * k) + 1.1 * claps(d, 110, lambda q: min(1, q * 6) * (1 - q)), 0.75)
    d = 2.4
    save("claps", claps(d, 90, lambda q: min(1, q * 5) * (1 - q) ** 0.8), 0.45)
    d = 2.1
    save("groan", voices(d, 60, 105, 270, OH, lambda k: 0.06 * np.sin(np.pi * k) - 0.20 * k, 0.12) + 0.10 * roar(d, 0.2, 0.5), 0.75)
    save("gasp", voices(0.9, 45, 150, 330, OH, lambda k: 0.16 * np.sin(np.pi * k ** 0.6), 0.10), 0.55)
    save("crowd", crowd_loop(), 0.50, 3)
    save("tick", ring(0.06, 1250, 0.010) + ring(0.06, 2500, 0.005, .4), 0.35)
    # the smaller grounds, and moving up a level
    d = 2.6
    small = claps(d, 34, lambda q: min(1, q * 7) * (1 - q) ** 0.9)
    v = voices(1.7, 9, 140, 330, AH, lambda k: 0.10 * np.sin(np.pi * k) - 0.08 * k, 0.12)
    place(small, v / np.abs(v).max() * np.abs(small).max(), 0.08, 0.9)
    save("cheer_small", small, 0.80)
    save("birds", birds(), 0.55, 3)
    save("crickets", crickets(), 0.50, 3)
    save("star", room(bell(1174.7), 0.7, 0.08), 0.75)
    save("levelup", fanfare(), 0.85)


if __name__ == "__main__":
    main()
