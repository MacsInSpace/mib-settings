#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Build the Audi settings page for one car of system/audi/CARS.
#   system/audi/build.sh <car> <its converted lsd.jar> <fresh work dir>
# The data side (Msd, Pages, Saver, ...) is the VW build's source under another package name, so there is one copy
# of it; only the line that goes back to the HMI thread differs, and the build stops if that line has changed.
set -euo pipefail
CAR=${1:?car name from CARS}; STOCK=${2:?converted lsd.jar}; W=${3:?fresh work dir}
H=$(cd "$(dirname "$0")" && pwd); REPO=$(cd "$H/../.." && pwd); VW=$REPO/system/vw
fail() { echo "FAIL: $*" >&2; exit 1; }
[ ! -e "$W" ] || fail "use a fresh work directory"
read -r _ TRAIN PKG SKIN A F B < <(grep "^$CAR " "$H/CARS") || fail "no car $CAR in CARS"
STOCK=$(cd "$(dirname "$STOCK")" && pwd)/$(basename "$STOCK")
mkdir -p "$W"/{src,raw,tools,out,tests}; W=$(cd "$W" && pwd)
CP=$(printf '%s:' "$REPO"/third_party/asm/*.jar)
python3 -I - "$STOCK" "$PKG" "$A" "$F" "$B" <<'PY'
import hashlib, sys, zipfile
z = zipfile.ZipFile(sys.argv[1]); base = 'de/audi/tghu/settings/hmi/'
for name, want in zip(('Activator', sys.argv[2] + '/SettingsScreenFactory', sys.argv[2] + '/SettingsScreenBag2'), sys.argv[3:]):
    got = hashlib.sha256(z.read(base + name + '.class')).hexdigest()
    if got != want: sys.exit('FAIL: %s is not the class this build was made for (%s)' % (name, got))
print('FACTORY_CLASSES_OK')
PY
python3 -I - "$VW/src/org/mibsettings/vw" "$H" "$W/src" "$PKG" "$SKIN" "$STOCK" <<'PY'
import pathlib, re, sys, zipfile
vw, h, out, pkg, skin = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3]), sys.argv[4], sys.argv[5]
# Does this firmware's screen factory base class have text status? (not on the older A4 B9 trains)
text_status = b'getTextStatus' in zipfile.ZipFile(sys.argv[6]).read('de/audi/atip/hmi/view/AbstractScreenFactory.class')
print('TEXT_STATUS', 'yes' if text_status else 'no (overrides left out)')
d = out / 'org/mibsettings/audi'; d.mkdir(parents=True)
swap = {'Saver.java': [
    ('de.vw.mib.widgets.internal.ServiceManager.eventDispatcher == null', 'Hmi.service == null'),
    ('de.vw.mib.widgets.internal.ServiceManager.eventDispatcher.invoke(done)', 'Hmi.later(done)')],
    # the factory package's activator logs too
    'UiLog.java': [('final class UiLog', 'public final class UiLog'),
                   ('static void log(String event, Throwable', 'public static void log(String event, Throwable')]}
for n in ('Msd', 'MsdSetting', 'Pages', 'Saver', 'Setting', 'UiLog'):
    s = (vw / (n + '.java')).read_text()
    for a, b in swap.get(n + '.java', []):
        if s.count(a) != 1: sys.exit('FAIL: %s.java changed, expected once: %s' % (n, a))
        s = s.replace(a, b)
    s = s.replace('org.mibsettings.vw', 'org.mibsettings.audi')
    if 'de.vw.' in s: sys.exit('FAIL: VW class left in ' + n)
    (d / (n + '.java')).write_text(s)
for f in (h / 'src/org/mibsettings/audi').glob('*.java'): (d / f.name).write_text(f.read_text())
for n, to in (('Activator', 'de/audi/tghu/settings/hmi'), ('AddonScreenFactory', 'org/mibsettings/audi')):
    t = out / to; t.mkdir(parents=True, exist_ok=True)
    s = (h / 'template' / (n + '.java')).read_text().replace('@PKG@', pkg).replace('@SKIN@', skin)
    block = re.compile(r'\n[ \t]*// @TEXTSTATUS@ begin.*?// @TEXTSTATUS@ end[^\n]*', re.S)
    if n == 'AddonScreenFactory' and len(block.findall(s)) != 1: sys.exit('FAIL: text status block not found once')
    s = block.sub('', s) if not text_status else re.sub(r'[ \t]*// @TEXTSTATUS@ (begin|end)[^\n]*\n', '', s)
    (t / (n + '.java')).write_text(s)
PY
find "$W/src" -name '*.java' > "$W/sources"
javac --release 8 -g:none -Xlint:-options -nowarn -cp "$STOCK" -d "$W/raw" @"$W/sources"
javac -nowarn -cp "$CP" -d "$W/tools" "$H"/buildtools/*.java "$VW/buildtools/RefCheck.java" "$VW/buildtools/Verify.java"
java -cp "$W/tools:$CP" Lower "$W/raw" "$W/out"
python3 -I - "$W/out" "$W/MibSettings.jar" <<'PY'
from pathlib import Path
import hashlib, sys, zipfile
root, target = Path(sys.argv[1]), Path(sys.argv[2])
with zipfile.ZipFile(target, 'x') as z:
    def put(name, data):
        i = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED
        i.create_system = 3; i.external_attr = 0o100644 << 16; z.writestr(i, data)
    put('META-INF/MANIFEST.MF', b'Manifest-Version: 1.0\nCreated-By: mib-settings Audi page\n\n')
    n = 0
    for p in sorted(root.rglob('*.class')): put(p.relative_to(root).as_posix(), p.read_bytes()); n += 1
print('JAR', n, 'classes', target.stat().st_size, hashlib.sha256(target.read_bytes()).hexdigest())
PY
java -cp "$W/tools:$CP" RefCheck "$STOCK" "$W/MibSettings.jar"
classes=(); while IFS= read -r p; do classes+=("$p"); done < <(find "$W/out" -name '*.class' | LC_ALL=C sort)
java -cp "$W/tools:$CP" Verify "$W/out" "$STOCK" "${classes[@]}" > "$W/verify.txt" || { cat "$W/verify.txt"; fail "verify"; }
mkdir -p "$W/fake"; sed "s/@PKG@/$PKG/" "$H/test/fake/FontFactory.java" > "$W/fake/FontFactory.java"
javac -g -nowarn -cp "$W/MibSettings.jar:$STOCK" -d "$W/tests" "$H"/test/org/mibsettings/audi/*.java "$W/fake/FontFactory.java"
java -Xverify:all -Dmset.repo="$REPO" -cp "$W/tests:$W/MibSettings.jar:$STOCK" org.mibsettings.audi.TestAudi
echo "AUDI_BUILD_OK $CAR $TRAIN"
