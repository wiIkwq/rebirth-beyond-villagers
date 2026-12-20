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

# Record the successful producer before a benchmark export can reuse its data.
receipt=$(mktemp build/.rdi-forge-check.XXXXXX)
trap 'rm -f "$log" "$receipt"' EXIT
jar=(build/libs/rebirth_beyond_villagers-*.jar)
python3 -E tools/engineering/evidence.py capture FORGE-CHECK GAME-REGRESSION HEAD \
  --run-id "${REBIRTH_TRIAL_ID:?Use tools/check}" --environment "Java 17, Forge 47.4.28" \
  --command "tools/check" --result PASS --limit "Local checkout and required test suite" \
  --location build/check.log --artifact build/check.log --artifact "${jar[0]}" \
  --dependency src --dependency tools --dependency gradle --dependency gradlew \
  --dependency gradle.properties --dependency build.gradle --dependency settings.gradle > "$receipt"
mv "$receipt" build/rdi-forge-check.json
