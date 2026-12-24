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
    rm -rf "$T"; mkdir -p "$T/app/eso/hmi/lsd/jars" "$T/app/eso/hmi/engdefs" "$T/card/MibSettings/apps" "$T/card/MibSettings/GEM" "$T/card/MibSettings/final"
    cp /lsd/lsd.sh "$T/app/eso/hmi/lsd/lsd.sh"
    cp /lsd/lsd.sh "$T/orig.sh"
    cp "$SRC/system/vw/sd/"*.sh "$SRC/system/vw/sd/TRAINS" "$T/card/MibSettings/"
    echo "jar" > "$T/card/MibSettings/MibSettings.jar"
    cp "$SRC/apps/mib-cluster-map.msd" "$T/card/MibSettings/apps/"
    cp "$SRC/build/mib-cluster-map.idx" "$T/card/MibSettings/apps/"
    cp "$SRC/core/sh/mset.sh" "$T/card/MibSettings/"
    mkdir -p "$T/card/MibSettings/icons"; cp "$SRC/system/vw/sd/icons/tile.png" "$T/card/MibSettings/icons/"
    cp "$SRC/system/vw/sd/GEM/mib-settings.esd" "$T/card/MibSettings/GEM/"
    cp "$SRC/system/vw/sd/final/"*.sh "$T/card/MibSettings/final/"
    # as the unit reports it (#: a car test failed on the exact match)
    echo "Current train = 'MHI2_ER_VWG13_P4521_2'" > "$T/version.txt"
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
MS="$T/app/eso/hmi/lsd/mibsettings"
same_file "$SRC/core/sh/mset.sh" "$MS/mset.sh" && [ -f "$MS/apps/mib-cluster-map.idx" ] && ok || bad "setter and index installed"
[ -s "$MS/tile.png" ] && ok || bad "HOME tile icon installed"
# the installed setter saves into the store named in the index (pointed at a copy here)
mkdir -p "$T/store"; echo "GAL_PLAYER_DECODER=sw" > "$T/store/conf"
sed "s|^store kv .*|store kv $T/store/conf|; s|^remember .*|remember $T/store/owner|; /^remount /d" "$MS/apps/mib-cluster-map.idx" > "$T/idx" && mv "$T/idx" "$MS/apps/mib-cluster-map.idx"
MSET_LOCKDIR="$T" MSET_LOG="$T/msetlog" $SH "$MS/mset.sh" set mib-cluster-map GAL_PLAYER_DECODER hw > "$T/out" 2>&1
grep -q '^GAL_PLAYER_DECODER=hw$' "$T/store/conf" && grep -q '^GAL_PLAYER_DECODER=hw$' "$T/store/owner" && ok || { bad "installed setter saves"; cat "$T/out"; }
MSET_LOCKDIR="$T" MSET_LOG="$T/msetlog" $SH "$MS/mset.sh" set mib-cluster-map CLUSTERMAP_FULL_FRAME 1 > "$T/out" 2>&1
[ $? -ne 0 ] && ! grep -q CLUSTERMAP_FULL_FRAME "$T/store/conf" && ok || bad "install-time setting refused on the unit"
UJ="$T/app/eso/hmi/lsd/jars/MibSettings.jar"
same_file "$T/card/MibSettings/MibSettings.jar" "$UJ" && ok || bad "jar copied to the unit's jars folder"
! grep '# mib-settings$' "$L" | grep -q "$T/card/MibSettings/MibSettings.jar" && ok || bad "line does not load the jar from the card (not mounted at boot)"
! grep '# mib-settings$' "$L" | grep -q -- "-D" && ok || bad "line only adds the jar (no options)"

# the line itself, run by the unit's shell with lsd.sh's BASE_DIR: jar there -> on the path; gone -> not
LINE=$(grep '# mib-settings$' "$L")
OUT=$($SH -c "BASE_DIR=$T/app/eso/hmi; BOOTCLASSPATH=X; $LINE
echo \"\$BOOTCLASSPATH\"")
[ "$OUT" = "X -Xbootclasspath/p:$UJ" ] && ok || bad "jar present: $OUT"
mv "$UJ" "$T/jar.away"
OUT=$($SH -c "BASE_DIR=$T/app/eso/hmi; BOOTCLASSPATH=X; $LINE
echo \"\$BOOTCLASSPATH\"")
[ "$OUT" = "X" ] && ok || bad "jar gone: stock class path: $OUT"
mv "$T/jar.away" "$UJ"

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

