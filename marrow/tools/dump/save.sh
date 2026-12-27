#!/usr/bin/env bash
# save.sh: builds IcSave against the original mod and leaves it in mods/icsave.jar (never shipped).
set -eu
cd ~/dev/indcomplex/orig
jdk=~/dev/claude-craft/bench/jdk/bin
[ "$(awk '/MemAvailable/{print int($2/1048576)}' /proc/meminfo)" -ge 24 ] || { echo "low memory"; exit 75; }
rm -rf savebuild && mkdir -p savebuild/META-INF
cat > savebuild/META-INF/neoforge.mods.toml <<'E'
modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="icsave"
version="1"
[[dependencies.icsave]]
modId="indcomplex"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="BOTH"
E
cp=$(find libraries mods -name '*.jar' ! -name '*-slim.jar' ! -name '*-unpacked.jar' ! -name '*-extra.jar' ! -name 'server-1.21.1.jar' | tr '\n' ':')
nice -n 15 "$jdk/javac" -nowarn -proc:none -cp "$cp" -d savebuild IcSave.java
(cd savebuild && "$jdk/jar" cf ../mods/icsave.jar .)
echo built icsave.jar
