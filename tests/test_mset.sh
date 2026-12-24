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
    sed "s|^store kv .*|store kv $T/store/gal_dualscreen.conf|; s|^remember .*|remember $T/store/owner.conf|; /^remount /d" \
        "$SRC/build/test-app.idx" > "$T/root/apps/test-app.idx"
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
# As on the unit: /tmp is /dev/shmem, where mkdir fails, and there is no rmdir or date.
STUB=/tmp/mset_stub.$$
mkdir -p "$STUB"
for c in mkdir rmdir date; do
    { echo '#!/bin/sh'; echo "echo '$c: not on the unit' >&2"; echo 'exit 1'; } > "$STUB/$c"
    chmod +x "$STUB/$c"
done
M() { PATH="$STUB:$PATH" MSET_LOG="$T/tmp/log" MSET_LOCKDIR="$T/tmp" $SH "$T/root/mset.sh" "$@"; }
C="$T/store/gal_dualscreen.conf"

setup
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2)
grep -q '^GAL_SECONDARY_UI_THEME=2$' "$C" && ok || bad "choice set: $OUT"
[ -f "$C.mset-bak" ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C.mset-bak" && ok || bad "backup made before write"
grep -q '^# comment line, kept$' "$C" && grep -q '^#GAL_PLAYER_DECODER=hw$' "$C" && ok || bad "comments kept"
echo "$OUT" | grep -q 'next phone connection' && ok || bad "apply message: $OUT"

M set test-app GAL_SECONDARY_UI_THEME 1 >/dev/null
grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C.mset-bak" && ok || bad "backup taken once per boot, not overwritten"

OUT=$(M set test-app GAL_SECONDARY_UI_THEME 7); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=1$' "$C" && ok || bad "value outside list refused ($RC): $OUT"
OUT=$(M set test-app GAL_HOOK_LOG_MAX_MB 11); RC=$?
[ $RC -ne 0 ] && ok || bad "slider above max refused: $OUT"
OUT=$(M set test-app GAL_HOOK_LOG_MAX_MB 0x1); RC=$?
[ $RC -ne 0 ] && ok || bad "slider non-number refused: $OUT"
M set test-app GAL_HOOK_LOG_MAX_MB 4 >/dev/null && grep -q '^GAL_HOOK_LOG_MAX_MB=4$' "$C" && ok || bad "slider set"
OUT=$(M set test-app GAL_VC_CONTEXT 72); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_VC_CONTEXT=70$' "$C" && ok || bad "info is read-only: $OUT"
OUT=$(M set test-app NOT_A_KEY 1); RC=$?
[ $RC -ne 0 ] && ok || bad "unknown key refused: $OUT"
OUT=$(M set ../etc KEY 1); RC=$?
[ $RC -ne 0 ] && ok || bad "bad app id refused: $OUT"

# key missing from the store: appended
M set test-app CLUSTERMAP_SPLASH 0 >/dev/null && grep -q '^CLUSTERMAP_SPLASH=0$' "$C" && ok || bad "missing key appended"
# duplicate key: refused, file unchanged
echo 'GAL_DUALSCREEN_ENABLE=1' >> "$C"; cp "$C" "$T/before"
OUT=$(M set test-app GAL_DUALSCREEN_ENABLE 0); RC=$?
[ $RC -ne 0 ] && same_file "$C" "$T/before" && ok || bad "duplicate key refused: $OUT"

# remembered for the app's next install: one line per key, other lines kept
setup; { echo OTHER=1; echo GAL_SECONDARY_UI_THEME=0; } > "$T/store/owner.conf"
M set test-app GAL_SECONDARY_UI_THEME 2 >/dev/null
[ "$(grep -c '^GAL_SECONDARY_UI_THEME=' "$T/store/owner.conf")" = 1 ] && grep -q '^GAL_SECONDARY_UI_THEME=2$' "$T/store/owner.conf" && grep -q '^OTHER=1$' "$T/store/owner.conf" && ok || bad "remembered"
rm "$T/store/owner.conf"; M set test-app GAL_PLAYER_DECODER hw >/dev/null
grep -q '^GAL_PLAYER_DECODER=hw$' "$T/store/owner.conf" && ok || bad "remember file created"
# install-time setting: refused, nothing written
cp "$C" "$T/before"
OUT=$(M set test-app CLUSTERMAP_FULL_FRAME 1); RC=$?
[ $RC -ne 0 ] && same_file "$C" "$T/before" && echo "$OUT" | grep -q "own install" && ok || bad "install-time refused: $OUT"

# lock held by a running process: refused
setup; echo $$ > "$T/tmp/mset-test-app.lock"
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2 2>&1); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && [ -f "$T/tmp/mset-test-app.lock" ] && ok || bad "lock respected: $OUT"
# left by a save that died: taken over
echo 999999 > "$T/tmp/mset-test-app.lock"
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2 2>&1); RC=$?
[ $RC -eq 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=2$' "$C" && ok || bad "stale lock taken over: $OUT"
[ -e "$T/tmp/mset-test-app.lock" ] && bad "lock left behind" || ok

# not installed
setup; rm "$C"
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2); RC=$?
[ $RC -ne 0 ] && [ ! -f "$C" ] && ok || bad "missing store refused, not created: $OUT"
M show test-app | grep -q 'not installed' && ok || bad "show says not installed"

