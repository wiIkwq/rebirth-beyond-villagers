#!/usr/bin/env bash
set -euo pipefail
mkdir -p build
log=$(mktemp)
before=$(mktemp)
receipt=
trap 'rm -f "$log" "$before"; if [[ -n "$receipt" ]]; then rm -f "$receipt"; fi' EXIT
printf -v invocation '%q ' tools/check "$@"
python3 -E tools/engineering/evidence.py forge-start "${REBIRTH_TRIAL_ID:?Use tools/check}" "$invocation" > "$before"
python3 -E tools/prepare.py --managed-gametest
if ! ./gradlew --console plain "$@" "-PrdiGameTestTrial=$REBIRTH_TRIAL_ID" build gametestClasses launcherTestClasses smokeClasses runGameTestServer >"$log" 2>&1; then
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

# Publish the producer only if the revision and material inputs stayed current.
receipt=$(mktemp build/.rdi-forge-check.XXXXXX)
jar=(build/libs/rebirth_beyond_villagers-*.jar)
python3 -E tools/engineering/evidence.py forge-finish "$before" "$REBIRTH_TRIAL_ID" \
  build/check.log "${jar[0]}" > "$receipt"
mv "$receipt" build/rdi-forge-check.json
