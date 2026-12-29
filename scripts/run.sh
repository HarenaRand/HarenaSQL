#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
case "${1:-console}" in
    console) MAIN=Main ;;
    server) MAIN=Server ;;
    client) MAIN=Client ;;
    *) echo 'Usage : sh scripts/run.sh [console|server|client]' >&2; exit 2 ;;
esac
sh "$ROOT/scripts/build.sh"
if [ -n "${JAVA_HOME:-}" ]; then
    JAVA="$JAVA_HOME/bin/java"
else
    JAVA=java
fi
mkdir -p "$ROOT/runtime"
cd "$ROOT/runtime"
exec "$JAVA" -Dfile.encoding=UTF-8 -cp "$ROOT/build/classes:." "$MAIN"