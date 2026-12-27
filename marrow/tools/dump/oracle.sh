#!/usr/bin/env bash
# oracle.sh LANE CLASS [normal|nations]: runs CLASS.java (stdin) inside the original 0.3.8 server on the VPS.
# Every lane has a server folder of its own, so lanes never wait for each other's files. Four servers at most at once.
# Results: orig38-LANE/<folder>/*.tsv, and a copy of oracle/*.tsv in oracle38, which proof.ps1 compares with.
# nations: the nations map in a world of its own that stays; CLASS stops the server itself when it is done.
set -eu
H=$HOME/dev/indcomplex; L=$1; C=$2; W=${3:-flat}; O=$H/orig38-$L; jdk=~/dev/claude-craft/bench/jdk/bin
case "$L$C" in *[!A-Za-z0-9_-]*) echo "bad name"; exit 2;; esac
exec 8> "$H/slots/lane-$L"; flock -n 8 || { echo "orig38-$L is in use by another run"; exit 75; }
if [ ! -d "$O" ]; then
  mkdir -p "$O" && cp -al "$H/orig38/libraries" "$O/" && cp -r "$H/orig38/config" "$H/orig38/defaultconfigs" "$H"/orig38/*.* "$O/"
fi
cd "$O"
rm -rf build cap mods && mkdir -p build/META-INF mods oracle && ln "$H/orig38/mods/ic.jar" mods/ic.jar
cat > "$C.java"
id=$(sed -n 's/^@Mod("\([a-z]*\)").*/\1/p' "$C.java")
cat > build/META-INF/neoforge.mods.toml <<E
modLoader="javafml"
loaderVersion="[1,)"
license="LGPL-3.0-only"
[[mods]]
modId="$id"
version="1"
[[dependencies.$id]]
modId="indcomplex"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="BOTH"
E
cp=$(find libraries mods -name '*.jar' ! -name '*-slim.jar' ! -name '*-unpacked.jar' ! -name '*-extra.jar' ! -name 'server-1.21.1.jar' | tr '\n' ':')
nice -n 15 "$jdk/javac" -nowarn -proc:none -cp "$cp" -d build "$C.java"
(cd build && "$jdk/jar" cf "../mods/$id.jar" .)
type='minecraft\:flat'; gen='{"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:stone","height"\:120},{"block"\:"minecraft\:dirt","height"\:3},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains"}'
[ "$W" = flat ] || { type='minecraft\:normal'; gen='{}'; }
name=cap; view=4; limit=1500
[ "$W" != nations ] || { type='indcomplex\:nations'; name=nations; view=10; limit=36000; }
while :; do
  for s in 1 2 3 4; do
    exec 9> "$H/slots/server$s"
    flock -n 9 && break 2
  done
  sleep 3
done
[ "$(awk '/MemAvailable/{print int($2/1048576)}' /proc/meminfo)" -ge 24 ] || { echo "low memory"; exit 75; }
printf '%s\n' server-ip=127.0.0.1 server-port=$((3870 + s)) online-mode=false level-name=$name level-seed=7 "level-type=$type" \
  "generator-settings=$gen" generate-structures=false spawn-monsters=false spawn-animals=false view-distance=$view \
  simulation-distance=$view max-tick-time=-1 sync-chunk-writes=false > server.properties
mkdir -p logs; rm -f logs/latest.log over; touch start
{
  for _ in $(seq 120); do sleep 1; grep -q 'Done (' logs/latest.log 2>/dev/null && break; done
  if [ "$W" = nations ]; then while [ ! -e over ]; do sleep 5; done; fi
  sleep 5; echo stop; sleep 2
} | { JAVA_TOOL_OPTIONS='-XX:+UnlockDiagnosticVMOptions -XX:-UseLibmIntrinsic -Xss64m' nice -n 15 timeout $limit bash ./run.sh nogui > capture.log 2>&1 || echo "server rc=$?"; touch over; }
grep -aiE "$id|exception|Caused by" capture.log | cut -c1-240 | tail -n 30 || true
find . -path ./libraries -prune -o -name '*.tsv' -newer start -print | sort > written.txt
[ -s written.txt ] || { echo "nothing was written, see orig38-$L/capture.log"; exit 1; }
grep '^./oracle/' written.txt | xargs -r cp -t "$H/oracle38"
xargs wc -l < written.txt | tail -n 80
