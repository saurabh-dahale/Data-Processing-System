#!/usr/bin/env bash
# Builds and runs the Go implementation.
#   ./run.sh [tasks] [workers] [outputFile]
#   ./run.sh --race ...   runs under the race detector instead
set -euo pipefail
cd "$(dirname "$0")"
if [ "${1:-}" = "--race" ]; then
  shift
  exec go run -race . "${1:-24}" "${2:-4}" "${3:-results_go.txt}"
fi
go build -o dps .
./dps "${1:-24}" "${2:-4}" "${3:-results_go.txt}"