# read-only store and no remount allowed: refused, unchanged
setup; chmod a-w "$T/store"
if [ "$(id -u)" != 0 ]; then
    OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2); RC=$?
    [ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && ok || bad "read-only refused: $OUT"
fi
chmod u+w "$T/store"

# show / get
setup
M show | grep -q '^   GAL_VC_CONTEXT = 70$' && ok || bad "show all"
[ "$(M get test-app GAL_PLAYER_DECODER)" = sw ] && ok || bad "get ignores commented line"

# a key kept in the app's own format (index line X): refused, nothing written
setup
awk '/^C GAL_SECONDARY_UI_THEME / { print "X GAL_SECONDARY_UI_THEME own-store" } { print }' \
    "$T/root/apps/test-app.idx" > "$T/idx" && mv "$T/idx" "$T/root/apps/test-app.idx"
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2 2>&1); RC=$?
[ $RC -ne 0 ] && grep -q '^GAL_SECONDARY_UI_THEME=0$' "$C" && [ ! -f "$C.mset-bak" ] && ok || bad "own-store key refused: $OUT"

# a key the store doesn't have yet is added at the end; a store that can't be read is left alone
setup
grep -v '^GAL_SECONDARY_UI_THEME=' "$C" > "$T/c" && cp "$T/c" "$C"
M set test-app GAL_SECONDARY_UI_THEME 2 > /dev/null
grep -v '^GAL_SECONDARY_UI_THEME=2$' "$C" > "$T/rest"; same_file "$T/rest" "$T/c" && grep -q '^GAL_SECONDARY_UI_THEME=2$' "$C" && ok || bad "missing key added, the rest kept"
setup
cp "$T/c" "$C" 2>/dev/null || { grep -v '^GAL_SECONDARY_UI_THEME=' "$C" > "$T/c"; cp "$T/c" "$C"; }
sed 's|cat "$STORE" >|false >|' "$T/root/mset.sh" > "$T/m" && cp "$T/m" "$T/root/mset.sh"
grep -q 'false > "$NEW"' "$T/root/mset.sh" && ok || bad "the failing read is in place"
OUT=$(M set test-app GAL_SECONDARY_UI_THEME 2 2>&1); RC=$?
[ $RC -ne 0 ] && same_file "$C" "$T/c" && [ ! -f "$C.mset-new" ] && ok || bad "failed read must fail the save and change nothing: $RC $OUT"

