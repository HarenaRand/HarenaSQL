#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
if [ -n "${JAVA_HOME:-}" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
else
    JAVAC=javac
fi
mkdir -p "$ROOT/build/classes"
find "$ROOT/src" -name '*.java' -print | sort | sed 's/.*/"&"/' > "$ROOT/build/sources.txt"
"$JAVAC" -encoding UTF-8 -d "$ROOT/build/classes" @"$ROOT/build/sources.txt"
