#!/bin/bash
# Checks both apps against requirement.md, several times over with different random matches.
#
#   tools/verify/run.sh [rounds] [first_seed]      everything; about 10 minutes a round
#   tools/verify/run.sh quick                      one short round without pictures or full matches
#   tools/verify/run.sh phones                     draw every phone screen, to look at
#   tools/verify/run.sh stills                     remake the phone's pictures, the icons and the TV banner
#   tools/verify/run.sh film [seed balls skip]     a preview film of a match (needs ffmpeg; slow)
#   tools/verify/run.sh levels                     a preview film of all the levels (the same)
#   tools/verify/run.sh places                     a preview film of stadiums, times of day and pitches (the same)
#
# Runs the apps' real code on a desktop Java: only Android itself is replaced (stubs/), with
# software OpenGL ES 2 underneath (native/). Pictures land in build/verify/ for a person to look at.
#
# Needs: JDK 17 or newer, gcc, libegl1-mesa-dev, libgles2-mesa-dev, unzip.
#   apt-get install -y default-jdk gcc libegl1-mesa-dev libgles2-mesa-dev unzip
# With an API 23 android.jar (ANDROID_JAR, or the google-android-platform-23-installer package)
# it also compiles both apps against real Android; with releases/ present it inspects the APKs.
set -uo pipefail
cd "$(dirname "$0")/../.."
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS= LIBGL_ALWAYS_SOFTWARE=1
V=tools/verify OUT=build/verify
ROUNDS=${1:-3} SEED=${2:-1} QUICK= MAKE=
case "$ROUNDS" in
    quick) QUICK=1 ROUNDS=1 ;;
    phones | stills | film | levels | places) MAKE=$ROUNDS; shift ;;
    *[!0-9]* | 0) echo "usage: see the top of this script"; exit 2 ;;
esac
rm -rf "$OUT" && mkdir -p "$OUT/stubs" "$OUT/app" "$OUT/log"
quiet() { grep -v "^Picked up\|^Note:" || true; }
fail=0

