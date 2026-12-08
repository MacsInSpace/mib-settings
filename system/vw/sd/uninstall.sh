#!/bin/sh
# mib-settings VW test build: take the settings page out again.
# Removes exactly the "# mib-settings" line from lsd.sh, then the jar and the registrations.
# The lsd.sh backup (lsd.sh.before_MibSettings) is kept.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin:$PATH
export PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
RESULT="$HERE/uninstall_result.txt"
# tests/test_vw_sd.sh sets MSET_TEST_APP (a copy, no mounts) and MSET_TEST_VERSION
APP=${MSET_TEST_APP:-/mnt/app}
app_rw() { [ -n "${MSET_TEST_APP:-}" ] || mount -uw $APP; }
app_ro() { [ -n "${MSET_TEST_APP:-}" ] || mount -ur $APP 2>/dev/null; }
LSD_DIR=$APP/eso/hmi/lsd
LSD=$LSD_DIR/lsd.sh
NEW=$LSD_DIR/lsd.sh.mset_new
SAVED=$LSD_DIR/lsd.sh.mset_old
MARK='# mib-settings'
WRITABLE=0
say() { echo "$*"; echo "$*" >> "$RESULT"; }
done_ro() { if [ "$WRITABLE" -eq 1 ]; then rm -f "$NEW"; app_ro; fi; }
fail() { say "FAILED: $*"; done_ro; exit 1; }

if [ -z "${MSET_TEST_APP:-}" ] && [ ! -w "$HERE" ]; then mount -uw "${HERE%/*}" 2>/dev/null; fi
: > "$RESULT"
say "mib-settings uninstall  $(date 2>/dev/null)"
[ -r "$LSD" ] || fail "missing $LSD"
N=$(grep -c "$MARK" "$LSD")
app_rw || fail "could not make $APP writable"
WRITABLE=1
if [ "$N" -gt 0 ]; then
    # only lines that end with the mark and are our if-line
    awk -v m="$MARK" '{ t = $0; if (substr(t, length(t) - length(m) + 1) == m && index(t, "if [ -f ") == 1) next; print }' \
        "$LSD" > "$NEW" || fail "could not write $NEW"
    L1=$(wc -l < "$LSD"); L2=$(wc -l < "$NEW")
    [ $((L1 - L2)) -eq "$N" ] || fail "expected to remove $N line(s), the result differs; lsd.sh not changed"
    grep -q '^\$J9 ' "$NEW" || fail "Java launch line missing in the result; lsd.sh not changed"
    cp -p "$LSD" "$SAVED" || fail "could not keep a copy of lsd.sh"
    chmod 755 "$NEW" 2>/dev/null
    sync
    mv -f "$NEW" "$LSD" || fail "could not replace lsd.sh"
    sync
    if grep -q "$MARK" "$LSD"; then cp -p "$SAVED" "$LSD"; sync; fail "line still there; lsd.sh restored"; fi
    say "lsd.sh: mib-settings line removed (previous copy: $SAVED)."
else
    say "lsd.sh has no mib-settings line."
fi
# the jar only after the line is gone (lsd.sh never points at a missing file, and if it
# did, its if-test skips it)
if [ -f "$LSD_DIR/jars/MibSettings.jar" ]; then
    rm -f "$LSD_DIR/jars/MibSettings.jar" && say "Jar removed from $LSD_DIR/jars."
fi
if [ -d "$LSD_DIR/mibsettings" ]; then
    rm -rf "$LSD_DIR/mibsettings" && say "Registrations removed."
fi
if [ -f "$APP/eso/hmi/engdefs/mib-settings.esd" ]; then
    rm -f "$APP/eso/hmi/engdefs/mib-settings.esd" && say "Green menu screen removed (gone after the restart)."
fi
sync
done_ro
say "MSET_UNINSTALL_OK"
say "Done. Restart the unit."
exit 0
