#!/bin/sh
# Host test of system/vw/sd/{install,uninstall}.sh against a real VW lsd.sh, under the
# unit's shell (pdksh 5.2.14) in mibtoolbox's unit_sim image:
#   docker run --rm --platform linux/amd64 -v "$PWD":/w:ro -v <dir with lsd.sh>:/lsd:ro \
#       -v <mibtoolbox scripts>:/cm:ro mib-unit-sim:3 /bin/unit-ksh /w/tests/test_vw_sd.sh
# /lsd/lsd.sh is the unit's own (firmware file, never committed); /cm/lsd_jar.sh is
# mib-cluster-map's jar-line tool, to check both installers live together.
SH=${SH:-/bin/unit-ksh}
[ -x "$SH" ] || SH=sh
SRC=$(cd "$(dirname "$0")/.." && pwd)
T=/tmp/vwsd.$$
PASS=0 FAILS=0
ok()  { PASS=$((PASS + 1)); }
bad() { FAILS=$((FAILS + 1)); echo "FAIL: $*"; }
same_file()
{
    awk 'NR == FNR { a[FNR] = $0; n = FNR; next }
         { if (a[FNR] != $0) d = 1; m = FNR }
         END { if (d || m != n) exit 1 }' "$1" "$2"
}

setup()
{
    rm -rf "$T"; mkdir -p "$T/app/eso/hmi/lsd/jars" "$T/card/MibSettings/apps"
    cp /lsd/lsd.sh "$T/app/eso/hmi/lsd/lsd.sh"
    cp /lsd/lsd.sh "$T/orig.sh"
    cp "$SRC/system/vw/sd/"*.sh "$SRC/system/vw/sd/TRAINS" "$T/card/MibSettings/"
    echo "jar" > "$T/card/MibSettings/MibSettings.jar"
    cp "$SRC/apps/mib-cluster-map.msd" "$T/card/MibSettings/apps/"
    echo 'Current train = "MHI2_ER_VWG13_P4521"' > "$T/version.txt"
}
run() { MSET_TEST_APP="$T/app" MSET_TEST_VERSION="$T/version.txt" $SH "$T/card/MibSettings/$1" > "$T/out" 2>&1; }
L="$T/app/eso/hmi/lsd/lsd.sh"

setup
run install.sh; RC=$?
[ $RC -eq 0 ] && ok || { bad "install rc=$RC"; cat "$T/out"; }
[ "$(grep -c '# mib-settings' "$L")" = 1 ] && ok || bad "one line added"
awk '/# mib-settings$/ { s = 1; next } s && /^\$J9 / { f = 1 } { s = 0 } END { exit f ? 0 : 1 }' "$L" && ok || bad "line directly before the launch line"
[ $(($(wc -l < "$L") - $(wc -l < "$T/orig.sh"))) -eq 1 ] && ok || bad "only one line more"
same_file "$T/orig.sh" "$T/app/eso/hmi/lsd/lsd.sh.before_MibSettings" && ok || bad "backup is the original"
[ -f "$T/app/eso/hmi/lsd/mibsettings/apps/mib-cluster-map.msd" ] && ok || bad "app registered"
grep -q "$T/card/MibSettings/MibSettings.jar" "$L" && ok || bad "line points at the card's jar (path from the script's own folder)"

# the line itself, run by the unit's shell: jar there -> on the path; card out -> not
LINE=$(grep '# mib-settings$' "$L")
OUT=$($SH -c "BOOTCLASSPATH=X; $LINE
echo \"\$BOOTCLASSPATH\"")
[ "$OUT" = "X -Xbootclasspath/p:$T/card/MibSettings/MibSettings.jar" ] && ok || bad "jar present: $OUT"
mv "$T/card/MibSettings/MibSettings.jar" "$T/jar.away"
OUT=$($SH -c "BOOTCLASSPATH=X; $LINE
echo \"\$BOOTCLASSPATH\"")
[ "$OUT" = "X" ] && ok || bad "card out: stock class path: $OUT"
mv "$T/jar.away" "$T/card/MibSettings/MibSettings.jar"

# again: nothing doubled
cp "$L" "$T/after1.sh"
run install.sh
same_file "$L" "$T/after1.sh" && ok || bad "second install changes nothing in lsd.sh"

# mib-cluster-map's lsd_jar.sh still works beside our line
if [ -f /cm/lsd_jar.sh ]; then
    echo jar > "$T/Dummy.jar"
    LSD_JAR_TEST_APP="$T/app" $SH /cm/lsd_jar.sh add Dummy.jar "$T/Dummy.jar" > "$T/cm.out" 2>&1 && ok || { bad "cluster-map add beside ours"; cat "$T/cm.out"; }
    grep -q '# mib-settings$' "$L" && ok || bad "our line kept by cluster-map add"
    LSD_JAR_TEST_APP="$T/app" $SH /cm/lsd_jar.sh remove Dummy.jar > "$T/cm.out" 2>&1 && ok || { bad "cluster-map remove beside ours"; cat "$T/cm.out"; }
    same_file "$L" "$T/after1.sh" && ok || bad "after cluster-map add+remove lsd.sh is as after our install"
fi

run uninstall.sh; RC=$?
[ $RC -eq 0 ] && ok || { bad "uninstall rc=$RC"; cat "$T/out"; }
same_file "$L" "$T/orig.sh" && ok || bad "uninstall gives back the original lsd.sh"
[ ! -d "$T/app/eso/hmi/lsd/mibsettings" ] && ok || bad "registrations removed"
run uninstall.sh; [ $? -eq 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "second uninstall harmless"

# refusals: nothing written
setup; echo 'Current train = "MHI2_ER_VWG11_K3342"' > "$T/version.txt"
run install.sh; RC=$?
[ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && [ ! -f "$T/app/eso/hmi/lsd/lsd.sh.before_MibSettings" ] && ok || bad "other train refused"
setup; rm "$T/card/MibSettings/MibSettings.jar"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "missing jar refused"
setup; sed 's|^\$J9 |#J9 |' "$T/orig.sh" > "$L"; cp "$L" "$T/mod.sh"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/mod.sh" && ok || bad "no launch line refused"
setup; awk '/^\$J9 / && !d { print "BOOTCLASSPATH=\"$BOOTCLASSPATH -Xbootclasspath/p:$BASE_DIR/lsd/jars/pmcp-ui.jar\""; d = 1 } { print }' "$T/orig.sh" > "$L"; cp "$L" "$T/mod.sh"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/mod.sh" && grep -q pmcp-ui "$T/out" && ok || bad "other settings page refused"

rm -rf "$T"
echo "vw sd: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
