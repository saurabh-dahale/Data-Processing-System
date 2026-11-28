package main

import (
	"fmt"
	"sync"
	"time"
)

// Logger serialises output. Writes to os.Stdout are not guaranteed atomic
// across goroutines, so the format and the write are held under one mutex and
// emitted as a single string, exactly as in the Java version.
type Logger struct {
	mu sync.Mutex
}

func (l *Logger) emit(level, who, message string) {
	l.mu.Lock()
	defer l.mu.Unlock() // released however this function returns
	fmt.Printf("%s  %-5s  %-9s  %s\n",
		time.Now().Format("15:04:05.000"), level, who, message)
}

func (l *Logger) Info(who, message string)  { l.emit("INFO", who, message) }
func (l *Logger) Warn(who, message string)  { l.emit("WARN", who, message) }
func (l *Logger) Error(who, message string) { l.emit("ERROR", who, message) }
