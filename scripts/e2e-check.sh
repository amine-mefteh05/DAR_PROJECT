#!/usr/bin/env bash
# End-to-end check of the running stack (start it first with scripts/start-backend.sh).
# Plays the demo narrative through RMI, CORBA, JMS and UDP and fails at the first unmet expectation.
# It leaves one resolved incident in the data: run scripts/reset-demo.sh before recording a demo.
set -euo pipefail
cd "$(dirname "$0")/.."
jar=resqnet-field-sim/target/resqnet-field-sim.jar
[ -f "$jar" ] || ./mvnw -B -q -pl resqnet-field-sim -am -DskipTests package
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$jar" scripts/e2e/EndToEndCheck.java
