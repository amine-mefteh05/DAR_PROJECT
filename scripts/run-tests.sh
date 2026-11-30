#!/usr/bin/env bash
# Java unit + integration tests (needs Docker), then the Python engine tests inside its image.
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -B verify
# --no-cache-filter: always re-run pytest (Docker would otherwise reuse a cached result of the test stage)
docker build --no-cache-filter test -f decision-engine/Dockerfile --target test -t resqnet/decision-engine:test .
echo "All tests passed."
