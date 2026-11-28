#!/usr/bin/env bash
# Produces the five screens the report's appendix needs, pausing after each.
# Run from the repository root:  bash screenshots.sh
#
# Java runs natively. Go runs natively if the toolchain is installed and
# otherwise in the official golang container, so nothing has to be installed
# to reproduce this.
set -uo pipefail
cd "$(dirname "$0")"

GO_IMAGE=golang:1.24
if command -v go >/dev/null; then
  GO_NATIVE=yes
else
  GO_NATIVE=no
fi

need_java() {
  command -v javac >/dev/null && return 0
  echo "javac is not on PATH, so this screen cannot run. Install a JDK, or"
  echo "run it in a container: docker run --rm -v \"\$PWD\":/w -w /w \\"
  echo "  eclipse-temurin:21 bash java/run.sh 24 4 results_java.txt"
  return 1
}

need_go() {
  [ "$GO_NATIVE" = yes ] && return 0
  command -v docker >/dev/null && return 0
  echo "Go is not installed and docker is not available either."
  echo "Install Go with 'brew install go', or run this where docker is."
  return 1
}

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

# An optional argument reruns a single screen, so a retake costs one screen
# rather than all five:  bash screenshots.sh 2
ONLY="${1:-}"
want() { [ -z "$ONLY" ] || [ "$ONLY" = "$1" ]; }
banner() { echo; echo "############ SCREEN $1: $2"; echo; }
pause()  { [ -z "$ONLY" ] && read -rp "capture, then press enter " || true; }

if want 1; then
banner 1 "Java, the shared queue: ReentrantLock, Condition, timed await"
sed -n '20,60p' java/src/dps/TaskQueue.java
pause
fi

if want 2; then
banner 2 "Java, sample output: 24 tasks, 4 workers, all three faults firing"
need_java && bash java/run.sh 24 4 results_java.txt
pause
fi

if want 3; then
banner 3 "Go, the same queue as a channel, and the worker's defers"
sed -n '1,30p' go/queue.go
echo "   ---- worker.go, the goroutine body ----"
sed -n '/^\/\/ Run is the goroutine body/,/^	log.Info(w.Name, "started")/p' go/worker.go
pause
fi

if want 4; then
banner 4 "Go, sample output: the same 24 tasks and 4 workers"
need_go && gorun go run . 24 4 results_go.txt
pause
fi

if want 5; then
banner 5 "Go race detector, 100 tasks across 8 workers, no races reported"
need_go && gorun go run -race . 100 8 race_check.txt 2>&1 | tail -8
fi
echo
echo "done."
