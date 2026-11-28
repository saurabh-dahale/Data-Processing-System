package main

import (
	"fmt"
	"math/rand"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

// Worker drains the queue until it is closed, processes each task and writes
// the result to the shared sink.
type Worker struct {
	Name      string
	Processed int
	Failed    int
}

// process does the work. A short sleep stands in for computation, and a
// poisoned payload produces an error rather than a panic: in Go a bad record
// is an ordinary return value, not an exceptional control flow.
func (w *Worker) process(t Task) (string, error) {
	time.Sleep(time.Duration(20+rand.Intn(60)) * time.Millisecond)
	if t.IsPoisoned() {
		return "", fmt.Errorf("empty payload in %s, cannot be processed", t)
	}
	words := strings.Fields(t.Payload)
	checksum := 0
	for _, c := range t.Payload {
		checksum = (checksum*31 + int(c)) & 0xFFFF
	}
	return fmt.Sprintf("%-9s %-8s words=%-3d checksum=0x%04X  %s",
		w.Name, t, len(words), checksum, t.Payload), nil
}

// Run is the goroutine body. The deferred calls run however this function
// exits, including on a panic, which is Go's equivalent of a finally block and
// the reason wg.Done is never missed.
func (w *Worker) Run(q *TaskQueue, sink *ResultSink, log *Logger,
	wg *sync.WaitGroup, processedTotal, failedTotal *int64) {

	defer wg.Done()
	defer func() {
		log.Info(w.Name, fmt.Sprintf("finished, %d processed, %d rejected",
			w.Processed, w.Failed))
	}()
	// A panic in one goroutine takes down the whole program, so a worker that
	// might process untrusted data recovers rather than letting one bad record
	// end the run. Nothing here panics today, which is exactly why the guard
	// belongs here rather than being added after the first crash.
	defer func() {
		if r := recover(); r != nil {
			log.Error(w.Name, fmt.Sprintf("recovered from panic: %v", r))
		}
	}()

	log.Info(w.Name, "started")

	// The range ends on its own when the channel is closed and drained. No
	// sentinel value, no closed flag, no timeout.
	for task := range q.Tasks() {
		line, err := w.process(task)
		if err != nil {
			w.Failed++
			atomic.AddInt64(failedTotal, 1)
			log.Warn(w.Name, fmt.Sprintf("rejected %s: %v", task, err))
			continue
		}
		sink.Record(line, log, w.Name)
		w.Processed++
		atomic.AddInt64(processedTotal, 1)
	}
}
