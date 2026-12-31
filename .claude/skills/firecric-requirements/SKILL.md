---
name: firecric-requirements
description: What the FireCric cricket game must do and how to change it safely. Use for any change, fix, build or release of the Boundary TV app or its phone app.
---

# FireCric requirements

Boundary is a cricket game for Fire TV (`boundary/`). An Android phone running Boundary Companion
(`boundary-remote/`) is the bat. Repository: `mtabrzai/FireCric`.

`requirement.md` in the repository is the full, current list. Read it before changing anything. If it
and this skill differ, `requirement.md` is right.

## What the owner wants

- **R1 Looks real.** The app and the ground must be very, very visually appealing, like watching real
  cricket: 3D stadium, crowd, real-looking players, television cameras, sound.
- **R2 360 degrees.** The ball goes the way the phone is swung, in any direction.
- **R3 The phone is the bat.** The player stands and holds the phone like a bat. Every movement shows
  on the TV at once.
- **R4 Running, automatic or manual.** In manual the player taps RUN or GO BACK. Fielders throw at
  once, and batters can be run out.
- **R5 Different balls, different strokes.** Hitting straight must not always go for 4 or 6.
- **R6 A chase.** There is always a target.
- **R7 One player or two.** Batting only. The computer bowls and fields.
- **R8 Field map, top right.** Shows where every fielder stands, live.
- **R9 Skills, and repeated checking.** This skill holds the requirements; `firecric-verify` does the
  checking, several rounds each time.
- **R10 Delivered in the repository.** Pull request merged to `main`, and both APKs kept in
  `releases/<version>/` next to the older ones.
- **R11 Levels to move up through.** Winning a match opens the next of 12 levels, each harder and each
  at its own ground. Stars for extra goals. Progress is kept. A quick match stays available.
- **R12 Choose the stadium, the time of day and the pitch.** For a quick match, on the phone or with the
  TV remote: any of the 12 stadiums; day, evening, dusk or night; a true, green, dry or hard pitch, each
  playing differently. Levels keep their own.

## Decisions the owner has made

- Two players are **partners**: both bat together, one at each end, chasing one target. Either can be
  run out.
- Pull requests are merged into `main` once the checks pass.
- The owner gets both APK files directly as well as in the repository.

Ask again only if a request clearly goes against one of these.

## Making a change

1. Work out which requirement it touches. If the owner wants something new or different, change
   `requirement.md` first. Keep the R numbers, because the checks report by them.
2. Make the change, keeping to the rules below.
3. Add or extend a check in `tools/verify/` for the new behaviour.
4. Use the `firecric-verify` skill.
5. For a release, raise `versionCode` and `versionName` in both `AndroidManifest.xml` files, build both
   apps with `tools/build-apk.sh` into a new `releases/<version>/` folder, and leave the older folders
   alone.

## Rules that are easy to break

- **Levels live in one table**, `game/Level.java`. After changing a target, skill or bowling there, run
  `LevelTest`: it plays every level hundreds of times and fails if one is easier than the last or
  cannot be won. Its look is in `scene/Look.java` and `scene/Stadium.java`.
- **Saved progress must keep working.** `Ladder.save()` writes one digit per level. Add new levels at
  the end, so that the stars people have stay on the right levels.
- **`Protocol.java` is the same file in both apps** below its package line. Change both, and raise
  `VERSION` if an old app could not talk to a new one.
- **Logic stays free of Android types** so that it can be tested: everything in `game/`, `Console`,
  `PhoneLink` and `SessionServer` on the TV; `Brain`, `BatTracker`, `ClockSync` and `SessionClient` on
  the phone.
- **Plain Java 8 without lambdas, method references or default methods.** The Ubuntu dex tool rejects
  them. Use nothing newer than Android 5.1 on the TV or 5.0 on the phone.
- **Art and sound are generated** by `tools/art/`. Change the script and run it again. Use no real
  players, teams, logos or recordings. Add any new source to `CREDITS.md`.
- **The signing key must stay the same**, or the new version will not install over the old one. It is
  not in the repository. Ask the owner for `release.jks` and `release.pass` and put them in
  `~/.firecric/`. Without them, say plainly that the old apps have to be uninstalled first. Never
  commit the key.
- **Text on the TV is read from the sofa**: at least 24 px on the 1920 by 1080 layout.

## Telling the owner

Use plain words, not code words. Say what is different when he plays, what to try first, and what has
not been tried on a real TV or phone.
