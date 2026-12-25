#!/bin/sh
# mib-settings test build for the older Audi menu software (A6/A7 C7.5, AU57x): add "Add-on settings" to the
# Setup MMI list.
#
# These units build their class path in lsd.sh, one line at a time. The jar is copied to lsd/jars (beside the
# other mods' jars) and lsd.sh gets ONE line, directly before the factory's lsd.jxe line:
#   if [ -f /eso/hmi/lsd/jars/MibSettings.jar ]; then BOOTCLASSPATH=...; fi # mib-settings
# (the full path: in this lsd.sh, LSD_DIR is /ifs, where lsd.jxe is, not the folder with the jars)
# Other mods' lines (mib-cluster-map has some there) are left as they are.
#
# Rule: check -> back up -> write -> read back. Nothing is written until every check has passed.
# The unit's shell is pdksh 5.2.14: no set -e, no cmp/diff.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH

case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/install_result.txt"
# tests/test_audi_old_sd.sh sets MSET_TEST_APP (a copy, no mounts) and MSET_TEST_VERSION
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
LINE="if [ -f /eso/hmi/lsd/jars/MibSettings.jar ]; then BOOTCLASSPATH=\"\$BOOTCLASSPATH:/eso/hmi/lsd/jars/MibSettings.jar\"; fi $MARK"
# the factory's line: what comes before it wins over the factory's classes
JXE='BOOTCLASSPATH="$BOOTCLASSPATH:$LSD_DIR/lsd.jxe"'
WRITABLE=0

say() { echo "$*"; echo "$*" >> "$RESULT"; }
done_ro() { if [ "$WRITABLE" -eq 1 ]; then rm -f "$NEW" "$UNIT_JAR.mset_new"; app_ro; fi; }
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
say "mib-settings install (Audi C7.5 test build)  $(date 2>/dev/null)"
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
while read -r T J; do
    case "$T" in ''|'#'*) continue ;; esac
    # units report a numbered variant of the train: MHI2_ER_AU57x_K3663_1
    case "$TRAIN" in "$T"|"$T"_[0-9]*) JAR=$HERE/MibSettings.jar ;; esac
done < "$HERE/TRAINS"
[ -n "$JAR" ] || fail "this build is made for the trains in TRAINS only. Yours is $TRAIN."
[ -f "$JAR" ] || fail "${JAR##*/} is missing from $HERE"
say "Jar: ${JAR##*/}"
case "$JAR" in *' '*|*'"'*) fail "card path has a space or quote: $JAR" ;; esac
[ -r "$LSD" ] || fail "missing $LSD"
layout_ok()
{
    # exactly one lsd.jxe line, and after it the start of the menu software with this class path
    awk -v j="$JXE" '$0 == j { n++ }
        n == 1 && !/^[ \t]*#/ && index($0, "-Xbootclasspath:$BOOTCLASSPATH") && index($0, "-jxe:$LSD_DIR/lsd.jxe") { ok = 1 }
        END { exit (ok && n == 1) ? 0 : 1 }' "$1"
}
layout_ok "$LSD" || fail "lsd.sh is not the A6/A7 C7.5 layout this build knows"
OLD_LINES=$(grep -c "$MARK" "$LSD")
if [ "$OLD_LINES" -eq 1 ] && awk -v l="$LINE" '$0 == l { f = 1 } END { exit f ? 0 : 1 }' "$LSD"; then
    say "Already installed (lsd.sh has this mib-settings line)."
    INSTALLED_LINE=1
else
    INSTALLED_LINE=0
fi
# another mod's jar with the same factory class would fight with ours: only the first one counts
for j in "$LSD_DIR"/jars/*.jar "$LSD_DIR"/jars/*.zip; do
    [ -f "$j" ] || continue
    [ "$j" = "$UNIT_JAR" ] && continue
    if grep 'de/audi/tghu/settings/hmi/Activator.class' "$j" > /dev/null 2>&1; then
        fail "${j##*/} also replaces the settings screens. Remove it first."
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

# the small files first and the line last: the page never runs without them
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
cp "$JAR" "$UNIT_JAR.mset_new" || fail "could not copy the jar to $LSD_DIR/jars"
same_file "$JAR" "$UNIT_JAR.mset_new" || { rm -f "$UNIT_JAR.mset_new"; fail "jar copy does not match the card's"; }
mv -f "$UNIT_JAR.mset_new" "$UNIT_JAR" || fail "could not put the jar in place"
chmod 644 "$UNIT_JAR" 2>/dev/null
say "Jar: $UNIT_JAR"

if [ "$INSTALLED_LINE" -eq 0 ]; then
    if [ -f "$BACKUP" ] && ! same_file "$LSD" "$BACKUP"; then
        # from an earlier install; another mod changed lsd.sh since: keep it, make a fresh one beside it
        BACKUP=$BACKUP.$$
    fi
    if [ ! -f "$BACKUP" ]; then cp -p "$LSD" "$BACKUP" || fail "could not back up lsd.sh"; fi
    same_file "$LSD" "$BACKUP" || fail "backup of lsd.sh does not match"
    say "Backup: $BACKUP"
    # an older build's line goes; ours goes directly before the factory's
    awk -v l="$LINE" -v m="$MARK" -v j="$JXE" '
        { t = $0; if (substr(t, length(t) - length(m) + 1) == m && index(t, "if [ -f ") == 1) next }
        $0 == j && !d { print l; d = 1 } { print }' "$LSD" > "$NEW" || fail "could not write $NEW"
    # the new file is the old one without its mib-settings lines, plus exactly our line
    awk -v l="$LINE" -v m="$MARK" '
        FNR == 1 { file++ }
        file == 1 { t = $0; if (substr(t, length(t) - length(m) + 1) == m && index(t, "if [ -f ") == 1) next; a[++n] = $0; next }
        $0 == l { added++; next }
        { if (a[++k] != $0) bad = 1 }
        END { exit (bad || k != n || added != 1) ? 1 : 0 }' "$LSD" "$NEW" || fail "check of the new lsd.sh failed"
    if [ "$OLD_LINES" -gt 0 ]; then say "lsd.sh: the earlier mib-settings line replaced."; fi
    awk -v l="$LINE" -v j="$JXE" '$0 == l { s = 1; next } s && $0 == j { ok = 1 } s { s = 0 } END { exit ok ? 0 : 1 }' "$NEW" ||
        fail "our line is not directly before the lsd.jxe line"
    layout_ok "$NEW" || fail "check of the new lsd.sh failed (layout)"
    chmod 755 "$NEW" 2>/dev/null
    sync
    mv -f "$NEW" "$LSD" || fail "could not replace lsd.sh"
    sync
    if layout_ok "$LSD" && grep -q "$MARK" "$LSD"; then
        say "lsd.sh: line added."
    else
        cp -p "$BACKUP" "$LSD"
        sync
        fail "read back failed; lsd.sh restored"
    fi
fi

sync
done_ro
say ""
say "MSET_INSTALL_OK"
say "Done. Restart the unit, then open MENU > Setup MMI: \"Add-on settings\" is the last row."
say "To keep the factory list: green menu > MibSettings > Page off, then restart."
say "To remove it: green menu > MibSettings > Uninstall, or an UNINSTALL file and the software update."
exit 0
