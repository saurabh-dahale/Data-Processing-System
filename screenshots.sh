#!/usr/bin/env bash
# Produces the five screens the report's appendix needs, pausing after each.
# Run from the repository root:  bash screenshots.sh
#
# Java runs natively. Go runs natively if the toolchain is installed and
# otherwise in the official golang container, so nothing has to be installed
# to reproduce this.
set -uo pipefail
cd "$(dirname "$0")"

for t in java javac; do
  command -v $t >/dev/null || { echo "missing: $t"; exit 1; }
done

GO_IMAGE=golang:1.24
if command -v go >/dev/null; then
  GO_NATIVE=yes
else
  GO_NATIVE=no
  command -v docker >/dev/null || {
    echo "Go is not installed and docker is not available either."
    echo "Install Go with 'brew install go', or run this where docker is."
    exit 1
  }
  echo "Go is not installed locally, using the $GO_IMAGE container instead."
fi

# Runs a command in the go/ directory, natively or in the container.
gorun() {
  if [ "$GO_NATIVE" = yes ]; then
    ( cd go && "$@" )
  else
    docker run --rm -u "$(id -u):$(id -g)" \
      -v "$PWD/go":/w -w /w \
      -e GOCACHE=/tmp/gocache -e GOFLAGS=-buildvcs=false \
      "$GO_IMAGE" "$@"
  fi
}

banner() { echo; echo "############ SCREEN $1: $2"; echo; }
pause()  { read -rp "capture, then press enter "; }

banner 1 "Java, the shared queue: ReentrantLock, Condition, timed await"
sed -n '20,60p' java/src/dps/TaskQueue.java
pause

banner 2 "Java, sample output: 24 tasks, 4 workers, all three faults firing"
bash java/run.sh 24 4 results_java.txt
pause

banner 3 "Go, the same queue as a channel, and the worker's defers"
sed -n '1,30p' go/queue.go
echo "   ---- worker.go, the goroutine body ----"
sed -n '/^\/\/ Run is the goroutine body/,/^	log.Info(w.Name, "started")/p' go/worker.go
pause

banner 4 "Go, sample output: the same 24 tasks and 4 workers"
gorun go run . 24 4 results_go.txt
pause

banner 5 "Go race detector, 100 tasks across 8 workers, no races reported"
gorun go run -race . 100 8 race_check.txt 2>&1 | tail -8
echo
echo "done. five screens."
