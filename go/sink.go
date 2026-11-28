package main

import (
	"bufio"
	"fmt"
	"os"
	"sync"
)

// ResultSink is the shared output: an in-memory slice and a file, both guarded
// by one mutex. Go offers a channel-based alternative, a single writer
// goroutine owning the file and receiving results, which removes the mutex
// entirely. A mutex is used here so the comparison with Java is on the same
// footing, and the report discusses the alternative.
//
// The writer is deliberately fragile: failAt makes one write fail, so a normal
// run shows an I/O error being returned, checked, logged and survived.
type ResultSink struct {
	mu            sync.Mutex
	results       []string
	file          *os.File
	writer        *bufio.Writer
	failAt        int
	written       int
	writeFailures int
}

// NewResultSink returns an error rather than panicking, which is the Go
// convention: the caller decides whether a missing output file is fatal.
func NewResultSink(path string, failAt int) (*ResultSink, error) {
	f, err := os.Create(path)
	if err != nil {
		return nil, fmt.Errorf("creating %s: %w", path, err)
	}
	return &ResultSink{file: f, writer: bufio.NewWriter(f), failAt: failAt}, nil
}

// Record stores one result. A write failure is logged and swallowed, because
// losing one line is not a reason to abandon the batch.
func (s *ResultSink) Record(line string, log *Logger, worker string) {
	s.mu.Lock()
	defer s.mu.Unlock()

	s.results = append(s.results, line)
	s.written++

	var err error
	if s.written == s.failAt {
		err = fmt.Errorf("simulated disk error writing record %d", s.written)
	} else {
		_, err = s.writer.WriteString(line + "\n")
	}
	// The error is checked immediately after the operation that can produce
	// it. Go has no exception to propagate, so an unchecked error here would
	// simply vanish.
	if err != nil {
		s.writeFailures++
		log.Error(worker, fmt.Sprintf(
			"could not write to the results file: %v. The record is kept in "+
				"memory and the run continues.", err))
	}
}

func (s *ResultSink) Recorded() int {
	s.mu.Lock()
	defer s.mu.Unlock()
	return len(s.results)
}

func (s *ResultSink) WriteFailures() int {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.writeFailures
}

// Close flushes and closes the file. Both steps can fail and both are
// reported, because a flush error means results were lost even though every
// individual write appeared to succeed.
func (s *ResultSink) Close() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if err := s.writer.Flush(); err != nil {
		s.file.Close()
		return fmt.Errorf("flushing results: %w", err)
	}
	if err := s.file.Close(); err != nil {
		return fmt.Errorf("closing results: %w", err)
	}
	return nil
}
