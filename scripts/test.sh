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
"$JAVAC" -encoding UTF-8 -cp "$ROOT/build/classes" -d "$ROOT/build/tests" "$ROOT/tests/IntegrationTest.java"
TEST_DIR=$(mktemp -d)
trap 'rm -rf "$TEST_DIR"' EXIT HUP INT TERM
cd "$TEST_DIR"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." IntegrationTest
"$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:$ROOT/build/tests:." IntegrationTest persist
