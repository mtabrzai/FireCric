# Boundary: requirements (v4.2)

Boundary is a cricket game for Fire TV. You stand in front of the TV holding your phone like a
bat, and the batter on screen does what you do.

These are the owner's requirements from 30 and 31 December 2026, written as things that can be checked.
The numbers (R1 to R12) are used by the automatic checks in `tools/verify/`, which print a pass or
a fail for each. Requirements from earlier versions are in
[`docs/requirement-history.md`](docs/requirement-history.md).

## R1. It looks like real cricket

The app and the ground must be very, very appealing: like watching a real match.

- Full 3D ground: floodlit stadium, crowd, mown outfield, worn pitch, rope and boundary boards.
- Real-looking people: batters, bowler, keeper, fielders and umpires with body shape, kit, faces
  and shadows, moving from motion capture.
- Television camera work: behind the batter for the ball, then following the shot, the run-out,
  the catch or the umpire's signal.
- A marker shows where the ball will land. For a full toss it hangs in the air beside the bat.
- Sound: bat, stumps and a crowd that reacts, as large as the ground.
- The phone app looks like part of the same game.

**Done when** every key moment (menu, ball, hit, four, six, wicket, result) is drawn without errors,
no words are cut off, overlap or are too small on any page of either app, and a person has looked at
the pictures.

## R2. Hit the ball anywhere, 360 degrees

- The ball goes the way the phone was swung: straight, square, fine, behind the wicket, either side.
- This is controlled from the phone.

**Done when** swings in all directions, 15 degrees apart, send the ball that way, and runs can be
scored in every direction.

## R3. The phone is the bat

- The player stands and holds the phone as he would hold a bat.
- Every movement of the phone shows on the TV straight away: the bat, and the batter's hands, arms
  and body with it.
- Setting up takes two steps: point the phone at the TV, then hold it down like a bat.
- The phone finds the TV by itself, and is paired once with the 6-digit code on the TV. After that it
  reconnects by itself.
- The phone buzzes when the ball is hit.

**Done when** the bat on the TV stays within a few degrees of the phone, every real swing is noticed,
lifting the bat back or fidgeting is not taken for a shot, and the phone stays connected however long
the player stands still.

## R4. Running: automatic or your own

- **Auto run:** the batters take the safe runs themselves.
- **Manual run:** tap RUN on the phone (or press volume up) to go, tap again for another run, and tap
  GO BACK (or volume down) before the batters cross. The colour shows whether it is safe.
- Fielders pick up and throw at once, to the end in danger.
- Batters who are short of the crease when the stumps are broken are **run out**.

**Done when** no run happens without a tap in manual, rash running gets batters run out, sensible
running scores, and fielders throw within about a second of picking up.

## R5. Different balls need different strokes

- Hitting straight every time must not always go for 4 or 6.
- Fast, spin, swing, short and yorker balls each suit some strokes and not others. For example, pull
  or cut a short ball, drive a full one, and just keep a yorker out.
- Timing matters, and the captain moves fielders to where you keep scoring.

**Done when** the same straight hit gives a mix of results, the right stroke for the ball scores
clearly more boundaries than the wrong one, and good timing scores clearly more than poor timing.

## R6. Chase a target

- Every match is a chase: a target, a number of balls, a number of wickets.
- The target, runs needed and balls left are always on the TV.
- The over number and its kind of bowling are on the TV during play, such as OVER 2/5 · SPIN.
- The result lists the innings over by over, with the kind of bowling and the runs of each over.
- A quick match can be set to 2, 5 or 10 overs, against easy, medium or hard bowling, at any stadium (R12).

**Done when** every match ends with the right result, harder bowling sets bigger targets, and the
over-by-over list adds up to the score.

## R7. One player or two, batting only

- The computer always bowls and fields.
- **Two players** bat together as partners, one at each end, each with his own phone, chasing one
  target. Either can call the run and either can be run out.
- A second player can join or leave without restarting anything.

**Done when** strike changes follow the laws, both players bat, and a dropped phone pauses the match
and can come back to the same place.

## R8. Field map in the top right corner

- A map of the ground, top right, shows where every fielder stands, live, and where the ball goes.
- The field changes with the bowler and the match.

**Done when** every fielder's dot is where that fielder stands, during the ball and during the
fielding.

## R9. Skills, and checking more than once

- One Claude skill holds these requirements; a separate skill holds the verification.
- Everything is verified several times over with different matches before it is released.

**Done when** `tools/verify/run.sh 3` passes: three full rounds, each with different matches.

## R10. Delivered in the repository, with the apps

- The code goes into this repository through a pull request that is merged to `main`.
- Both apps, TV and phone, are built as APK files and kept in `releases/<version>/`. Older versions
  stay there.
