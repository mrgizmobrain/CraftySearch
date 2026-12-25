#!/bin/bash
# Plays the in-game tests (docs/testing.md) in four game clients side by side, a quarter of the cases in each.
#   tools/game-tests.sh                        all cases
#   tools/game-tests.sh "a drag"               only cases with that in their name; "a drag|a held" for either
#   SUITES=speed CLIENTS=1 tools/game-tests.sh the measurements, with the computer to themselves
#   REPEAT=5 tools/game-tests.sh "a drag"      every client plays them all, five times: for a case that only fails now and then
#   MODS=run/mods tools/game-tests.sh          with the mods in that folder as well, set up as in the config folder beside it
# In a new checkout, run "gradlew runClientGameTest -Ponly=none" once before: that's when Loom writes down how the
# game is started. After that, the script compiles the mod and its tests itself.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
W="$(cygpath -w "$ROOT")"
JDK="${JDK:-$USERPROFILE/.jdks/ms-25.0.4.1}"
# Each takes about 1.4 GB of memory.
CLIENTS="${CLIENTS:-4}"
start=$(date +%s)
cd "$ROOT" || exit 1
JAVA_HOME="$JDK" ./gradlew.bat gametestClasses -q 2>&1 | grep -vE "^WARNING: (A restricted|java\.lang|Restricted|Use --enable)|^\s*$"
[ "${PIPESTATUS[0]}" = 0 ] || { echo "It doesn't compile."; exit 1; }
OUT="$ROOT/build/run/gameTests"
pids=()
for part in $(seq 1 "$CLIENTS"); do
  dir="$OUT/$part"
  share="$part/$CLIENTS"; [ -n "$REPEAT" ] && share=1/1
  rm -rf "$dir" "$dir.log" "$dir.exit"; mkdir -p "$dir"
  if [ -n "$MODS" ]; then
    mkdir "$dir/mods"; cp "$MODS"/*.jar "$dir/mods/"
    [ -d "$MODS/../config" ] && cp -r "$MODS/../config" "$dir/config" && rm -f "$dir"/config/craftysearch-*.json
  fi
  ( cd "$dir" && timeout -k 5 "${LIMIT:-420}" "$JDK/bin/java.exe" -Xmx1400m \
      -Dfabric.client.gametest "-Dfabric.client.gametest.testModResourcesPath=$W\\src\\gametest\\resources" \
      "-Dfabric.dli.config=$W\\.gradle\\loom-cache\\launch.cfg" -Dfabric.dli.env=client \
      -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotClient \
      "-Dcraftysearch.test.suites=${SUITES:-server,client,safety}" "-Dcraftysearch.test.only=$1" \
      "-Dcraftysearch.test.part=$share" "-Dcraftysearch.test.times=${REPEAT:-1}" \
      "@$W\\build\\loom-cache\\argFiles\\runClientGameTest" -XX:StackShadowPages=32 --sun-misc-unsafe-memory-access=allow \
      --enable-native-access=ALL-UNNAMED -Dfile.encoding=UTF-8 -Duser.country=US -Duser.language=en \
      net.fabricmc.devlaunchinjector.Main > "$OUT/$part.log" 2>&1; echo $? > "$OUT/$part.exit" ) &
  pids+=($!)
done
wait "${pids[@]}"
failed=0
played=0
for part in $(seq 1 "$CLIENTS"); do
  log="$OUT/$part.log"; code=$(cat "$OUT/$part.exit")
  # Some versions colour their log.
  sed -i 's/\x1b\[[0-9;]*m//g' "$log"
  passes=$(grep -c '\[test\] PASS' "$log"); fails=$(grep -c '\[test\] FAIL' "$log")
  echo "client $part: exit $code, $passes passed, $fails failed ($log)"
  grep -hE '\[test\] FAIL|\[time\]' "$log" | sed -E 's/^\[[0-9:]+\] \[[^]]*\] \([^)]*\) //' | cut -c1-260
  [ "$code" = 0 ] || failed=1
  played=$((played + passes + fails))
done
[ "$played" -gt 0 ] || { echo "No case has \"$1\" in its name."; failed=1; }
echo "took $(( $(date +%s) - start )) s"
exit $failed
