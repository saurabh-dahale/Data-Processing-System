package main

import (
	"fmt"
	"strings"
)

// Task is one unit of work. Like its Java counterpart it carries no mutable
// state, so it can cross goroutine boundaries without any synchronisation of
// its own. In Go that is not merely good practice: a value sent over a channel
// is owned by the receiver afterwards, and sharing a mutable task would defeat
// the channel's guarantee.
//
// A task with a blank payload is poisoned. The generator plants these so the
// error path runs in a normal execution rather than only existing in source.
type Task struct {
	ID      int
	Payload string
}

func (t Task) IsPoisoned() bool {
	return strings.TrimSpace(t.Payload) == ""
}

func (t Task) String() string {
	return fmt.Sprintf("Task#%d", t.ID)
}
