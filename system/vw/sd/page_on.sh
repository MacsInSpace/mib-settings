#!/bin/sh
# mib-settings: green menu > MibSettings > Page on. The work is in page.sh.
case "$0" in
    /*) D=${0%/*} ;;
    *)  D=$(pwd)/${0%/*} ;;
esac
exec sh "$D/page.sh" on
