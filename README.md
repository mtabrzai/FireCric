# FireCric: Boundary

A cricket game for Fire TV where your phone is the bat. Stand up, hold the phone like a bat, and the
batter on the TV does what you do. Chase the target alone, or with a friend at the other end. Win, and
the next of 12 levels opens, from a village green to the grand final. Or set up a match of your own: any
stadium, by day or by night, on the pitch you like.

![The ball on its way at Village Green, level 1](docs/images/tv-ball.jpg)

![All twelve grounds](docs/images/tv-levels.jpg)

![One stadium at four times of day, and the four pitches](docs/images/tv-choices.jpg)

| | |
|---|---|
| ![A level won](docs/images/tv-won.jpg) | ![The phone app](docs/images/phone.jpg) |

What it must do is written down in [`requirement.md`](requirement.md).

## Install

The current apps are in [`releases/v4.2.0/`](releases/v4.2.0):

| App | File | Goes on |
|---|---|---|
| Boundary | `boundary-tv.apk` | Fire TV or Fire TV Stick (Fire OS 5 or later) |
| Boundary Companion | `boundary-remote.apk` | Android phone (5.0 or later) |

**Coming from v4.0.0 or v4.1.0:** install over the top, on both the TV and the phone.

**Coming from v3.2.0 or earlier:** uninstall the old apps from the TV and the phone first. Older
releases were each signed with a different key, so Android refuses to install over them. From v4.0.0
on the key stays the same and updates install normally.

Both apps must be v4. A v3 phone app cannot talk to a v4 TV app.

## Play

1. Open **Boundary** on the TV and **Boundary Companion** on the phone, on the same Wi-Fi.
2. Type the 6-digit code from the TV. This is only needed once.
3. Point the phone at the TV and tap. Then hold it down like a bat until it buzzes.
4. Press **Play level 1** on the phone or the TV.
5. Swing as the ball reaches you. The ball goes the way you swing, in any direction. The ring on the
   pitch shows where the ball will land.

**Levels.** Win a match to open the next level. Each has its own ground, opponents, pitch and target,
and each is a little harder. Winning earns one star, and two goals per level earn two more. Lost? Try
again as often as you like. Open levels can be replayed at any time, and the TV remembers how far you
have got.

**Quick match.** A single game, set up as you like. Choose any of the 12 stadiums, the time of day (day,
evening, dusk or night) and the pitch, then 2, 5 or 10 overs and easy, medium or hard bowling. The pitch
matters: the ball darts about on a green one, spins more on a dry one, and comes quicker and higher on a
hard one.

**Running.** On *Auto* the batters take the safe runs. On *I tap to run* the phone becomes two big
buttons while the ball is in play: RUN, and GO BACK. Volume up and down do the same.

**Two players.** The second phone joins with the same code, before or during a match. You bat as
partners, and either of you can call the run.

**No phone?** The TV remote works too: left and right aim, up and down choose high or low, OK swings
and runs.

Grip the phone tightly and give yourself room.

If the phone cannot find the TV, tap *TV not listed?* and type the address shown beside the code.
Some guest networks stop devices from seeing each other; use the main Wi-Fi.

## Build

No Android Studio or Gradle is needed, only a JDK and the Android command-line tools. The options are
listed at the top of `tools/build-apk.sh`.

```bash
bash tools/get_fonts.sh                                                  # once
bash tools/build-apk.sh boundary        releases/v4.2.0/boundary-tv.apk
bash tools/build-apk.sh boundary-remote releases/v4.2.0/boundary-remote.apk
```

Version numbers come from each app's `AndroidManifest.xml`. The signing key is never in this
repository. The build looks for it in `~/.firecric/release.jks` or `FIRECRIC_KEYSTORE`, and without
it makes a new one, which cannot update apps installed with the old key.

## Check

```bash
tools/verify/run.sh 3      # three full rounds, about 35 minutes
tools/verify/run.sh quick  # one short round
```

This runs the real code of both apps on a desktop Java, with software graphics and a simulated person
holding a simulated phone. It reports every requirement and saves pictures to look at. It cannot
replace a try on a real TV and phone; [`requirement.md`](requirement.md) lists what to try.

## Where things are

| Path | What |
|---|---|
| `boundary/` | TV app |
| `boundary/src/.../game/` | The match: bowling, strokes, fielding, running, scoring. No Android code |
| `boundary/src/.../game/Level.java` | The 12 levels, in one table: targets, bowling, pitches, goals |
| `boundary/src/.../game/Place.java` | Where a match is played: stadium, time of day and pitch |
| `boundary/src/.../scene/` | The 3D grounds, people and cameras (OpenGL ES 2.0). `Look.java` gives each stadium its light and colours at each time of day |
| `boundary/src/.../Console.java` | Phones and TV remote to match |
| `boundary-remote/` | Phone app |
| `boundary-remote/src/.../BatTracker.java` | Turns the phone's sensors into a bat and its swings |
| `boundary-remote/src/.../Brain.java` | Which screen shows and what each touch does |
| `Protocol.java` | How they talk. The same file in both apps; the format is described at its top |
| `tools/art/` | Makes the people, textures, grounds, sounds, icons and the phone's pictures |
| `tools/verify/` | The checks |
| `releases/` | Every released APK |

The TV listens on ports 8771 (TCP) and 8772 (UDP). Credits and licences are in
[`CREDITS.md`](CREDITS.md).
