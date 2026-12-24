#!/bin/sh
# mib-settings VW test build: add the settings page, opened from a HOME tile.
#
# The jar is copied to the unit (lsd/jars, beside the other mods' jars) and lsd.sh gets
# ONE line that adds it:
#   if [ -f "$BASE_DIR/lsd/jars/MibSettings.jar" ]; then BOOTCLASSPATH=...; fi # mib-settings
# Not from the card: the unit mounts the SD card after lsd.sh has started the HMI, so a
# card path is never there at boot (first car test, 8 Dec 2026).
# Way back without a shell: green menu > MibSettings > Page off (factory screen), or
# Uninstall from the green menu or with an UNINSTALL file and the software update.
#
# Rule: check -> back up -> write -> read back. Nothing is written until every
# check has passed. The unit's shell is pdksh 5.2.14: no set -e, no cmp/diff.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH

case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/install_result.txt"
# tests/test_vw_sd.sh sets MSET_TEST_APP (a copy, no mounts) and MSET_TEST_VERSION
APP=${MSET_TEST_APP:-/mnt/app}
app_rw() { [ -n "${MSET_TEST_APP:-}" ] || mount -uw $APP; }
app_ro() { [ -n "${MSET_TEST_APP:-}" ] || mount -ur $APP 2>/dev/null; }
LSD_DIR=$APP/eso/hmi/lsd
LSD=$LSD_DIR/lsd.sh
NEW=$LSD_DIR/lsd.sh.mset_new
BACKUP=$LSD_DIR/lsd.sh.before_MibSettings
APPS=$LSD_DIR/mibsettings/apps
JAR=
UNIT_JAR=$LSD_DIR/jars/MibSettings.jar
# green menu screen: shipped with /fs/sda0 paths, installed pointing at this card
ESD_SRC=$HERE/GEM/mib-settings.esd
ENGDEFS=$APP/eso/hmi/engdefs
ESD=$ENGDEFS/mib-settings.esd
MARK='# mib-settings'
LINE="if [ -f \"\$BASE_DIR/lsd/jars/MibSettings.jar\" ]; then BOOTCLASSPATH=\"\$BOOTCLASSPATH -Xbootclasspath/p:\$BASE_DIR/lsd/jars/MibSettings.jar\"; fi $MARK"
WRITABLE=0

say() { echo "$*"; echo "$*" >> "$RESULT"; }
done_ro() { if [ "$WRITABLE" -eq 1 ]; then rm -f "$NEW"; app_ro; fi; }
fail() { say "FAILED: $*"; say "Nothing more was changed."; done_ro; exit 1; }
same_file()
{
    awk 'NR == FNR { a[FNR] = $0; n = FNR; next }
         { if (a[FNR] != $0) d = 1; m = FNR }
         END { if (d || m != n) exit 1 }' "$1" "$2"
}

# the card is read-only when this runs from the green menu
if [ -z "${MSET_TEST_APP:-}" ] && [ ! -w "$HERE" ]; then mount -uw "${HERE%/*}" 2>/dev/null; fi
: > "$RESULT"
say "mib-settings install (VW test build)  $(date 2>/dev/null)"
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
# a line is a train, then the jar made for it if it is not MibSettings.jar (the SEAT 800x480 build)
while read -r T J; do
    case "$T" in ''|'#'*) continue ;; esac
    # units report a numbered variant of the train: MHI2_ER_VWG13_P4521_2
    case "$TRAIN" in "$T"|"$T"_[0-9]*) JAR=$HERE/${J:-MibSettings.jar} ;; esac
done < "$HERE/TRAINS"
[ -n "$JAR" ] || fail "this build is made for the trains in TRAINS only. Yours is $TRAIN."
[ -f "$JAR" ] || fail "${JAR##*/} is missing from $HERE"
say "Jar: ${JAR##*/}"
case "$JAR" in *' '*|*'"'*) fail "card path has a space or quote: $JAR" ;; esac
[ -r "$LSD" ] || fail "missing $LSD"
grep -q '^\$J9 ' "$LSD" || fail "no Java launch line in lsd.sh (not the VW layout)"
grep -q 'Xbootclasspath/a:/ifs/lsd.jxe' "$LSD" || fail "no main class path line in lsd.sh (not the VW layout)"
if grep -q 'find \$BASE_DIR/lsd/jars' "$LSD"; then fail "Audi lsd.sh layout; this build is VW only"; fi
OLD_LINES=$(grep -c "$MARK" "$LSD")
if [ "$OLD_LINES" -eq 1 ] && awk -v l="$LINE" '$0 == l { f = 1 } END { exit f ? 0 : 1 }' "$LSD"; then
    say "Already installed (lsd.sh has this mib-settings line)."
    INSTALLED_LINE=1
else
    INSTALLED_LINE=0
fi
for other in pmcp-ui.jar settings-v2 cpmap-settings; do
    if grep -q "$other" "$LSD"; then
        fail "lsd.sh loads $other, another settings page that replaces the same factory class. Remove it first."
    fi
done
[ -d "$LSD_DIR/jars" ] || fail "missing $LSD_DIR/jars"
JAR_KB=$(( ($(wc -c < "$JAR") + 1023) / 1024 ))
FREE_KB=$(df -k "$LSD_DIR/jars" 2>/dev/null | awk 'NR == 2 { print $4 }')
case "$FREE_KB" in ''|*[!0-9]*) FREE_KB= ;; esac
if [ -n "$FREE_KB" ] && [ "$FREE_KB" -lt $((JAR_KB + 256)) ]; then
    fail "not enough room in $LSD_DIR/jars (${FREE_KB} KB free, needs $((JAR_KB + 256)) KB)"
