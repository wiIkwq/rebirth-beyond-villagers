#!/usr/bin/env bash
set -euo pipefail
mkdir -p build
log=$(mktemp)
trap 'rm -f "$log"' EXIT
if ! ./gradlew --console plain "$@" build gametestClasses launcherTestClasses smokeClasses runGameTestServer >"$log" 2>&1; then
  tail -50 "$log"
  cp "$log" build/check.log
  exit 1
fi
cp "$log" build/check.log
grep -E 'tests? (passed|completed)|TESTS COMPLETE|BUILD SUCCESSFUL|[0-9]+ tests? run' "$log"
python3 -E tools/verify_results.py "$log"
python3 -E tools/communication.py "$log"
python3 -E tools/check_communication.py "$log"
test "$(jdeps --print-module-deps build/classes/java/domain)" = "java.base"
python3 -E tools/check_layers.py
python3 -E tools/audit_jar.py