# /tmp on the units is /dev/shmem: files only, no folders (cluster-map CONTRIBUTING, pitfalls)
grep -v '^ *#' "$SRC/core/sh/mset.sh" | grep -E '(^|[ ;&|({!])(mkdir|rmdir)[ ]' > /dev/null && bad "mset.sh must not make folders" || ok
grep -v '^ *#' "$SRC/core/sh/mset.sh" | grep 'mv .*LOG' > /dev/null && bad "mset.sh must not rename in /tmp" || ok

# a setting with the app's own writer, and actions (index lines W and A)
setup
cat > "$T/root/apps/w-app.idx" <<EOF
app w-app
store kv $T/store/w.conf
C PIC connect std full 720p
W PIC $T/writer.sh
R TOP connect 0 300 5
W TOP $T/writer.sh
A hello $T/hello.sh
A nothing $T/nothing.sh
A absent $T/absent.sh
A oncard card:NO_SUCH_APP_DIR/x.sh
EOF
{ echo "PIC=std"; echo "TOP=52"; } > "$T/store/w.conf"
cat > "$T/writer.sh" <<EOF
#!/bin/sh
# refuses 720p, as cluster-map's full_frame.sh does on a window it doesn't fit
[ "\$2" = 720p ] && { echo "The window does not fit 720p. Nothing changed."; exit 3; }
sed "s/^\$1=.*/\$1=\$2/" "$T/store/w.conf" > "$T/store/w.new" && mv "$T/store/w.new" "$T/store/w.conf"
echo "writer: \$1=\$2"
EOF
cat > "$T/hello.sh" <<'EOF'
#!/bin/sh
echo "hello done"
EOF
cat > "$T/nothing.sh" <<'EOF'
#!/bin/sh
echo "nothing to do"
exit 3
EOF
OUT=$(M set w-app PIC full); RC=$?
[ $RC -eq 0 ] && grep -q '^PIC=full$' "$T/store/w.conf" && echo "$OUT" | grep -q 'next phone connection' && ok || bad "writer sets: $RC $OUT"
OUT=$(M set w-app PIC 720p); RC=$?
[ $RC -ne 0 ] && grep -q '^PIC=full$' "$T/store/w.conf" && [ "$(echo "$OUT" | tail -1)" = "FAILED: The window does not fit 720p. Nothing changed." ] && ok || bad "writer refusal kept, its reason last: $RC $OUT"
OUT=$(M set w-app TOP 55); RC=$?
[ $RC -eq 0 ] && grep -q '^TOP=55$' "$T/store/w.conf" && echo "$OUT" | grep -q 'writer: TOP=55' && ok || bad "a slider's writer runs: $RC $OUT"
OUT=$(M set w-app PIC 1080p); RC=$?
[ $RC -ne 0 ] && grep -q '^PIC=full$' "$T/store/w.conf" && ok || bad "value outside the index refused before the writer"
OUT=$(M run w-app hello); RC=$?
[ $RC -eq 0 ] && echo "$OUT" | grep -q 'hello done' && ok || bad "run: $RC $OUT"
OUT=$(M run w-app nothing); RC=$?
[ $RC -eq 0 ] && ok || bad "run: exit 3 counts as done: $RC"
OUT=$(M run w-app absent); RC=$?
[ $RC -ne 0 ] && echo "$OUT" | grep -q 'missing' && ok || bad "run: missing script: $OUT"
OUT=$(M run w-app nosuch); RC=$?
[ $RC -ne 0 ] && echo "$OUT" | grep -q 'not an action' && ok || bad "run: only actions in the index: $OUT"
OUT=$(M run w-app oncard); RC=$?
[ $RC -ne 0 ] && echo "$OUT" | grep -q "needs the app's card" && ok || bad "run: card action without the card: $OUT"
[ ! -f "$T/tmp/mset-w-app.lock" ] && ok || bad "lock gone after runs"

rm -rf "$T" "$STUB"
echo "mset: $PASS passed, $FAILS failed"
[ $FAILS -eq 0 ]
