#!/bin/sh
# mib-settings: what is installed, and the page's log from this start. Writes status.txt on the card.
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:$PATH
case "$0" in
    /*) HERE=${0%/*} ;;
    *)  HERE=$(pwd)/${0%/*} ;;
esac
HERE=$(cd "$HERE" && pwd)
OUT="$HERE/status.txt"
[ -w "$HERE" ] || mount -uw "${HERE%/*}" 2>/dev/null
# tests/test_audi_old_sd.sh sets MSET_TEST_APP (a copy of /mnt/app)
LSD_DIR=${MSET_TEST_APP:-/mnt/app}/eso/hmi/lsd
{
    echo "mib-settings status (Audi C7.5)  $(date 2>/dev/null)"
    grep "Current train" /net/rcc/dev/shmem/version.txt /dev/shmem/version.txt 2>/dev/null | head -1
    echo "--- lsd.sh line"
    grep -n 'mib-settings' "$LSD_DIR/lsd.sh" || echo "(none)"
    echo "--- all class path lines in lsd.sh"
    grep -n 'BOOTCLASSPATH' "$LSD_DIR/lsd.sh"
    echo "--- room and jars"
    df -k "$LSD_DIR" 2>&1
    ls -l "$LSD_DIR" "$LSD_DIR/jars" 2>&1
    echo "--- loaded by the running menu software (its command line)"
    # Only the Java line (it has lsd.jxe); a plain grep for the jar name matches the
    # grep's own command line and always says yes.
    J9LINE=$(pidin ar 2>/dev/null | grep 'jxe:.*lsd[.]jxe')
    if [ -z "$J9LINE" ]; then
        echo "MibSettings.jar loaded: unknown (no menu software line from pidin)"
    elif echo "$J9LINE" | grep -q 'MibSettings[.]jar'; then
        echo "MibSettings.jar loaded: yes"
    else
        echo "MibSettings.jar loaded: no (the menu software started without it)"
    fi
    if [ -f /tmp/mibsettings_final.txt ]; then
        echo "(taken during the software update: this is the menu software from BEFORE the restart)"
    fi
    echo "--- jar on the unit / on the card"
    ls -l "$LSD_DIR/jars/MibSettings.jar" 2>&1
    ls -l "$HERE/MibSettings.jar" 2>&1
    echo "--- setter (saving)"
    ls -l "$LSD_DIR/mibsettings/mset.sh" 2>&1
    echo "--- last saves (/tmp/mib-settings.log)"
    tail -8 /tmp/mib-settings.log 2>/dev/null || echo "(none this start)"
    echo "--- page switch (green menu Page off / Page on)"
    if [ -f "$LSD_DIR/mibsettings/OFF" ]; then echo "page: OFF (factory list)"; else echo "page: on"; fi
    echo "--- registered apps"
    ls -l "$LSD_DIR/mibsettings/apps" 2>&1
    echo "--- green menu screen"
    ls -l "${MSET_TEST_APP:-/mnt/app}/eso/hmi/engdefs/mib-settings.esd" 2>&1
    echo "--- off switch"
    ls -l /tmp/mib-settings-ui-off 2>&1
    echo "--- page log (/tmp/mib-settings-ui.log)"
    cat /tmp/mib-settings-ui.log 2>&1
} > "$OUT" 2>&1
cat "$OUT"
