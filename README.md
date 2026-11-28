# Data Processing System: Java and Go

MSCS-632, Advanced Programming Languages. Saurabh Dahale.

A pool of worker threads drains a shared queue, processes each record and
writes the result to a shared sink backed by a file. The same system is built
twice, once with Java's locks and executors and once with Go's goroutines and
channels, so the two concurrency models can be compared on identical work.

## Running it

```
./java/run.sh [tasks] [workers] [outputFile]     # defaults: 24 4 results_java.txt
./go/run.sh   [tasks] [workers] [outputFile]
./go/run.sh --race 100 8                         # under the race detector
```

Neither implementation has dependencies. The Java source targets Java 8 so it
builds on an older JDK, and was checked with `javac --release 8`. The Go
screens fall back to the `golang:1.24` container when Go is not installed.

## The faults are deliberate

Error handling that never runs is error handling nobody has tested, so a normal
run exercises all three paths:

| Fault | How it is planted | What it proves |
|---|---|---|
| Malformed record | every 7th task has an empty payload | the task-level failure is caught, logged and skipped without losing the worker |
| Shared-resource I/O error | the 11th write to the results file fails | an `IOException` / returned error on the shared sink is survived, and the record is kept in memory |
| Empty queue | workers start before the queue is full and outrun the producer | a worker waiting on an empty queue is woken rather than stranded |

A run of 24 tasks therefore reports 21 processed, 3 rejected and 1 write
failure, which is why the results file holds one line fewer than the processed
count.

## How each language does it

| | Java | Go |
|---|---|---|
| Shared queue | `ArrayDeque` behind a `ReentrantLock` with a `Condition` | a buffered channel, safe by construction |
| Waiting | `Condition.await` with a timeout, so no worker can be stranded by a lost signal | a receive blocks and the runtime wakes it; no timeout needed |
| Termination | a `closed` flag plus `signalAll`, drained then exit | `close(ch)` ends every `range` loop at once |
| Worker management | `ExecutorService` with a fixed pool, `awaitTermination` | goroutines plus a `sync.WaitGroup` |
| Shared output | one `ReentrantLock` over the list and the writer | one `sync.Mutex`, released by `defer` |
| Failure signalling | exceptions, caught per task | error return values, checked at the call |
| Cleanup | `try-with-resources` and `finally` | `defer`, including a `recover` guard per goroutine |

## Verification

Both implementations were checked, not assumed:

- 20 consecutive runs of each at 40 tasks and 6 workers: the accounting check
  passed every time, meaning every task was processed exactly once or rejected
  exactly once.
- 60 tasks across 5 workers: 51 result lines, 51 unique task ids, zero
  duplicates, and exactly one missing id, which is the injected write failure.
- `go run -race` at 100 tasks and 8 workers reports no data races.
  `sample-output/go_race_run.txt` is that run.

## Layout

```
java/src/dps/   Task, TaskQueue, ResultSink, Logger, Worker, DataProcessingSystem
go/             task.go, queue.go, sink.go, logger.go, worker.go, main.go
sample-output/  console output and results files from both
```