fi

# ---- write ----
app_rw || fail "could not make $APP writable"
WRITABLE=1

# the jar first: the line only loads it when it is there
cp "$JAR" "$UNIT_JAR.mset_new" || fail "could not copy the jar to $LSD_DIR/jars"
same_file "$JAR" "$UNIT_JAR.mset_new" || { rm -f "$UNIT_JAR.mset_new"; fail "jar copy does not match the card's"; }
mv -f "$UNIT_JAR.mset_new" "$UNIT_JAR" || fail "could not put the jar in place"
chmod 644 "$UNIT_JAR" 2>/dev/null
say "Jar: $UNIT_JAR"

if [ "$INSTALLED_LINE" -eq 0 ]; then
    if [ ! -f "$BACKUP" ]; then
        cp -p "$LSD" "$BACKUP" || fail "could not back up lsd.sh"
    fi
    if ! same_file "$LSD" "$BACKUP"; then
        # an older backup from a previous install: keep it, make a fresh one beside it
        cp -p "$LSD" "$BACKUP.$$" || fail "could not back up lsd.sh"
        same_file "$LSD" "$BACKUP.$$" || fail "backup of lsd.sh does not match"
        say "Backup: $BACKUP.$$"
    else
        say "Backup: $BACKUP"
    fi
    # an older build's line (the card path) goes; ours goes before the first launch line
    awk -v l="$LINE" -v m="$MARK" '
        { t = $0; if (substr(t, length(t) - length(m) + 1) == m && index(t, "if [ -f ") == 1) next }
        /^\$J9 / && !d { print l; d = 1 } { print }' "$LSD" > "$NEW" || fail "could not write $NEW"
    # the new file is the old one without its mib-settings lines, plus exactly our line
    awk -v l="$LINE" -v m="$MARK" '
        FNR == 1 { file++ }
        file == 1 { t = $0; if (substr(t, length(t) - length(m) + 1) == m && index(t, "if [ -f ") == 1) next; a[++n] = $0; next }
        $0 == l { added++; next }
        { if (a[++k] != $0) bad = 1 }
        END { exit (bad || k != n || added != 1) ? 1 : 0 }' "$LSD" "$NEW" || fail "check of the new lsd.sh failed"
    if [ "$OLD_LINES" -gt 0 ]; then say "lsd.sh: the earlier mib-settings line replaced."; fi
    awk -v l="$LINE" '$0 == l { s = 1; next } s && /^\$J9 / { ok = 1 } s { s = 0 } END { exit ok ? 0 : 1 }' "$NEW" ||
        fail "our line is not directly before the Java launch line"
    chmod 755 "$NEW" 2>/dev/null
    sync
    mv -f "$NEW" "$LSD" || fail "could not replace lsd.sh"
    sync
    grep -q "$MARK" "$LSD" || { cp -p "$BACKUP" "$LSD"; sync; fail "read back failed; lsd.sh restored"; }
    say "lsd.sh: line added."
fi

mkdir -p "$APPS" || fail "could not create $APPS"
for m in "$HERE"/apps/*.msd "$HERE"/apps/*.idx; do
    [ -f "$m" ] || continue
    cp "$m" "$APPS/" || fail "could not copy $m"
    case "$m" in *.msd) say "Registered: ${m##*/}" ;; esac
done
# the setter the page runs to save (core/sh/mset.sh); read back like the jar
if [ -f "$HERE/mset.sh" ]; then
    cp "$HERE/mset.sh" "$LSD_DIR/mibsettings/mset.sh.mset_new" &&
        same_file "$HERE/mset.sh" "$LSD_DIR/mibsettings/mset.sh.mset_new" &&
        mv -f "$LSD_DIR/mibsettings/mset.sh.mset_new" "$LSD_DIR/mibsettings/mset.sh" ||
        { rm -f "$LSD_DIR/mibsettings/mset.sh.mset_new"; fail "could not install the setter mset.sh"; }
    chmod 755 "$LSD_DIR/mibsettings/mset.sh" 2>/dev/null
    say "Setter: $LSD_DIR/mibsettings/mset.sh (the page can save)"
else
    say "No mset.sh on the card: the page shows values only."
fi
# the HOME tile's icon (a missing icon leaves the tile without a picture, nothing else).
# Skoda's menu has picture tiles, so Skoda trains (MHI2_*_SKG*) get a picture tile
# (pepsonEL, #349); VW and SEAT keep the rocket.
TILE=tile.png
case "$TRAIN" in MHI2_*_SKG*) if [ -f "$HERE/icons/tile_skoda.png" ]; then TILE=tile_skoda.png; fi ;; esac
if [ -f "$HERE/icons/$TILE" ]; then
    cp "$HERE/icons/$TILE" "$LSD_DIR/mibsettings/tile.png" && say "HOME tile icon installed ($TILE)." ||
        say "Note: the HOME tile icon could not be copied."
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
sync
done_ro
say ""
say "MSET_INSTALL_OK"
say "Done. Restart the unit (hold the power button ~10 s), then open"
say "MENU > Add-on settings (the rocket tile)."
say "To keep the factory screen: green menu > MibSettings > Page off, then restart."
say "To remove it: green menu > MibSettings > Uninstall, or an UNINSTALL file and the software update."
exit 0
