#!/usr/bin/env bash
# Compiles and runs the Java implementation.
#   ./run.sh [tasks] [workers] [outputFile]
set -euo pipefail
cd "$(dirname "$0")"
unset JAVA_TOOL_OPTIONS          # keeps the console output clean
mkdir -p out
javac -d out src/dps/*.java
java -cp out dps.DataProcessingSystem "${1:-24}" "${2:-4}" "${3:-results_java.txt}"
