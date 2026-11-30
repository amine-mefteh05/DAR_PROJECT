#!/usr/bin/env bash
# Starts a JavaFX operator console (requires JDK 21: set JAVA_HOME accordingly).
# Usage: ./scripts/start-console.sh [demo-user]   e.g. ./scripts/start-console.sh ariana.dispatch
set -euo pipefail
cd "$(dirname "$0")/.."
jar=resqnet-console/target/resqnet-console.jar
[ -f "$jar" ] || ./mvnw -B -q -pl resqnet-console -am -DskipTests package
args=()
[ $# -ge 1 ] && args+=("-Dresqnet.autologin=$1")
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" "${args[@]}" -jar "$jar"
