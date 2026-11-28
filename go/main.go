// A multi-threaded data processing system in Go.
//
// A pool of worker goroutines drains a shared channel, processes each record
// and writes the result to a shared sink backed by a file. Two faults are
// planted on purpose so that a normal run demonstrates the error handling
// rather than merely containing it: every seventh record has an empty payload,
// and one write to the results file fails.
//
// Usage: go run . [tasks] [workers] [outputFile]
package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"sync"
	"time"
)

const (
	poisonEvery       = 7
	failWriteAtRecord = 11
)

var sample = []string{
	"sensor alpha temperature 21.4 humidity 48",
	"sensor beta pressure 1013 altitude 112",
	"gateway heartbeat ok latency 32ms",
	"sensor gamma vibration 0.07 axis z",
	"gateway sync complete records 128",
}

func argInt(args []string, i, fallback int) int {
	if len(args) > i {
		if v, err := strconv.Atoi(args[i]); err == nil {
			return v
		}
	}
	return fallback
}

func main() {
	args := os.Args[1:]
	taskCount := argInt(args, 0, 24)
	workerCount := argInt(args, 1, 4)
	output := "results_go.txt"
	if len(args) > 2 {
		output = args[2]
	}

	log := &Logger{}
	log.Info("main", fmt.Sprintf(
		"starting with %d tasks and %d workers, writing to %s",
		taskCount, workerCount, output))

	start := time.Now()

	sink, err := NewResultSink(output, failWriteAtRecord)
	if err != nil {
		// Nothing useful can be written, so this one is fatal. The error is
		// checked at the point it is returned, which is the whole of Go's
		// error discipline.
		log.Error("main", fmt.Sprintf("fatal file error: %v", err))
		os.Exit(1)
	}
	// Deferred so the file is flushed on every path out of main. The flush
	// error is reported rather than discarded, because a silent flush failure
	// loses results that every individual write reported as successful.
	defer func() {
		if cerr := sink.Close(); cerr != nil {
			log.Error("main", fmt.Sprintf("closing the sink: %v", cerr))
		}
	}()

	queue := NewTaskQueue(taskCount)
	for i := 1; i <= taskCount; i++ {
		payload := ""
		if i%poisonEvery != 0 {
			payload = fmt.Sprintf("%s seq=%d", sample[i%len(sample)], i)
		}
		queue.AddTask(Task{ID: i, Payload: payload})
	}
	log.Info("main", fmt.Sprintf(
		"%d tasks queued, %d of them deliberately empty",
		queue.Len(), taskCount/poisonEvery))

	var wg sync.WaitGroup
	var processedTotal, failedTotal int64
	workers := make([]*Worker, 0, workerCount)
	for w := 1; w <= workerCount; w++ {
		worker := &Worker{Name: fmt.Sprintf("worker-%d", w)}
		workers = append(workers, worker)
		wg.Add(1)
		go worker.Run(queue, sink, log, &wg, &processedTotal, &failedTotal)
	}

	// Closing the channel is what lets the workers finish. Without it their
	// range loops would block forever, which is the deadlock this design has
	// to avoid. The producer closes, never a consumer.
	queue.Close()
	wg.Wait()

	summarise(log, workers, sink, taskCount,
		int(processedTotal), int(failedTotal), time.Since(start), output)
}

func summarise(log *Logger, workers []*Worker, sink *ResultSink, taskCount,
	processed, failed int, elapsed time.Duration, output string) {

	log.Info("main", "------------------------------------------------")
	for _, w := range workers {
		log.Info("main", fmt.Sprintf("%-9s processed %2d, rejected %d",
			w.Name, w.Processed, w.Failed))
	}
	log.Info("main", fmt.Sprintf(
		"%d tasks, %d processed, %d rejected, %d write failures, %d ms",
		taskCount, processed, failed, sink.WriteFailures(),
		elapsed.Milliseconds()))

	// The accounting check. Every task must be processed exactly once or
	// rejected exactly once. A duplicate or a missing record would mean the
	// channel is being misused, which is what this check exists to catch.
	if processed+failed == taskCount && sink.Recorded() == processed {
		log.Info("main", "accounting checks out: every task handled exactly once")
	} else {
		log.Error("main", fmt.Sprintf(
			"ACCOUNTING FAILURE: %d of %d tasks accounted for, "+
				"%d results recorded for %d processed",
			processed+failed, taskCount, sink.Recorded(), processed))
	}
	abs, err := filepath.Abs(output)
	if err != nil {
		abs = output // reporting the relative path beats reporting nothing
	}
	log.Info("main", "results written to "+abs)
}
