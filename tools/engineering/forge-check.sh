#!/usr/bin/env bash
set -euo pipefail
trial="run/rdi-gametest/${REBIRTH_TRIAL_ID:?Use tools/check}"
log="$trial/check.log"
junit="$trial/junit"
previous_junit=build/test-results/test
before=$(mktemp)
receipt=
trap 'rm -f "$before"; if [[ -n "$receipt" ]]; then rm -f "$receipt"; fi' EXIT
printf -v invocation '%q ' tools/check "$@"
python3 -E tools/engineering/evidence.py forge-start "$REBIRTH_TRIAL_ID" "$invocation" > "$before"
if [[ -d "$previous_junit" ]]; then
  mv "$previous_junit" "$trial/prior-junit"
fi
status=0
./gradlew --console plain "$@" --no-daemon "-PrdiGameTestTrial=$REBIRTH_TRIAL_ID" build gametestClasses launcherTestClasses smokeClasses runGameTestServer >"$log" 2>&1 || status=$?
mkdir -p build
cp "$log" build/check.log
if [[ "$status" != 0 ]]; then
  tail -50 "$log"
  exit "$status"
fi
log_sha=$(python3 -E -c 'import hashlib,sys; print(hashlib.sha256(open(sys.argv[1],"rb").read()).hexdigest())' "$log")
grep -E 'tests? (passed|completed)|TESTS COMPLETE|BUILD SUCCESSFUL|[0-9]+ tests? run' "$log"
if [[ -d "$previous_junit" ]]; then
  cp -R "$previous_junit" "$junit"
fi
python3 -E tools/verify_results.py "$log" "$junit"
python3 -E tools/communication.py "$log"
python3 -E tools/check_communication.py "$log"
test "$(jdeps --print-module-deps build/classes/java/domain)" = "java.base"
python3 -E tools/check_layers.py
python3 -E tools/audit_jar.py

# Bind the exact log examined by the validators to the audited production archive.
receipt=$(mktemp build/.rdi-forge-check.XXXXXX)
jar=(build/libs/rebirth_beyond_villagers-*.jar)
python3 -E tools/engineering/evidence.py forge-finish "$before" "$REBIRTH_TRIAL_ID" \
  "$log" "${jar[0]}" --log-sha256 "$log_sha" --junit "$junit" > "$receipt"
cp "$receipt" "$(dirname "$log")/receipt.json"
mv "$receipt" build/rdi-forge-check.json
