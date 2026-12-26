#!/bin/sh
# Host test of the Audi A6/A7 C7.5 card (build/sd_audi_old) against one car's real lsd.sh, under the unit's shell:
#   docker run --rm --platform linux/amd64 -v "$PWD":/w:ro -v <dir with that car's lsd.sh and jars/>:/lsd:ro \
#       [-v <mib-cluster-map's scripts folder>:/cm:ro] mib-unit-sim:3 /bin/unit-ksh /w/tests/test_audi_old_sd.sh <train>
# /lsd holds firmware files, never committed.
SH=${SH:-/bin/unit-ksh}
[ -x "$SH" ] || SH=sh
SRC=$(cd "$(dirname "$0")/.." && pwd)
TRAIN=$1 JARNAME=MibSettings.jar
T=/tmp/audioldsd.$$
PASS=0 FAILS=0
ok()  { PASS=$((PASS + 1)); }
bad() { FAILS=$((FAILS + 1)); echo "FAIL: $*"; }
D="$T/app/eso/hmi/lsd"
U="$D/jars/MibSettings.jar"
P="$T/card/MibSettings"
B="$D/lsd.sh.before_MibSettings"
E="$T/app/eso/hmi/engdefs/mib-settings.esd"
R="$P/update_result.txt"
setup()
{
    rm -rf "$T"; mkdir -p "$D/jars" "$T/app/eso/hmi/engdefs" "$T/card"
    cp /lsd/lsd.sh "$D/lsd.sh"; cp /lsd/jars/* "$D/jars/"
    cp -r "$SRC/build/sd_audi_old/." "$T/card/"; chmod -R u+w "$T"
    echo "Current train = '${1:-$TRAIN}'" > "$T/version.txt"
    (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/before"
}
again() { (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/before"; }
# The six lines mib-cluster-map 1.2.24 has in this lsd.sh, as reported from a car (K3663, December 2026)
clustermap()
{
    awk '$0 == "BOOTCLASSPATH=\"$BOOTCLASSPATH:$LSD_DIR/lsd.jxe\"" {
            n = split("NavActiveIgnore ClusterMapWheelZoom ClusterMapStart ClusterMapSpeed ClusterMapAaTouch ClusterMapSoftkeys", a, " ")
            for (i = 1; i <= n; i++) print "BOOTCLASSPATH=\"$BOOTCLASSPATH:/eso/hmi/lsd/jars/" a[i] ".jar\"" }
         { print }' /lsd/lsd.sh > "$D/lsd.sh"
    again
}
# The class path the car would start with: lsd.sh's own lines, run with /eso being this copy
classpath()
{
    rm -f /eso; ln -s "$T/app/eso" /eso
    { grep '^export LSD_DIR=' "$D/lsd.sh"; grep 'BOOTCLASSPATH=' "$D/lsd.sh" | grep -v '^#'; echo 'echo "$BOOTCLASSPATH"'; } > "$T/cp.sh"
    BOOTCLASSPATH= $SH "$T/cp.sh" | awk '{ n = split($0, p, ":"); for (i = 1; i <= n; i++) if (p[i] != "") print p[i] }'
}
loads() { classpath | awk '/MibSettings.jar$/ { a = NR; n++ } $0 == "/ifs/lsd.jxe" { b = NR } END { exit (n == 1 && b && a == b - 1) ? 0 : 1 }'; }
# the image has no sort/cmp/diff, like the unit: lists are compared as sets, files by checksum (image only)
same_set()
{
    awk 'NR == FNR { a[$0] = 1; n++; next }
         { if (!($0 in a)) { d = 1; print "differs: " $0 } m++ }
         END { if (d || m != n || n == 0) exit 1 }' "$1" "$2"
}
same() { [ "$(cksum < "$1")" = "$(cksum < "$2")" ]; }
files() { (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/now"; }
stock() { files; same_set "$T/before" "$T/now"; }
run() { MSET_TEST_APP="$T/app" MSET_TEST_VERSION="$T/version.txt" $SH "$P/$1" $2 > "$T/out" 2>&1; }
swdl() { MSET_TEST_APP="$T/app" MSET_TEST_VERSION="$T/version.txt" $SH "$P/final/update_run.sh" "$T/card" HW medium > "$T/out" 2>&1; }

# programs these units don't have (the image has some of them, so only this would notice)
setup
grep -vE '^[[:space:]]*#' "$P"/*.sh "$P"/final/*.sh | grep -wE 'cksum|cmp|diff|sort|digest|printf|cut|md5|sha1sum|stat|which' > "$T/out" && { bad "program the unit lacks"; cat "$T/out"; } || ok

run install.sh; [ $? -eq 0 ] && grep -q '^MSET_INSTALL_OK' "$T/out" && ok || { bad install; cat "$T/out"; }
same "$P/$JARNAME" "$U" && ok || bad "this car's jar, byte for byte"
loads && ok || { bad "the car's class path has our jar once, right before lsd.jxe"; classpath; }
grep -v '# mib-settings$' "$D/lsd.sh" > "$T/rest"; same "$T/rest" /lsd/lsd.sh && ok || bad "one line added to lsd.sh, nothing else changed"
[ -x "$D/lsd.sh" ] && ok || bad "lsd.sh can be run"
same "$B" /lsd/lsd.sh && ok || bad "backup of lsd.sh"
rm "$U"; classpath | grep -q MibSettings && bad "without the jar the line must do nothing" || ok
cp "$P/$JARNAME" "$U"
[ ! -f "$U.mset_new" ] && [ ! -f "$D/lsd.sh.mset_new" ] && ok || bad "no temporary file left"
[ -f "$D/mibsettings/apps/mib-cluster-map.msd" ] && [ -f "$D/mibsettings/apps/mib-cluster-map.idx" ] && [ -x "$D/mibsettings/mset.sh" ] && ok || bad "settings list and setter"
grep -q "\"$P/status.sh\"" "$E" && ! grep -q '/fs/sda0' "$E" && ok || bad "menu screen points at this card"
files; cp "$T/now" "$T/once"
run install.sh; [ $? -eq 0 ] && files && same_set "$T/once" "$T/now" && ok || bad "install twice = once"
run page.sh off; [ $? -eq 0 ] && [ -f "$D/mibsettings/OFF" ] && grep -q 'Setup MMI list stays factory' "$T/out" && ok || bad "page off"
run install.sh; [ -f "$D/mibsettings/OFF" ] && ok || bad "a reinstall keeps page off"
run page.sh on; [ $? -eq 0 ] && [ ! -f "$D/mibsettings/OFF" ] && ok || bad "page on"
run status.sh; grep -q 'page: on' "$P/status.txt" && grep -q "MibSettings.jar" "$P/status.txt" && ok || bad "status"
run uninstall.sh; [ $? -eq 0 ] && stock && ok || { bad "uninstall gives back exactly the files from before"; }
run uninstall.sh; [ $? -eq 0 ] && stock && ok || bad "uninstall twice"

# refusals: nothing written
for t in MHI2_ER_VWG13_P4521 MHI2_ER_AU37x_P5089 "${TRAIN}0"; do
    setup "$t"; run install.sh; [ $? -ne 0 ] && stock && ok || bad "$t must be refused"
done
setup "${TRAIN}_2"; run install.sh; [ $? -eq 0 ] && ok || bad "train with a variant number"
setup; rm "$P/$JARNAME"; run install.sh; [ $? -ne 0 ] && stock && ok || bad "missing jar"
setup; grep -v 'LSD_DIR/lsd.jxe"$' /lsd/lsd.sh > "$D/lsd.sh"; again
run install.sh; [ $? -ne 0 ] && stock && ok || bad "lsd.sh without the lsd.jxe line"
setup; sed 's/-Xbootclasspath:/-Xbootclasspath\/p:/' /lsd/lsd.sh > "$D/lsd.sh"; again
run install.sh; [ $? -ne 0 ] && stock && ok || bad "other lsd.sh layout"
setup; echo 'xx de/audi/tghu/settings/hmi/Activator.class xx' > "$D/jars/Other.jar"; again
run install.sh; [ $? -ne 0 ] && stock && grep -q 'Other.jar' "$T/out" && ok || bad "another mod on the same screen"

# beside mib-cluster-map: its lines stay, in place, and both can go in either order
setup; clustermap; cp "$D/lsd.sh" "$T/cm.sh"
run install.sh; [ $? -eq 0 ] && loads && ok || { bad "install beside mib-cluster-map"; cat "$T/out"; }
grep -v '# mib-settings$' "$D/lsd.sh" > "$T/rest"; same "$T/rest" "$T/cm.sh" && ok || bad "mib-cluster-map's lines unchanged"
grep -v ClusterMapSpeed "$D/lsd.sh" > "$T/x"; cat "$T/x" > "$D/lsd.sh"; grep -v ClusterMapSpeed "$T/cm.sh" > "$T/cm2.sh"
run uninstall.sh; [ $? -eq 0 ] && same "$D/lsd.sh" "$T/cm2.sh" && [ -f "$B" ] && ok || bad "uninstall after mib-cluster-map took a line out: backup kept, only our line gone"
run install.sh; [ $? -eq 0 ] && loads && same "$B" "$T/cm.sh" && ok || bad "install again keeps the first backup"
if [ -f /cm/lsd_jar.sh ]; then
    # mib-cluster-map's own script, on an lsd.sh that has our line
    setup; run install.sh; echo x > "$T/Test.jar"
    LSD_JAR_TEST_APP="$T/app" $SH /cm/lsd_jar.sh add Test.jar "$T/Test.jar" > "$T/out" 2>&1 && classpath | grep -q Test.jar && loads_any=1 || loads_any=0
    [ $loads_any -eq 1 ] && classpath | grep -q MibSettings.jar && ok || { bad "mib-cluster-map adds a jar after us"; cat "$T/out"; }
    LSD_JAR_TEST_APP="$T/app" $SH /cm/lsd_jar.sh remove Test.jar > "$T/out" 2>&1 && loads && ok || { bad "and takes it out again"; cat "$T/out"; }
    run uninstall.sh; [ $? -eq 0 ] && same "$D/lsd.sh" /lsd/lsd.sh && ok || bad "then we go"
else
    bad "mib-cluster-map's scripts are not mounted at /cm"
fi

# a page from an earlier test card is replaced, with its definition, and stays one line in lsd.sh
setup; clustermap; run install.sh; I="$D/mibsettings/apps/mib-cluster-map"
echo old > "$U"; echo old > "$I.msd"; echo old > "$I.idx"
run install.sh; [ $? -eq 0 ] && same "$P/$JARNAME" "$U" && same "$P/apps/mib-cluster-map.msd" "$I.msd" &&
    same "$P/apps/mib-cluster-map.idx" "$I.idx" && loads && ok || { bad "installing over an older page"; cat "$T/out"; }
# software update route
setup; swdl
grep -q 'Mode: install' "$R" && grep -q '^MSET_INSTALL_OK' "$R" && ok || { bad "update installs"; cat "$R"; }
[ ! -f "$T/card/Swdlautorun.txt" ] && [ -f "$T/card/_Swdlautorun.txt" ] && ok || bad "autorun off afterwards"
files; cp "$T/now" "$T/once"; touch "$P/CHECK.txt"; swdl
grep -q 'Mode: check' "$R" && files && same_set "$T/once" "$T/now" && ok || bad "CHECK changes nothing"
rm "$P/CHECK.txt"; touch "$P/UNINSTALL.txt"; swdl
grep -q '^MSET_UNINSTALL_OK' "$R" && stock && ok || bad "update uninstalls"
rm -rf "$T"
rm -f /eso
echo "audi c7.5 sd $TRAIN: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
