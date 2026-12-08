#!/bin/sh
# mib-settings VW test build: add the settings page to App-Connect > Settings.
#
# Test-mode safety: the jar stays on this SD card. lsd.sh gets ONE line that adds it
# only when the file is there:
#   if [ -f "<card>/MibSettings/MibSettings.jar" ]; then BOOTCLASSPATH=...; fi # mib-settings
# Take the card out and restart the unit = stock HMI, no shell needed.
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
JAR=$HERE/MibSettings.jar
# green menu screen: shipped with /fs/sda0 paths, installed pointing at this card
ESD_SRC=$HERE/GEM/mib-settings.esd
ENGDEFS=$APP/eso/hmi/engdefs
ESD=$ENGDEFS/mib-settings.esd
MARK='# mib-settings'
LINE="if [ -f \"$JAR\" ]; then BOOTCLASSPATH=\"\$BOOTCLASSPATH -Xbootclasspath/p:$JAR\"; fi $MARK"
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
say "mib-settings install (VW test build, read-only page)  $(date 2>/dev/null)"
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
PINNED=no
while read -r T; do
    case "$T" in ''|'#'*) continue ;; esac
    # units report a numbered variant of the train: MHI2_ER_VWG13_P4521_2
    case "$TRAIN" in "$T"|"$T"_[0-9]*) PINNED=yes ;; esac
done < "$HERE/TRAINS"
[ "$PINNED" = yes ] || fail "this build is made for the trains in TRAINS only. Yours is $TRAIN."
[ -f "$JAR" ] || fail "MibSettings.jar is missing from $HERE"
case "$JAR" in *' '*|*'"'*) fail "card path has a space or quote: $JAR" ;; esac
[ -r "$LSD" ] || fail "missing $LSD"
grep -q '^\$J9 ' "$LSD" || fail "no Java launch line in lsd.sh (not the VW layout)"
grep -q 'Xbootclasspath/a:/ifs/lsd.jxe' "$LSD" || fail "no main class path line in lsd.sh (not the VW layout)"
if grep -q 'find \$BASE_DIR/lsd/jars' "$LSD"; then fail "Audi lsd.sh layout; this build is VW only"; fi
if grep -q "$MARK" "$LSD"; then
    say "Already installed (lsd.sh has the mib-settings line)."
    INSTALLED_LINE=1
else
    INSTALLED_LINE=0
fi
for other in pmcp-ui.jar settings-v2 cpmap-settings; do
    if grep -q "$other" "$LSD"; then
        fail "lsd.sh loads $other, another settings page that replaces the same factory class. Remove it first."
    fi
done
[ -d "$APPS" ] || [ -d "$LSD_DIR" ] || fail "missing $LSD_DIR"

# ---- write ----
app_rw || fail "could not make $APP writable"
WRITABLE=1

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
    awk -v l="$LINE" '/^\$J9 / && !d { print l; d = 1 } { print }' "$LSD" > "$NEW" || fail "could not write $NEW"
    # the new file is the old one plus exactly our line, before the first launch line
    awk -v l="$LINE" '
        FNR == 1 { file++ }
        file == 2 && $0 == l { added++; next }
        file == 1 { a[++n] = $0; next }
        { if (a[++m] != $0) bad = 1 }
        END { exit (bad || m != n || added != 1) ? 1 : 0 }' "$LSD" "$NEW" || fail "check of the new lsd.sh failed"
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
for m in "$HERE"/apps/*.msd; do
    [ -f "$m" ] || continue
    cp "$m" "$APPS/" || fail "could not copy $m"
    say "Registered: ${m##*/}"
done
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
say "App-Connect > Settings > Add-on settings."
say "To go back to stock: take this card out and restart, or run uninstall.sh."
exit 0
