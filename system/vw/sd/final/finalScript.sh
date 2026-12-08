#!/bin/ksh
# Final script of the "MIB Settings" software update package (same scheme as
# mib-cluster-map and the MIB2 Toolbox). The unit's update process runs it once,
# after copying the green menu screen.
#
# It runs on the RCC processor, which has very few programs: only ksh builtins,
# touch and "on" are used here. Everything else runs on the multimedia processor
# (MMX) through final/update_run.sh, which writes MibSettings/update_result.txt.

echo FinalScript for HW ${1} on medium ${2}...

VOLUME="${2}"
if [ -z "$VOLUME" ] || [ ! -d "$VOLUME/MibSettings" ]; then
    if [ -d /net/mmx/fs/sda0/MibSettings ]; then
        VOLUME=/net/mmx/fs/sda0
    elif [ -d /net/mmx/fs/sdb0/MibSettings ]; then
        VOLUME=/net/mmx/fs/sdb0
    else
        echo MibSettings folder not found on an SD card.
        touch /tmp/SWDLScript.Result
        exit 0
    fi
fi
# The same card as the MMX sees it. The unit passes the card with the node's
# full name (/net/mmx.mibhigh.net/fs/sda0), so strip up to the node name.
case "$VOLUME" in
    /net/*/*) LOCAL=/${VOLUME#/net/*/} ;;
    *) LOCAL=$VOLUME ;;
esac

on -f mmx /bin/mount -uw $VOLUME
TRACE=$VOLUME/MibSettings/final_trace.txt
{
    echo "==== run"
    echo "FinalScript started: HW=${1} medium=${2} card=$VOLUME mmx-path=$LOCAL"
} >> $TRACE 2>&1
on -f mmx /bin/sh $LOCAL/MibSettings/final/update_run.sh $LOCAL "${1}" "${2}" >> $TRACE 2>&1
echo "update_run.sh returned $?" >> $TRACE 2>&1
on -f mmx /bin/mount -ur $VOLUME

echo Done.
touch /tmp/SWDLScript.Result
