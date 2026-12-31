#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
sh "$ROOT/scripts/build.sh"
if [ -n "${JAVA_HOME:-}" ]; then
    JAVA="$JAVA_HOME/bin/java"
    JAVAC="$JAVA_HOME/bin/javac"
else
    JAVA=java
    JAVAC=javac
fi
mkdir -p "$ROOT/build/tests"
"$JAVAC" -encoding UTF-8 -cp "$ROOT/build/classes" -d "$ROOT/build/tests" \
    "$ROOT/tests/StoragePart1Test.java" "$ROOT/tests/StoragePart2Test.java" \
    "$ROOT/tests/StoragePart3Test.java"
STORAGE_TEST_DIR=$(mktemp -d)
trap 'rm -rf "$STORAGE_TEST_DIR"' EXIT HUP INT TERM
cd "$STORAGE_TEST_DIR"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." StoragePart1Test
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." StoragePart1Test persist
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." StoragePart2Test
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." StoragePart2Test persist
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." StoragePart3Test
