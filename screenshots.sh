#!/usr/bin/env bash
# Produces the five screens the report's appendix needs, pausing after each.
# Run from the repository root:  bash screenshots.sh
set -uo pipefail
cd "$(dirname "$0")"

for t in java javac go; do
  command -v $t >/dev/null || { echo "missing: $t. Install it, or run this in a container."; exit 1; }
done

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
bash go/run.sh 24 4 results_go.txt
pause

banner 5 "Go race detector, 100 tasks across 8 workers, no races reported"
bash go/run.sh --race 100 8 /tmp/race_check.txt 2>&1 | tail -8
echo
echo "done. five screens."
