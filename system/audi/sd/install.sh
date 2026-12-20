#!/bin/sh
# mib-settings Audi test build: add "Add-on settings" to the MMI settings menu.
#
# These units load every jar in lsd/jars by themselves, before the factory menu software, so
# one file is copied there and lsd.sh is not touched. Removing that file is the whole way back.
# Rule: check -> write -> read back. Nothing is written until every check has passed.
# The unit's shell is pdksh 5.2.14: no set -e, no cmp/diff.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/install_result.txt"
# tests/test_audi_sd.sh sets MSET_TEST_APP (a copy, no mounts) and MSET_TEST_VERSION
APP=${MSET_TEST_APP:-/mnt/app}
app_rw() { [ -n "${MSET_TEST_APP:-}" ] || mount -uw $APP; }
app_ro() { [ -n "${MSET_TEST_APP:-}" ] || mount -ur $APP 2>/dev/null; }
LSD_DIR=$APP/eso/hmi/lsd
LSD=$LSD_DIR/lsd.sh
UNIT_JAR=$LSD_DIR/jars/MibSettings.jar
NEW_JAR=$LSD_DIR/jars/MibSettings.mset_new
MSET=$LSD_DIR/mibsettings
APPS=$MSET/apps
ESD_SRC=$HERE/GEM/mib-settings.esd
ENGDEFS=$APP/eso/hmi/engdefs
ESD=$ENGDEFS/mib-settings.esd
WRITABLE=0
say() { echo "$*"; echo "$*" >> "$RESULT"; }
done_ro() { if [ "$WRITABLE" -eq 1 ]; then rm -f "$NEW_JAR"; app_ro; fi; }
fail() { say "FAILED: $*"; say "Nothing more was changed."; done_ro; exit 1; }
same_file()
{
    awk 'NR == FNR { a[FNR] = $0; n = FNR; next }
         { if (a[FNR] != $0) d = 1; m = FNR }
         END { if (d || m != n) exit 1 }' "$1" "$2"
}
same_jar()
{
    # these units have no cksum/cmp/digest: the size, then the content line by line
    [ "$(wc -c < "$1")" -eq "$(wc -c < "$2")" ] && same_file "$1" "$2"
}

# the card is read-only when this runs from the green menu
if [ -z "${MSET_TEST_APP:-}" ] && [ ! -w "$HERE" ]; then mount -uw "${HERE%/*}" 2>/dev/null; fi
: > "$RESULT"
say "mib-settings install (Audi test build)  $(date 2>/dev/null)"
say "Card folder: $HERE"

# ---- checks (nothing written yet) ----
TRAIN=unknown
for f in ${MSET_TEST_VERSION:-/net/rcc/dev/shmem/version.txt /dev/shmem/version.txt}; do
    if [ -r "$f" ]; then
        TRAIN=$(grep "Current train" "$f" | sed 's/Current train = //' | sed -e 's|["'"'"']||g' | sed 's/\r//')
        break
    fi
done
say "Train: $TRAIN"
JAR=
while read -r T J; do
    case "$T" in ''|'#'*) continue ;; esac
    case "$TRAIN" in "$T"|"$T"_[0-9]*) JAR=$HERE/$J ;; esac
done < "$HERE/TRAINS"
[ -n "$JAR" ] || fail "this build is made for the trains in TRAINS only. Yours is $TRAIN."
[ -s "$JAR" ] || fail "${JAR##*/} is missing from $HERE"
[ -r "$LSD" ] || fail "missing $LSD"
grep -q 'find \$BASE_DIR/lsd/jars' "$LSD" || fail "lsd.sh does not load lsd/jars by itself (not the Audi layout)"
[ -d "$LSD_DIR/jars" ] || fail "missing $LSD_DIR/jars"
# another mod's jar with the same factory class would fight with ours: which one counts is chance
for j in "$LSD_DIR"/jars/*.jar "$LSD_DIR"/jars/*.zip; do
    [ -f "$j" ] || continue
    [ "$j" = "$UNIT_JAR" ] && continue
    if grep 'de/audi/tghu/settings/hmi/Activator.class' "$j" > /dev/null 2>&1; then
        fail "${j##*/} also replaces the MMI settings screen. Remove it first."
    fi
done
# room for a full second copy while the old jar is still there, the small files, and some to spare
NEED_KB=$(( ($(wc -c < "$JAR") + 1023) / 1024 + 256 ))
FREE_KB=$(df -k "$LSD_DIR/jars" 2>/dev/null | awk 'NR == 2 { print $4 }')
case "$FREE_KB" in ''|*[!0-9]*) FREE_KB= ;; esac
if [ -n "$FREE_KB" ] && [ "$FREE_KB" -lt "$NEED_KB" ]; then
    fail "not enough room in $LSD_DIR/jars (${FREE_KB} KB free, needs $NEED_KB KB)"
fi

# ---- write ----
app_rw || fail "could not make $APP writable"
WRITABLE=1
# the small files first and the jar last: the page never runs without them
mkdir -p "$APPS" || fail "could not create $APPS"
for m in "$HERE"/apps/*.msd "$HERE"/apps/*.idx; do
    [ -f "$m" ] || continue
    cp "$m" "$APPS/" && same_file "$m" "$APPS/${m##*/}" || fail "could not copy $m"
    case "$m" in *.msd) say "Registered: ${m##*/}" ;; esac
done
if [ -f "$HERE/mset.sh" ]; then
    cp "$HERE/mset.sh" "$MSET/mset.sh.mset_new" && same_file "$HERE/mset.sh" "$MSET/mset.sh.mset_new" &&
        mv -f "$MSET/mset.sh.mset_new" "$MSET/mset.sh" ||
        { rm -f "$MSET/mset.sh.mset_new"; fail "could not install the setter mset.sh"; }
    chmod 755 "$MSET/mset.sh" 2>/dev/null
    say "Setter: $MSET/mset.sh (the page can save)"
fi
if [ -f "$ESD_SRC" ] && [ -d "$ENGDEFS" ]; then
    sed "s|\"/fs/sda0/MibSettings/|\"$HERE/|g" "$ESD_SRC" > "$ESD.mset_new" || fail "could not write $ESD.mset_new"
    if grep -q "\"$HERE/status.sh\"" "$ESD.mset_new"; then
        mv -f "$ESD.mset_new" "$ESD" || fail "could not install the green menu screen"
        say "Green menu: MibSettings screen installed (runs from $HERE)."
    else
        rm -f "$ESD.mset_new"
        say "Green menu: screen not installed (path rewrite check failed)."
    fi
fi
# no .jar ending until it is complete: a half copy must never be loaded
cp "$JAR" "$NEW_JAR" || fail "could not copy the jar to $LSD_DIR/jars"
sync
same_jar "$JAR" "$NEW_JAR" || fail "jar copy does not match the card's"
chmod 644 "$NEW_JAR" 2>/dev/null
mv -f "$NEW_JAR" "$UNIT_JAR" || fail "could not put the jar in place"
sync
same_jar "$JAR" "$UNIT_JAR" || { rm -f "$UNIT_JAR"; sync; fail "read back failed; jar removed again"; }
say "Jar: $UNIT_JAR (${JAR##*/})"
done_ro
say ""
say "MSET_INSTALL_OK"
say "Done. Restart the unit, then open MENU > Settings > MMI settings: \"Add-on settings\" is the last row."
say "To keep the factory menu: green menu > MibSettings > Page off, then restart."
say "To remove it: green menu > MibSettings > Uninstall, or an UNINSTALL file and the software update."
exit 0
