#!/bin/sh
# Host test of the Audi card (build/sd_audi) against one car's real lsd.sh, under the unit's shell:
#   docker run --rm --platform linux/amd64 -v "$PWD":/w:ro -v <dir with that car's lsd.sh and jars>:/lsd:ro \
#       mib-unit-sim:3 /bin/unit-ksh /w/tests/test_audi_sd.sh <train> <jar name>
# /lsd holds firmware files, never committed.
SH=${SH:-/bin/unit-ksh}
[ -x "$SH" ] || SH=sh
SRC=$(cd "$(dirname "$0")/.." && pwd)
TRAIN=$1 JARNAME=$2
T=/tmp/audisd.$$
PASS=0 FAILS=0
ok()  { PASS=$((PASS + 1)); }
bad() { FAILS=$((FAILS + 1)); echo "FAIL: $*"; }
D="$T/app/eso/hmi/lsd"
U="$D/jars/MibSettings.jar"
P="$T/card/MibSettings"
E="$T/app/eso/hmi/engdefs/mib-settings.esd"
R="$P/update_result.txt"
setup()
{
    rm -rf "$T"; mkdir -p "$D/jars" "$T/app/eso/hmi/engdefs" "$T/card"
    cp /lsd/lsd.sh "$D/lsd.sh"; cp /lsd/jars/* "$D/jars/"
    cp -r "$SRC/build/sd_audi/." "$T/card/"; chmod -R u+w "$T"
    echo "Current train = '${1:-$TRAIN}'" > "$T/version.txt"
    (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/before"
}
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
same /lsd/lsd.sh "$D/lsd.sh" && ok || bad "lsd.sh untouched"
[ ! -f "$D/jars/MibSettings.mset_new" ] && ok || bad "no temporary file left"
[ -f "$D/mibsettings/apps/mib-cluster-map.msd" ] && [ -f "$D/mibsettings/apps/mib-cluster-map.idx" ] && [ -x "$D/mibsettings/mset.sh" ] && ok || bad "settings list and setter"
grep -q "\"$P/status.sh\"" "$E" && ! grep -q '/fs/sda0' "$E" && ok || bad "menu screen points at this card"
# what the car's own lsd.sh would load from this folder
LOADS=$(grep 'find \$BASE_DIR/lsd/jars' "$D/lsd.sh" | head -1)
[ -n "$LOADS" ] && ok || bad "jar loop in lsd.sh"
files; cp "$T/now" "$T/once"
run install.sh; [ $? -eq 0 ] && files && same_set "$T/once" "$T/now" && ok || bad "install twice = once"
run page.sh off; [ $? -eq 0 ] && [ -f "$D/mibsettings/OFF" ] && grep -q 'MMI settings menu stays factory' "$T/out" && ok || bad "page off"
run install.sh; [ -f "$D/mibsettings/OFF" ] && ok || bad "a reinstall keeps page off"
run page.sh on; [ $? -eq 0 ] && [ ! -f "$D/mibsettings/OFF" ] && ok || bad "page on"
run status.sh; grep -q 'page: on' "$P/status.txt" && grep -q "MibSettings.jar" "$P/status.txt" && ok || bad "status"
run uninstall.sh; [ $? -eq 0 ] && stock && ok || { bad "uninstall gives back exactly the files from before"; }
run uninstall.sh; [ $? -eq 0 ] && stock && ok || bad "uninstall twice"

# refusals: nothing written
for t in MHI2_ER_VWG13_P4521 MHI2_ER_AU57x_K3663 "${TRAIN}0"; do
    setup "$t"; run install.sh; [ $? -ne 0 ] && stock && ok || bad "$t must be refused"
done
setup "${TRAIN}_2"; run install.sh; [ $? -eq 0 ] && ok || bad "train with a variant number"
setup; rm "$P/$JARNAME"; run install.sh; [ $? -ne 0 ] && stock && ok || bad "missing jar"
setup; sed 's/find \$BASE_DIR/ls $BASE_DIR/' /lsd/lsd.sh > "$D/lsd.sh"; (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/before"
run install.sh; [ $? -ne 0 ] && stock && ok || bad "other lsd.sh layout"
setup; echo 'xx de/audi/tghu/settings/hmi/Activator.class xx' > "$D/jars/Other.jar"; (cd "$T/app" && find . -type f -exec cksum {} \;) > "$T/before"
run install.sh; [ $? -ne 0 ] && stock && grep -q 'Other.jar' "$T/out" && ok || bad "another mod on the same screen"

# software update route
setup; swdl
grep -q 'Mode: install' "$R" && grep -q '^MSET_INSTALL_OK' "$R" && ok || { bad "update installs"; cat "$R"; }
[ ! -f "$T/card/Swdlautorun.txt" ] && [ -f "$T/card/_Swdlautorun.txt" ] && ok || bad "autorun off afterwards"
files; cp "$T/now" "$T/once"; touch "$P/CHECK.txt"; swdl
grep -q 'Mode: check' "$R" && files && same_set "$T/once" "$T/now" && ok || bad "CHECK changes nothing"
rm "$P/CHECK.txt"; touch "$P/UNINSTALL.txt"; swdl
grep -q '^MSET_UNINSTALL_OK' "$R" && stock && ok || bad "update uninstalls"
rm -rf "$T"
echo "audi sd $TRAIN: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
