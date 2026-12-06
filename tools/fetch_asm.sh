#!/bin/sh
# Fetch ASM 9.7 (BSD-3) from Maven Central into third_party/asm, hash-checked.
set -eu
D=$(cd "$(dirname "$0")/.." && pwd)/third_party/asm
mkdir -p "$D"
for a in "asm adf46d5e34940bdf148ecdd26a9ee8eea94496a72034ff7141066b3eea5c4e9d" \
         "asm-tree 62f4b3bc436045c1acb5c3ba2d8ec556ec3369093d7f5d06c747eb04b56d52b1" \
         "asm-analysis 7bc6bcbc21379948a0c8c467fb0f864206e5b818f6bc0b546872f5c9f941556f"; do
    set -- $a
    f="$D/$1-9.7.jar"
    [ -f "$f" ] || curl -fsSL -o "$f" "https://repo1.maven.org/maven2/org/ow2/asm/$1/9.7/$1-9.7.jar"
    echo "$2  $f" | shasum -a 256 -c -
done
