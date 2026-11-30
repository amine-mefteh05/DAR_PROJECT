#!/usr/bin/env bash
# Builds and starts the whole RESQNET backend in Docker (infrastructure, CORBA engine, server, fleet simulation).
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose up -d --build
echo "Waiting for the coordination server to become healthy..."
for _ in $(seq 1 60); do
  [ "$(docker inspect --format '{{.State.Health.Status}}' resqnet-server)" = "healthy" ] && break
  sleep 2
done
docker compose ps
echo "Backend ready. Start an operator console with: ./scripts/start-console.sh [demo-user]"
