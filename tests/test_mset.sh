#!/bin/sh
# Host test of core/sh/mset.sh. Runs under the unit's shell (PD KSH 5.2.14) in
# mibtoolbox's unit_sim image:
#   docker run --rm --platform linux/amd64 -v "$PWD":/w:ro mib-unit-sim:3 \
#       /bin/unit-ksh /w/tests/test_mset.sh
# or with any sh on the host: sh tests/test_mset.sh
SH=${SH:-/bin/unit-ksh}
[ -x "$SH" ] || SH=sh
SRC=$(cd "$(dirname "$0")/.." && pwd)
T=/tmp/mset_test.$$
PASS=0 FAILS=0
# same_file A B: the unit has no cmp or diff; compare text files line by line
same_file()
{
    awk 'NR == FNR { a[FNR] = $0; n = FNR; next }
         { if (a[FNR] != $0) d = 1; m = FNR }
         END { if (d || m != n) exit 1 }' "$1" "$2"
}
ok()  { PASS=$((PASS + 1)); }
bad() { FAILS=$((FAILS + 1)); echo "FAIL: $*"; }

setup()
{
    rm -rf "$T"; mkdir -p "$T/root/apps" "$T/store" "$T/tmp"
    cp "$SRC/core/sh/mset.sh" "$T/root/mset.sh"
    sed "s|^store kv .*|store kv $T/store/gal_dualscreen.conf|; /^remount /d" \
        "$SRC/build/mib-cluster-map.idx" > "$T/root/apps/mib-cluster-map.idx"
    cat > "$T/store/gal_dualscreen.conf" <<'EOF'
# comment line, kept
GAL_DUALSCREEN_ENABLE=1
GAL_SECONDARY_UI_THEME=0
#GAL_PLAYER_DECODER=hw
GAL_PLAYER_DECODER=sw
GAL_HOOK_LOG_MAX_MB=1
GAL_VC_CONTEXT=70
EOF
}
M() { MSET_LOG="$T/tmp/log" MSET_LOCKDIR="$T/tmp" $SH "$T/root/mset.sh" "$@"; }
C="$T/store/gal_dualscreen.conf"

setup
OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 2)
grep -q '^GAL_SECONDARY_UI_THEME=2$' "$C" && ok || bad "choice set: $OUT"
[ -f "$C.mset-bak" ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C.mset-bak" && ok || bad "backup made before write"
grep -q '^# comment line, kept$' "$C" && grep -q '^#GAL_PLAYER_DECODER=hw$' "$C" && ok || bad "comments kept"
echo "$OUT" | grep -q 'next phone connection' && ok || bad "apply message: $OUT"

M set mib-cluster-map GAL_SECONDARY_UI_THEME 1 >/dev/null
grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C.mset-bak" && ok || bad "backup taken once per boot, not overwritten"

OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 7); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=1$' "$C" && ok || bad "value outside list refused ($RC): $OUT"
OUT=$(M set mib-cluster-map GAL_HOOK_LOG_MAX_MB 11); RC=$?
[ $RC -ne 0 ] && ok || bad "slider above max refused: $OUT"
OUT=$(M set mib-cluster-map GAL_HOOK_LOG_MAX_MB 0x1); RC=$?
[ $RC -ne 0 ] && ok || bad "slider non-number refused: $OUT"
M set mib-cluster-map GAL_HOOK_LOG_MAX_MB 4 >/dev/null && grep -q '^GAL_HOOK_LOG_MAX_MB=4$' "$C" && ok || bad "slider set"
OUT=$(M set mib-cluster-map GAL_VC_CONTEXT 72); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_VC_CONTEXT=70$' "$C" && ok || bad "info is read-only: $OUT"
OUT=$(M set mib-cluster-map NOT_A_KEY 1); RC=$?
[ $RC -ne 0 ] && ok || bad "unknown key refused: $OUT"
OUT=$(M set ../etc KEY 1); RC=$?
[ $RC -ne 0 ] && ok || bad "bad app id refused: $OUT"

# key missing from the store: appended
M set mib-cluster-map CLUSTERMAP_SPLASH 0 >/dev/null && grep -q '^CLUSTERMAP_SPLASH=0$' "$C" && ok || bad "missing key appended"
# duplicate key: refused, file unchanged
echo 'GAL_DUALSCREEN_ENABLE=1' >> "$C"; cp "$C" "$T/before"
OUT=$(M set mib-cluster-map GAL_DUALSCREEN_ENABLE 0); RC=$?
[ $RC -ne 0 ] && same_file "$C" "$T/before" && ok || bad "duplicate key refused: $OUT"

# lock held: refused
setup; mkdir "$T/tmp/mset-mib-cluster-map.lock"
OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 2); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && ok || bad "lock respected: $OUT"
rmdir "$T/tmp/mset-mib-cluster-map.lock"
M set mib-cluster-map GAL_SECONDARY_UI_THEME 2 >/dev/null; [ -d "$T/tmp/mset-mib-cluster-map.lock" ] && bad "lock left behind" || ok

# not installed
setup; rm "$C"
OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 2); RC=$?
[ $RC -ne 0 ] && [ ! -f "$C" ] && ok || bad "missing store refused, not created: $OUT"
M show mib-cluster-map | grep -q 'not installed' && ok || bad "show says not installed"

# read-only store and no remount allowed: refused, unchanged
setup; chmod a-w "$T/store"
if [ "$(id -u)" != 0 ]; then
    OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 2); RC=$?
    [ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && ok || bad "read-only refused: $OUT"
fi
chmod u+w "$T/store"

# show / get
setup
M show | grep -q '^   GAL_VC_CONTEXT = 70$' && ok || bad "show all"
[ "$(M get mib-cluster-map GAL_PLAYER_DECODER)" = sw ] && ok || bad "get ignores commented line"

# a key kept in the app's own format (index line X): refused, nothing written
setup
awk '/^C GAL_SECONDARY_UI_THEME / { print "X GAL_SECONDARY_UI_THEME own-store" } { print }' \
    "$T/root/apps/mib-cluster-map.idx" > "$T/idx" && mv "$T/idx" "$T/root/apps/mib-cluster-map.idx"
OUT=$(M set mib-cluster-map GAL_SECONDARY_UI_THEME 2 2>&1); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && [ ! -f "$C.mset-bak" ] && ok || bad "own-store key refused: $OUT"

rm -rf "$T"
echo "mset: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
