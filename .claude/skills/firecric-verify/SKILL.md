---
name: firecric-verify
description: Checks FireCric against its requirements several times over and reports honestly. Use before saying a change works, before any merge or release, and when asked to test or verify it.
---

# Verify FireCric

The aim is to find what is wrong, not to confirm that it is right. The requirements, R1 to R11, are in
`requirement.md`.

## 1. Run every check, several rounds

```bash
tools/verify/run.sh 3 101
```

- `3` is the number of rounds. Each round plays different matches. Never release on fewer than three.
- `101` is the first seed. Pick a number that has not been used before, so that new matches are played
  each time. Say in the report which one it was.
- Three rounds take about 35 minutes. `tools/verify/run.sh quick` is for while you are still working,
  not for a release.
- The tools it needs are listed at the top of the script.

It plays the real code of both apps, joined over a real network connection, with a simulated person
moving a simulated phone, and prints `ok` or `FAIL` for each requirement.

## 2. When something fails

1. Find the cause before changing anything. A failure in the level checks may only mean that a target
   needs moving by a run or two; the win rates they print show which.
2. Do not wave a failure through. A check that fails in one round out of three is still a
   failure: that is what the rounds are for.
3. Fix the game, not the check. Change a check only when it is wrong about the requirement, and say so
   in the report.
4. Run all rounds again from the start, with a new seed. A fix in one place often breaks another.

## 3. Look at the pictures

The checks can tell that a picture is not blank. They cannot tell whether it looks good. Open the
pictures in `build/verify/look*/` (the TV) and `build/verify/app*/` (the TV with the phone beside it)
and look for:

- people whose arms, hands or bat are bent or floating, or who stand in the ground;
- text that is cut off, overlaps something or is too small;
- the field map not in the top right corner, or its dots not matching the picture;
- a level whose ground is empty, dark or the wrong one (`look_8_level01` to `look_8_level12`);
- the phone showing something different from the TV.

Fix what you find, then go back to step 1.

## 4. Check what changed

For each thing that was changed, name the check that would fail if it broke. If there is none, write
one in `tools/verify/src/` with the requirement's number, and make sure that it fails without the
change.

## 5. Check the APKs

Build first, then run the checks again: with a `releases/` folder present they also inspect the APKs.
The apps in the newest folder must be the version in the source, signed, and complete. Their signing
certificate should match the last release (`apksigner verify --print-certs`).

## 6. Report

Give a short table: each requirement, passed or failed, and one figure that shows it, such as "ball
went the right way in 24 of 24 directions". Then say:

- how many rounds, and which seed;
- anything that failed along the way and how it was fixed;
- **that none of this ran on a real Fire TV or phone**, unless it did. List what the owner should try,
  from the end of `requirement.md`.

Never write "tested" or "works" for something that was only read or assumed.