echo "== building"
[ -f boundary/assets/fonts/Inter-Bold.ttf ] || bash tools/get_fonts.sh >/dev/null
J=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
gcc -O2 -shared -fPIC -I"$J/include" -I"$J/include/linux" -o "$OUT/libgles.so" $V/native/gles_jni.c -lEGL -lGLESv2 || exit 1
javac -d "$OUT/stubs" $(find $V/stubs -name '*.java') 2>&1 | quiet
javac --release 8 -Xlint:-options -cp "$OUT/stubs" -d "$OUT/app" $(find boundary/src boundary-remote/src -name '*.java') 2>&1 | quiet
javac -cp "$OUT/stubs:$OUT/app" -d "$OUT/app" $V/src/*.java 2>&1 | quiet
[ -f "$OUT/app/AppTest.class" ] || { echo "did not compile"; exit 1; }

draw() { java "$@" 2> >(quiet >&2); }
GL=(-Dgles.lib="$PWD/$OUT/libgles.so" -cp "$OUT/stubs:$OUT/app")
if [ "$MAKE" = phones ]; then
    mkdir -p "$OUT/phones" && draw "${GL[@]}" Phones "$OUT/phones" 585 1266 && echo "See $OUT/phones/"
    exit
elif [ "$MAKE" = stills ]; then
    javac -cp "$OUT/stubs:$OUT/app" -d "$OUT/app" tools/art/Stills.java 2>&1 | quiet
    still() { local n=$1; shift; draw -Dss=2 -Dstay=true "${GL[@]}" Stills "$OUT/$n.png" "$@"; }
    # name, width, height, seconds, seed, camera xyz, looking at xyz, field of view
    still home   720 1560 3 1  0.90 8.20 27.00   0.00 6.60 -10.0  76
    still stance 720 1560 3 1  2.15 1.02  6.35  -0.32 0.62   8.9  62
    still bat    720 1560 3 1  1.25 1.30 12.90  -0.42 1.05   7.6  66
    still banner 1280 720 3 1 -1.75 0.92  5.55   1.02 0.96   8.9  34
    javac -cp "$OUT/stubs:$OUT/app" -d "$OUT/app" tools/art/Grounds.java 2>&1 | quiet
    mkdir -p "$OUT/cards" && draw "${GL[@]}" Grounds "$OUT/cards" 800 340 && python3 tools/art/build_cards.py "$OUT/cards" || exit 1
    for n in home stance bat; do
        python3 -c "import sys; from PIL import Image; Image.open(sys.argv[1]).convert('RGB').save(sys.argv[2], quality=84, optimize=True)" "$OUT/$n.png" "boundary-remote/assets/img/$n.jpg"
    done
    python3 tools/art/build_icons.py "$OUT/banner.png" && echo "Pictures, icons and banner remade"
    exit
elif [ -n "$MAKE" ]; then
    if [ "$MAKE" = film ]; then what=(shoot "${1:-298}" "${2:-0}" "$OUT/events.txt" "${3:-2}"); else what=("$MAKE" "$OUT/events.txt"); fi
    draw -Dss=2 "${GL[@]}" Film "${what[@]}" |
        ffmpeg -y -hide_banner -loglevel error -f rawvideo -pix_fmt rgb24 -s 1620x720 -r 30 -i - -c:v libx264 -crf 14 -pix_fmt yuv420p "$OUT/picture.mp4"
    python3 $V/film_sound.py "$OUT/picture.mp4" "$OUT/events.txt" "$OUT/preview.mp4" && echo "See $OUT/preview.mp4"
    exit
fi

check() { # name, command...: a plain yes/no check
    local n=$1; shift
    if "$@" >"$OUT/log/check.txt" 2>&1; then echo "  ok    $n"; else echo "  FAIL  $n"; sed 's/^/          /' "$OUT/log/check.txt" | head -12; fail=1; fi
}
echo "== the two apps fit together"
check "R3   both apps speak the same protocol" cmp <(tail -n +2 boundary/src/com/example/boundary/Protocol.java) <(tail -n +2 boundary-remote/src/com/example/boundaryremote/Protocol.java)
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
if [ -f "$JAR" ]; then
    for p in boundary boundary-remote; do
        mkdir -p "$OUT/real/$p"
        check "R10  $p compiles against real Android" bash -c "javac --release 8 -Xlint:-options -cp '$JAR' -d '$OUT/real/$p' \$(find $p/src -name '*.java') 2>&1 | grep 'error' && exit 1 || exit 0"
    done
fi

run() { # name, class and arguments
    local n=$1; shift
    timeout 900 java -Dgles.lib="$PWD/$OUT/libgles.so" -cp "$OUT/stubs:$OUT/app" "$@" >"$OUT/log/$n.txt" 2>&1
    [ $? -eq 0 ] || touch "$OUT/log/$n.failed"
}
show() {
    for n in "$@"; do
        quiet < "$OUT/log/$n.txt"
        [ -f "$OUT/log/$n.failed" ] && fail=1
    done
}
for ((r = 0; r < ROUNDS; r++)); do
    s=$((SEED + r * 7))
    echo; echo "== round $((r + 1)) of $ROUNDS (seed $s)"
    run "bat$s" BatTest $s; show "bat$s"
    run "engine$s" EngineTest $s; show "engine$s"
    run "levels$s" LevelTest $s; show "levels$s"
    run "places$s" PlaceTest $s; show "places$s"
    run "pages$s" PageTest $s; show "pages$s"
    run "link$s" LinkTest $s; show "link$s"
    [ -n "$QUICK" ] && continue
    mkdir -p "$OUT/look$s" "$OUT/app$s"
    # real-time matches barely use the processor, so they run side by side
    run "one$s" MatchTest one $s & run "partners$s" MatchTest partners $s & run "compass$s" MatchTest compass $s 24 & run "still$s" MatchTest still $s & wait
    show "one$s" "partners$s" "compass$s" "still$s"
    run "apps$s" AppTest "$OUT/app$s" $s; show "apps$s"
    run "look$s" LookTest "$OUT/look$s" $s; show "look$s"
done

R=$(ls -d releases/v* 2>/dev/null | sort -V | tail -1)
if [ -n "$R" ] && command -v aapt2 >/dev/null && command -v apksigner >/dev/null; then
    echo; echo "== APKs in $R"
    for p in "boundary-tv boundary" "boundary-remote boundary-remote"; do
        set -- $p
        A=$R/$1.apk; M=$2/AndroidManifest.xml
        want=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' $M)
        check "R10  $1.apk is version $want" bash -c "aapt2 dump badging $A | grep -q \"versionName='$want'\""
        check "R10  $1.apk is signed and installable on its oldest Android" bash -c "apksigner verify --min-sdk-version \$(sed -n 's/.*minSdkVersion=\"\([0-9]*\)\".*/\1/p' $M) $A && zipalign -c 4 $A"
        check "R10  $1.apk has a launcher entry" bash -c "aapt2 dump badging $A | grep -q launchable-activity"
        check "R10  $1.apk contains everything in $2/assets" bash -c "cd $2 && find assets -type f | sort > ../$OUT/want.txt && unzip -Z1 ../$A 'assets/*' | sort > ../$OUT/have.txt && cmp ../$OUT/want.txt ../$OUT/have.txt"
    done
fi

echo
echo "== what was checked, by requirement"
cat "$OUT"/log/*.txt | grep -oE "^  (ok|FAIL) +R[0-9]+" | awk '{k=$2; if ($1=="ok") a[k]++; else b[k]++; s[k]=1} END {for (k in s) printf "  %-4s %d passed, %d failed\n", k, a[k], b[k]}' | sort -V
if [ $fail -eq 0 ]; then echo "ALL CHECKS PASSED ($ROUNDS rounds). Pictures to look at: $OUT/look*/ and $OUT/app*/"; else echo "SOME CHECKS FAILED: see FAIL lines above"; exit 1; fi
