#!/bin/ksh
# mib-settings setter/reader for the unit (pdksh 5.2.14 safe: no set -e, no
# expr results of 0, no arrays, no $(( )) side effects relied on).
#
#   mset.sh show [APP]          print current values (GEM console screen)
#   mset.sh get APP KEY         print one value
#   mset.sh set APP KEY VALUE   validate -> check -> back up -> write -> read back
#
# Root = the directory this script is in; apps register APP.idx in ROOT/apps.
# Only the kv store is implemented in this draft.

case "$0" in
    */*) ROOT=${0%/*} ;;
    *)   ROOT=. ;;
esac
APPS="$ROOT/apps"
LOG=${MSET_LOG:-/tmp/mib-settings.log}
LOCKDIR=${MSET_LOCKDIR:-/tmp}
LOG_MAX=65536

log()
{
    if [ -f "$LOG" ]; then
        SZ=$(ls -l "$LOG" 2>/dev/null | awk '{print $5}')
        if [ -n "$SZ" ] && [ "$SZ" -gt "$LOG_MAX" ]; then
            # no rename in /dev/shmem: copy, then empty
            cat "$LOG" > "$LOG.old" 2>/dev/null
            : > "$LOG"
        fi
    fi
    echo "$(date '+%Y-%m-%d %H:%M:%S' 2>/dev/null) $*" >> "$LOG" 2>/dev/null
    return 0
}

# same_file A B: the unit has no cmp or diff; compare text files line by line
same_file()
{
    awk 'NR == FNR { a[FNR] = $0; n = FNR; next }
         { if (a[FNR] != $0) d = 1; m = FNR }
         END { if (d || m != n) exit 1 }' "$1" "$2"
}

fail()
{
    echo "FAILED: $*"
    log "FAILED: $*"
    exit 1
}

# load_app APP: reads ROOT/apps/APP.idx into STORE_TYPE, STORE, REMOUNT, NOTIFY
load_app()
{
    case "$1" in
        ''|*[!a-z0-9-]*) fail "bad app id '$1'" ;;
    esac
    IDX="$APPS/$1.idx"
    [ -f "$IDX" ] || fail "$1 is not registered"
    STORE_TYPE= STORE= REMOUNT= NOTIFY= REMEMBER=
    while read -r W1 W2 W3 REST; do
        case "$W1" in
            store)   STORE_TYPE=$W2; STORE=$W3 ;;
            remount) REMOUNT=$W2 ;;
            notify)  NOTIFY=$W2 ;;
            remember) REMEMBER=$W2 ;;
        esac
    done < "$IDX"
    [ "$STORE_TYPE" = kv ] || fail "$1: store type '$STORE_TYPE' not supported yet"
    case "$STORE" in
        /*) ;;
        *) fail "$1: store path must be absolute" ;;
    esac
    return 0
}

# kv_get KEY: last KEY= line wins, like a shell sourcing the file
kv_get()
{
    sed -n "s/^$1=//p" "$STORE" 2>/dev/null | tail -1 | sed 's/[ 	]*$//'
}

# check_value KEY VALUE: sets APPLY; fails unless VALUE is allowed by the index
check_value()
{
    FOUND=
    while read -r T K A REST; do
        [ "$K" = "$1" ] || continue
        FOUND=$T
        APPLY=$A
        # an install-time setting is read by the app's installer from its card, not from this store
        [ "$A" = install ] && fail "$1 is changed with the app's own install (its settings file on the card)"
        case "$T" in
            C)
                for V in $REST; do
                    if [ "$V" = "$2" ]; then return 0; fi
                done
                fail "$1: '$2' is not one of: $REST"
                ;;
            R)
                set -- "$1" "$2" $REST
                case "$2" in
                    ''|-|*[!0-9-]*|?*-*) fail "$1: '$2' is not a whole number" ;;
                esac
                [ "$2" -ge "$3" ] && [ "$2" -le "$4" ] || fail "$1: $2 is outside $3..$4"
                if [ $((($2 - $3) % $5)) -ne 0 ]; then
                    fail "$1: $2 is not on a step of $5 from $3"
                fi
                return 0
                ;;
            I) fail "$1 is read-only" ;;
            X) fail "$1 is kept in the app's own file format; this mset.sh can't change it yet" ;;
        esac
    done < "$IDX"
    fail "$1 is not a setting of this app"
}

# EXIT: the lock goes, and a mount we made writable goes back to read-only
REMOUNTED=
finish()
{
    rm -f "$LOCK"
    if [ -n "$REMOUNTED" ]; then
        sync
        mount -ur "$REMOUNTED" 2>/dev/null
    fi
}

# The lock is a file made with noclobber (the shell opens it exclusively) holding our
# process id. Not a directory: /tmp on these units is /dev/shmem, where mkdir fails with
# "Function not implemented", and there is no rmdir (Golf P4521, 20 Dec 2026).
take_lock()
{
    ( set -C; echo $$ > "$LOCK" ) 2>/dev/null
}

lock()
{
    LOCK="$LOCKDIR/mset-$APP.lock"
    if ! take_lock; then
        # left by a save that was stopped half way: its process is gone
        HOLDER=$(cat "$LOCK" 2>/dev/null)
        case "$HOLDER" in
            ''|*[!0-9]*) ;;
            *) kill -0 "$HOLDER" 2>/dev/null || rm -f "$LOCK" ;;
        esac
        if ! take_lock; then
            if [ -f "$LOCK" ]; then
                fail "another change to $APP is running (a restart clears it)"
            fi
            fail "could not make the lock file $LOCK"
        fi
    fi
    trap 'finish' EXIT
    return 0
}

writable()
{
    T="$STORE.mset-probe"
    if ( : > "$T" ) 2>/dev/null; then
        rm -f "$T"
        return 0
    fi
    return 1
}

# writer_of KEY: the app's own setter for KEY (index line "W KEY PATH"), or empty
writer_of()
{
    WRITER=
    while read -r T K P REST; do
        if [ "$T" = W ] && [ "$K" = "$1" ]; then WRITER=$P; fi
    done < "$IDX"
    case "$WRITER" in
        ''|/*) ;;
        *) fail "$1: writer must be an absolute path" ;;
    esac
    return 0
}

# set_by_writer: the value was checked; the app's writer does the write (it backs up,
# remounts and remembers in its own way), then the value is read back from the store.
set_by_writer()
{
    [ -f "$WRITER" ] || fail "$KEY: the app's writer $WRITER is missing; install the app again"
    lock
    log "$APP: $KEY $OLD -> $VAL by $WRITER"
    # to a file, so a writer that takes long goes on when the page stops waiting
    WOUT="$LOCKDIR/mset-$APP.writer"
    /bin/sh "$WRITER" "$KEY" "$VAL" > "$WOUT" 2>&1
    RC=$?
    cat "$WOUT"
    if [ $RC -ne 0 ]; then
        # the writer's last line says why, and is what the page shows
        WHY=$(awk 'NF { l = $0 } END { print l }' "$WOUT")
        [ -n "$WHY" ] || WHY="$KEY: the app's writer refused (exit $RC)"
        fail "$WHY"
    fi
    GOT=$(kv_get "$KEY")
    [ "$GOT" = "$VAL" ] || fail "$KEY: read back '$GOT', expected '$VAL'"
    log "$APP: $KEY $OLD -> $VAL (writer)"
    case "$APPLY" in
        live)    echo "$KEY = $VAL" ;;
        connect) echo "$KEY = $VAL (next phone connection)" ;;
        *)       echo "$KEY = $VAL (takes effect after a unit restart)" ;;
    esac
    return 0
}

# cmd_run APP ID: runs the app's action ID (index line "A ID PATH"; card:FOLDER/FILE
# is looked for on every card and stick). Only paths from the index ever run.
cmd_run()
{
    APP=$1 ID=$2
    [ -n "$ID" ] || fail "usage: run APP ACTION"
    load_app "$APP"
    RUN=
    while read -r T K P REST; do
        if [ "$T" = A ] && [ "$K" = "$ID" ]; then RUN=$P; fi
    done < "$IDX"
    [ -n "$RUN" ] || fail "$ID is not an action of $APP"
    case "$RUN" in
        card:*)
            REL=${RUN#card:}
            RUN=
            # every card and stick: they mount under /fs in whichever slot (rule 4)
            for M in /fs/*; do
                if [ -f "$M/$REL" ]; then RUN="$M/$REL"; break; fi
            done
            [ -n "$RUN" ] || fail "$ID needs the app's card ($REL not found on a card)"
            ;;
        /*) [ -f "$RUN" ] || fail "$ID: $RUN is missing; install the app again" ;;
        *) fail "$ID: bad path" ;;
    esac
    lock
    log "$APP: run $ID ($RUN)"
    /bin/sh "$RUN"
    RC=$?
    log "$APP: run $ID exit $RC"
    # 3 = nothing to do (the app's own scripts' convention): not a failure
    [ $RC -eq 0 ] || [ $RC -eq 3 ] || exit 1
    return 0
}

cmd_set()
{
    APP=$1 KEY=$2 VAL=$3
    [ -n "$KEY" ] && [ -n "$VAL" ] || fail "usage: set APP KEY VALUE"
    load_app "$APP"
    check_value "$KEY" "$VAL"

    # check
    [ -f "$STORE" ] && [ ! -L "$STORE" ] || fail "$APP is not installed ($STORE missing)"
    N=$(grep -c "^$KEY=" "$STORE")
    [ "$N" -le 1 ] || fail "$KEY appears $N times in $STORE; fix by hand first"
    OLD=$(kv_get "$KEY")
    if [ "$OLD" = "$VAL" ]; then
        echo "$KEY is already $VAL"
        return 0
    fi
    writer_of "$KEY"
    if [ -n "$WRITER" ]; then
        set_by_writer
        return 0
    fi
    lock
    if ! writable; then
        [ -n "$REMOUNT" ] || fail "$STORE is read-only"
        mount -uw "$REMOUNT" 2>/dev/null && REMOUNTED=$REMOUNT
        writable || fail "$STORE is read-only (remount of $REMOUNT failed)"
    fi

    # back up (once per boot), and prove the copy
    BOOTMARK="$LOCKDIR/mset-$APP.backed-up"
    if [ ! -f "$BOOTMARK" ]; then
        cp -p "$STORE" "$STORE.mset-bak" 2>/dev/null &&
            same_file "$STORE" "$STORE.mset-bak" || fail "backup of $STORE failed; nothing changed"
        : > "$BOOTMARK"
        log "$APP: backup $STORE.mset-bak"
    fi

    # write
    NEW="$STORE.mset-new"
    if [ "$N" -eq 1 ]; then
        sed "s|^$KEY=.*|$KEY=$VAL|" "$STORE" > "$NEW" || { rm -f "$NEW"; fail "write failed"; }
    else
        cat "$STORE" > "$NEW" || { rm -f "$NEW"; fail "write failed"; }
        echo "$KEY=$VAL" >> "$NEW" || { rm -f "$NEW"; fail "write failed"; }
    fi
    L1=$(wc -l < "$STORE") L2=$(wc -l < "$NEW")
    if [ "$N" -eq 1 ] && [ "$L1" -ne "$L2" ]; then
        rm -f "$NEW"
        fail "line count changed ($L1 -> $L2); nothing changed"
    fi
    sync
    mv -f "$NEW" "$STORE" || { rm -f "$NEW"; fail "could not replace $STORE"; }
    sync

    # read back
    GOT=$(kv_get "$KEY")
    if [ "$GOT" != "$VAL" ]; then
        cp -p "$STORE.mset-bak" "$STORE" 2>/dev/null
        fail "read back '$GOT', expected '$VAL'; backup restored"
    fi
    log "$APP: $KEY $OLD -> $VAL"
    # the app's file of the owner's choices: its next install keeps this one
    if [ -n "$REMEMBER" ]; then
        if remember_line; then
            log "$APP: remembered in $REMEMBER"
        else
            echo "Note: not remembered for the app's next install."
            log "$APP: could not write $REMEMBER"
        fi
    fi
    case "$APPLY" in
        live)    echo "$KEY = $VAL" ;;
        connect) echo "$KEY = $VAL (next phone connection)" ;;
        install) echo "$KEY = $VAL (takes effect after the next install)" ;;
        *)       echo "$KEY = $VAL (takes effect after a unit restart)" ;;
    esac
    if [ -n "$NOTIFY" ] && [ -x "$NOTIFY" ]; then
        "$NOTIFY" "$KEY" "$VAL" >/dev/null 2>&1
    fi
    return 0
}

# remember_line: every KEY= line goes, one KEY=VAL is added (the app reads the first one)
remember_line()
{
    case "$REMEMBER" in
        /*) ;;
        *) return 1 ;;
    esac
    R_NEW="$REMEMBER.mset-new"
    if [ -f "$REMEMBER" ]; then
        grep -v "^[ 	]*$KEY[ 	]*=" "$REMEMBER" > "$R_NEW"
    else
        : > "$R_NEW"
    fi
    [ -f "$R_NEW" ] || return 1
    echo "$KEY=$VAL" >> "$R_NEW" || { rm -f "$R_NEW"; return 1; }
    grep "^$KEY=$VAL\$" "$R_NEW" > /dev/null 2>&1 || { rm -f "$R_NEW"; return 1; }
    mv -f "$R_NEW" "$REMEMBER" || { rm -f "$R_NEW"; return 1; }
    chmod 644 "$REMEMBER" 2>/dev/null
    sync
    return 0
}

cmd_get()
{
    load_app "$1"
    [ -f "$STORE" ] || fail "$1 is not installed"
    kv_get "$2"
}

cmd_show()
{
    if [ -z "$1" ]; then
        for F in "$APPS"/*.idx; do
            [ -f "$F" ] || continue
            A=${F##*/}
            ( cmd_show "${A%.idx}" )
        done
        return 0
    fi
    load_app "$1"
    echo "== $1"
    if [ ! -f "$STORE" ]; then
        echo "   not installed"
        return 0
    fi
    while read -r T K REST; do
        case "$T" in
            C|R|I) echo "   $K = $(kv_get "$K")" ;;
        esac
    done < "$IDX"
    return 0
}

case "$1" in
    set)  cmd_set "$2" "$3" "$4" ;;
    run)  cmd_run "$2" "$3" ;;
    get)  cmd_get "$2" "$3" ;;
    show) cmd_show "$2" ;;
    *)    echo "usage: $0 show [APP] | get APP KEY | set APP KEY VALUE | run APP ACTION"; exit 2 ;;
esac