# green menu Page off / Page on: only the OFF file beside the apps changes
OFFF="$T/app/eso/hmi/lsd/mibsettings/OFF"
cp "$L" "$T/before_page.sh"
run page_off.sh; [ $? -eq 0 ] && [ -f "$OFFF" ] && grep -q '^MSET_PAGE_OK off' "$T/card/MibSettings/page_result.txt" && ok || { bad "page off"; cat "$T/out"; }
run page_off.sh; [ $? -eq 0 ] && grep -q 'Already off' "$T/out" && ok || bad "page off twice: harmless"
MSET_TEST_APP="$T/app" $SH "$T/card/MibSettings/status.sh" > /dev/null 2>&1; grep -q 'page: OFF' "$T/card/MibSettings/status.txt" && ok || bad "status shows page OFF"
run page_on.sh; [ $? -eq 0 ] && [ ! -f "$OFFF" ] && grep -q '^MSET_PAGE_OK on' "$T/card/MibSettings/page_result.txt" && ok || { bad "page on"; cat "$T/out"; }
same_file "$L" "$T/before_page.sh" && ok || bad "page switch leaves lsd.sh alone"
run page.sh; [ $? -eq 2 ] && ok || bad "page.sh without on/off refused"
run page_off.sh
run uninstall.sh; RC=$?
[ $RC -eq 0 ] && ok || { bad "uninstall rc=$RC"; cat "$T/out"; }
[ ! -f "$OFFF" ] && ok || bad "uninstall removes the page switch too"
[ ! -f "$UJ" ] && ok || bad "uninstall removes the jar from the unit"
same_file "$L" "$T/orig.sh" && ok || bad "uninstall gives back the original lsd.sh"
[ ! -d "$T/app/eso/hmi/lsd/mibsettings" ] && ok || bad "registrations removed"
run uninstall.sh; [ $? -eq 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "second uninstall harmless"

# a unit with the second test build's line (card folder option): replaced by the plain line
setup
awk '/^\$J9 / && !d { print "if [ -f \"$BASE_DIR/lsd/jars/MibSettings.jar\" ]; then BOOTCLASSPATH=\"$BOOTCLASSPATH -Xbootclasspath/p:$BASE_DIR/lsd/jars/MibSettings.jar -Dmibsettings.card=/fs/sda0/MibSettings\"; fi # mib-settings"; d = 1 } { print }' "$T/orig.sh" > "$L"
run install.sh; [ $? -eq 0 ] && [ "$(grep -c '# mib-settings' "$L")" = 1 ] && ! grep -q 'mibsettings.card' "$L" && ok || { bad "upgrade from the card-option line"; cat "$T/out"; }

# a unit with the first test build's line (jar on the card): replaced, not doubled
setup
awk '/^\$J9 / && !d { print "if [ -f \"/fs/sda0/MibSettings/MibSettings.jar\" ]; then BOOTCLASSPATH=\"$BOOTCLASSPATH -Xbootclasspath/p:/fs/sda0/MibSettings/MibSettings.jar\"; fi # mib-settings"; d = 1 } { print }' "$T/orig.sh" > "$L"
run install.sh; [ $? -eq 0 ] && ok || { bad "upgrade install"; cat "$T/out"; }
[ "$(grep -c '# mib-settings' "$L")" = 1 ] && ok || bad "upgrade: one line"
! grep -q '/fs/sda0/MibSettings/MibSettings.jar' "$L" && ok || bad "upgrade: the card-path line is gone"
grep -v '# mib-settings$' "$L" > "$T/rest.sh"; same_file "$T/rest.sh" "$T/orig.sh" && ok || bad "upgrade: nothing else changed"
grep -q 'earlier mib-settings line replaced' "$T/out" && ok || bad "upgrade reported"

# the bare train name is accepted too
setup; echo 'Current train = "MHI2_ER_VWG13_P4521"' > "$T/version.txt"
run install.sh; [ $? -eq 0 ] && ok || { bad "bare train refused"; cat "$T/out"; }

# uninstall leaves no copies behind, unless another mod changed lsd.sh in between
setup; run install.sh; run uninstall.sh
same_file "$L" "$T/orig.sh" && [ ! -f "$L.before_MibSettings" ] && [ ! -f "$L.mset_old" ] && ok || bad "uninstall: no backup copies left"
setup; run install.sh; echo "# other mod" >> "$L"; run uninstall.sh
[ -f "$L.before_MibSettings" ] && grep -q '^# other mod$' "$L" && ok || bad "uninstall: backup and the other mod's line kept"

# a train with its own build (US P3659: MibSettings-p3659.jar), copied to the unit under the usual name
setup; echo "p3659jar" > "$T/card/MibSettings/MibSettings-p3659.jar"
echo "Current train = 'MHI2_US_VWG13_P3659_2'" > "$T/version.txt"
run install.sh; RC=$?
[ $RC -eq 0 ] && same_file "$T/card/MibSettings/MibSettings-p3659.jar" "$T/app/eso/hmi/lsd/jars/MibSettings.jar" \
    && grep -q 'Jar: MibSettings-p3659.jar' "$T/out" && ok || { bad "P3659 gets its own jar (rc=$RC)"; cat "$T/out"; }
grep -c '# mib-settings$' "$L" | grep -q '^1$' && ok || bad "P3659: one jar line"
setup; echo "Current train = 'MHI2_US_VWG13_P3659'" > "$T/version.txt"
run install.sh; RC=$?
[ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && grep -q 'MibSettings-p3659.jar is missing' "$T/out" && ok || bad "P3659 without its jar refused (rc=$RC)"
# SEAT 8" gets the same jar as the Golf
setup; echo "p3659jar" > "$T/card/MibSettings/MibSettings-p3659.jar"
echo "Current train = 'MHI2_ER_SEG11_P4709_1'" > "$T/version.txt"
run install.sh; same_file "$T/card/MibSettings/MibSettings.jar" "$T/app/eso/hmi/lsd/jars/MibSettings.jar" && ok || bad "SEAT gets MibSettings.jar"
# the VWG11 generation gets its own build
for g11 in MHI2_ER_VWG11_K3342_1 MHI2_ER_VWG11_K3332 MHI2_ER_VWG11_P3301 MHI2_ER_SKG11_K3333 MHI2_ER_SKG11_K3343 \
        MHI2_ER_SEG11_P3302_2 MHI2_CN_VW48x_P0627; do
    setup; echo "vwg11jar" > "$T/card/MibSettings/MibSettings-vwg11.jar"
    echo "Current train = '$g11'" > "$T/version.txt"
    run install.sh; RC=$?
    [ $RC -eq 0 ] && same_file "$T/card/MibSettings/MibSettings-vwg11.jar" "$T/app/eso/hmi/lsd/jars/MibSettings.jar" \
        && grep -q 'Jar: MibSettings-vwg11.jar' "$T/out" && ok || { bad "$g11 gets MibSettings-vwg11.jar (rc=$RC)"; cat "$T/out"; }
done
setup; echo "Current train = 'MHI2_ER_SKG11_K3343'" > "$T/version.txt"
run install.sh; RC=$?
[ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && grep -q 'MibSettings-vwg11.jar is missing' "$T/out" && ok || bad "VWG11 without its jar refused (rc=$RC)"
# the older VWG11 trains: not ported, refused
for old in MHI2_ER_VWG11_K2158 MHI2_ER_SKG11_K2129 MHI2_ER_VWG11_K0261; do
    setup; echo "vwg11jar" > "$T/card/MibSettings/MibSettings-vwg11.jar"
    echo "Current train = '$old'" > "$T/version.txt"
    run install.sh; RC=$?
    [ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "$old refused (rc=$RC)"
done
# the Golf still gets MibSettings.jar when another train's jar is on the card too
setup; echo "p3659jar" > "$T/card/MibSettings/MibSettings-p3659.jar"
run install.sh; same_file "$T/card/MibSettings/MibSettings.jar" "$T/app/eso/hmi/lsd/jars/MibSettings.jar" && ok || bad "Golf keeps MibSettings.jar"

# a longer train number is not a variant: refused, nothing written
setup; echo 'Current train = "MHI2_ER_VWG13_P45210"' > "$T/version.txt"
run install.sh; RC=$?
[ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "P45210 must be refused (rc=$RC)"

# refusals: nothing written
setup; echo 'Current train = "MHI2_ER_VWG11_K2158"' > "$T/version.txt"
run install.sh; RC=$?
[ $RC -ne 0 ] && same_file "$L" "$T/orig.sh" && [ ! -f "$T/app/eso/hmi/lsd/lsd.sh.before_MibSettings" ] && ok || bad "other train refused"
setup; rm "$T/card/MibSettings/MibSettings.jar"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/orig.sh" && ok || bad "missing jar refused"
setup; sed 's|^\$J9 |#J9 |' "$T/orig.sh" > "$L"; cp "$L" "$T/mod.sh"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/mod.sh" && ok || bad "no launch line refused"
setup; awk '/^\$J9 / && !d { print "BOOTCLASSPATH=\"$BOOTCLASSPATH -Xbootclasspath/p:$BASE_DIR/lsd/jars/pmcp-ui.jar\""; d = 1 } { print }' "$T/orig.sh" > "$L"; cp "$L" "$T/mod.sh"
run install.sh; [ $? -ne 0 ] && same_file "$L" "$T/mod.sh" && grep -q pmcp-ui "$T/out" && ok || bad "other settings page refused"

# software update route: final/update_run.sh <card> (what finalScript.sh runs on the MMX)
E="$T/app/eso/hmi/engdefs/mib-settings.esd"
R="$T/card/MibSettings/update_result.txt"
swdl() { MSET_TEST_APP="$T/app" MSET_TEST_VERSION="$T/version.txt" $SH "$T/card/MibSettings/final/update_run.sh" "$T/card" HW medium > "$T/out" 2>&1; }
setup; : > "$T/card/Swdlautorun.txt"
swdl
grep -q '^MSET_INSTALL_OK' "$R" && ok || { bad "swdl install"; cat "$R"; }
grep -q 'Mode: install' "$R" && ok || bad "swdl mode install"
[ "$(grep -c '# mib-settings' "$L")" = 1 ] && ok || bad "swdl: one line added"
[ ! -f "$T/card/Swdlautorun.txt" ] && [ -f "$T/card/_Swdlautorun.txt" ] && ok || bad "autorun switched off"
grep -q "\"$T/card/MibSettings/install.sh\"" "$E" && ! grep -q '/fs/sda0' "$E" && ok || bad "menu screen points at this card"
grep -q -- '--- lsd.sh line' "$R" && ok || bad "status in the result"
swdl
[ -f "$T/card/MibSettings/update_result.1.txt" ] && ok || bad "earlier result kept, numbered"
[ "$(grep -c '# mib-settings' "$L")" = 1 ] && ok || bad "second swdl: still one line"
cp "$L" "$T/after1.sh"
touch "$T/card/MibSettings/Check.TXT"
swdl
grep -q 'Mode: check' "$R" && ok || bad "CHECK marker"
same_file "$L" "$T/after1.sh" && ok || bad "CHECK changes nothing"
rm "$T/card/MibSettings/Check.TXT"
cp "$SRC/LICENSE" "$T/card/MibSettings/UNINSTALL.txt.txt"
swdl
grep -q 'Mode: uninstall' "$R" && grep -q '^MSET_UNINSTALL_OK' "$R" && ok || { bad "swdl uninstall"; cat "$R"; }
same_file "$L" "$T/orig.sh" && ok || bad "swdl uninstall gives back the original lsd.sh"
[ ! -f "$E" ] && ok || bad "menu screen removed"
swdl
grep -q 'Mode: uninstall' "$R" && ok || bad "marker still in: uninstall again (harmless)"
rm "$T/card/MibSettings/UNINSTALL.txt.txt"
[ -f "$T/card/MibSettings/uninstall_result.txt" ] && ok || bad "uninstall left its result"
swdl
grep -q 'Mode: install' "$R" && grep -q '^MSET_INSTALL_OK' "$R" && ok || bad "uninstall_result.txt is not an UNINSTALL marker"
setup; echo 'Current train = "MHI2_ER_VWG11_K2158"' > "$T/version.txt"
swdl
grep -q 'FAILED' "$R" && ! grep -q '^MSET_INSTALL_OK' "$R" && same_file "$L" "$T/orig.sh" && [ ! -f "$E" ] && ok || bad "swdl: other train refused, nothing written"

# Skoda trains get the picture tile (#349), the others keep the rocket
setup; cp "$SRC/system/vw/sd/icons/tile_skoda.png" "$T/card/MibSettings/icons/"
run install.sh
same_file "$SRC/system/vw/sd/icons/tile.png" "$MS/tile.png" && ok || bad "VW keeps the rocket tile"
setup; cp "$SRC/system/vw/sd/icons/tile_skoda.png" "$T/card/MibSettings/icons/"
echo "Current train = 'MHI2_ER_SKG13_P4526'" > "$T/version.txt"
run install.sh
same_file "$SRC/system/vw/sd/icons/tile_skoda.png" "$MS/tile.png" && ok || { bad "Skoda gets the picture tile"; cat "$T/out"; }

rm -rf "$T"
echo "vw sd: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