- Both apps are signed with the same key every time, so that an update installs over the old one.

**Done when** the APKs in `releases/` are the version in the source, are signed, and install on the
oldest systems they claim (Fire OS 5 for the TV, Android 5.0 for the phone).

## R11. Levels to move up through

Winning a match opens the next level.

- **12 levels**, from a village green to a grand final. Each has its own ground, side to beat, light,
  pitch, number of overs and target.

  | Level | Ground | Against | Chase | New or different |
  |---|---|---|---|---|
  | 1 | Village Green | Bakers | 10 from 12 | gentle pace |
  | 2 | Mill Meadow | Millers | 12 from 12 | spin |
  | 3 | Orchard End | Farmhands | 13 from 12 | swing |
  | 4 | Station Road | Enginemen | 22 from 18 | short balls |
  | 5 | Harbour Ground | Dockers | 23 from 18 | yorkers |
  | 6 | Clock Tower | Traders | 25 from 18 | sharper fielders |
  | 7 | Bridge Stadium | Ferrymen | 32 from 24 | dry pitch: more turn |
  | 8 | Old Fort | Sentinels | 37 from 24 | green pitch: the ball darts about |
  | 9 | City Stadium | Comets | 39 from 24 | hard pitch: quicker and higher |
  | 10 | Crown Arena | Night Owls | 45 from 30 | all five kinds of bowling |
  | 11 | The Furnace | Ironclads | 46 from 30 | dry pitch at night |
  | 12 | Grand Final | Unbeaten | 48 from 30 | everything |

- Each level is harder than the one before: less time to react, finer timing, better fielders.
- After a win, both the TV and the phone offer NEXT LEVEL. After a defeat or a tie they offer TRY AGAIN.
- Up to **three stars** a level: one for winning, two for the level's own goals, such as "Hit 3 fours"
  or "Win with 2 balls to spare". Stars are for fun. Only winning opens the next level.
- Any level already open can be played again. A worse result never takes stars away.
- Progress is kept on the TV. It works the same for one player and for two partners.
- A quick match, set up as you like, stays available beside the levels.

**Done when** only a win opens the next level, by phone and by TV remote; every level can be won; an
average player wins the first almost always and the last about two times in five; no two levels look
the same; and progress is still there after the TV app is closed.

## R12. Choose the stadium, the time of day and the pitch

For a quick match the player chooses where and when it is played, on the phone or with the TV remote.

- **Stadium:** any of the 12, none of them locked. Each has its own surroundings, crowd and opponents.
- **Time of day:** day, evening, dusk or night. Sky, sunlight and shadows change with it. At dusk and at
  night the floodlights are on and windows are lit. On the small grounds birds sing by day and crickets
  by night.
- **Pitch:** four kinds, which look different and play differently.

  | Pitch | Looks like | What the ball does |
  |---|---|---|
  | True | straw with a little grass | even bounce, fair to bat and ball |
  | Green | mown grass | mostly fast bowling, which darts about after it lands |
  | Dry | cracked, dusty earth | lots of spin, which turns much more |
  | Hard | pale, rolled clay | comes quicker and bounces higher |

- Playing with the turn gives a cleaner hit than playing against it. When it was the pitch that beat the
  batter, the screen says so.
- The target allows for the pitch, so the chase stays fair.
- The phone shows a picture of each stadium at each time of day, and of each pitch. The TV shows the
  ground itself behind the menu.
- The TV remembers the choice. Levels keep their own stadium, time and pitch.

**Done when** all 192 combinations can be chosen, from the phone and with the TV remote; every stadium is
drawn at all four times of day, and no two of them look the same; the four pitches look different and do
what the table says; an average player has about the same chance on each of them; and the choice is
still there after the TV app is closed.

## Not included

- Bowling or fielding by players, playing over the internet, and iPhone.

## What the automatic checks cannot tell

They run the real code of both apps, with a simulated player holding a simulated phone, but not a
real Fire TV or phone. Try these on real devices after each release:

1. The TV app opens and the picture is smooth. It lowers its own resolution on a slow stick.
2. The phone finds the TV and pairs.
3. After pointing and holding down, the bat on the TV follows the phone, and left is left.
4. Ten balls of ordinary swinging: the timing feels fair by about the fifth ball. The game learns the
   TV's delay as you play.
5. Manual running with thumb taps and with the volume keys.
6. Two phones together.
7. Win level 1 and go on to level 2. The new ground should appear within a few seconds. Then close the
   TV app, open it again, and see that level 2 is still open.
8. In a quick match menu, change the stadium, the time and the pitch a few times on the phone. The ground
   on the TV should follow within a few seconds.
