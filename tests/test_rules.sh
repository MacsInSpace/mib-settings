#!/bin/sh
# Checks for the rules in CONTRIBUTING.md that a script can check. Runs on a computer, not the unit.
cd "$(dirname "$0")/.." || exit 1
FAILS=0
bad() { FAILS=$((FAILS + 1)); echo "FAIL: $*"; }
UNIT="core/sh"
for d in system/*/sd; do UNIT="$UNIT $d"; done

# rule 3: the unit's shell, its commands, no folders in /tmp
python3 tools/unit_shell_lint.py $UNIT || bad "unit shell (rule 3)"
python3 tools/unit_tool_options.py $UNIT || bad "options of the unit's tools (rule 3)"
sh tests/unit_shell_lint_test.sh > /dev/null || bad "the shell linter's own test (rule 3)"
for d in $UNIT; do python3 tools/check_scripts.py "$d" || bad "commands in $d (rule 3)"; done
# the saver's first lock was a folder in /tmp behind a variable: the linter must see that
T=$(mktemp -d)
cat > "$T/lock.sh" <<'X'
LOCKDIR=${MSET_LOCKDIR:-/tmp}
LOCK="$LOCKDIR/mset.lock"
if ! mkdir "$LOCK" 2>/dev/null; then echo held; fi
X
python3 tools/unit_shell_lint.py "$T/lock.sh" | grep -q ' E7 ' || bad "the linter misses mkdir in /tmp behind a variable"
rm -rf "$T"
# rename in /tmp, scripts and Java
grep -nE '^[^#]*mv [^|;&]*(/tmp/|LOG)' $(find $UNIT -name '*.sh') && bad "rename in /tmp: copy, then empty (rule 3)"
grep -rn 'renameTo' system/*/src && bad "renameTo in the page: the saver writes files, the page doesn't (rule 3)"

# rule 4: the card's path. Menu screens use /fs/sda0 by convention; install.sh rewrites them.
grep -rnE '/fs/(sd[ab]|usb)[0-9]' $UNIT --include='*.sh' | grep -vE ':[0-9]+: *#|sed "s\||/net/mmx/fs/' && bad "fixed card path (rule 4)"

# rule 5: every log in /tmp is capped. A new one is added here together with its cap.
for L in $(grep -rhoE '/tmp/[A-Za-z0-9_.-]+\.log' core system | sort -u); do
    case "$L" in
        /tmp/mib-settings.log) grep -q '^LOG_MAX=65536' core/sh/mset.sh || bad "$L lost its cap" ;;
        /tmp/mib-settings-ui.log)
            grep -rq 'LIMIT = 65536' system/*/src || bad "$L lost its cap" ;;
        *) bad "$L has no cap listed here (rule 5)" ;;
    esac
done

# rule 9: no firmware files, classes or build output in git
if git rev-parse --git-dir >/dev/null 2>&1; then
    git ls-files | grep -E '\.(jar|class|jxe|so|mcf|zip)$|(^|/)build/' && bad "build output or firmware file in git (rule 9)"
fi
echo "rules: $FAILS failed"
[ "$FAILS" -eq 0 ]
