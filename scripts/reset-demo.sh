#!/usr/bin/env bash
# Erases PostgreSQL/Artemis data and restarts: the demo scenario is reloaded by Flyway.
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose down -v
docker compose up -d
