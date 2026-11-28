package main

// TaskQueue is the shared queue, and in Go it is simply a channel.
//
// This is the clearest difference from the Java implementation. There is no
// lock, no condition variable and no closed flag, because a buffered channel
// already provides all three: sends and receives are safe from any number of
// goroutines, a receive on an empty channel blocks, and closing the channel
// wakes every blocked receiver at once. The range loop in the worker ends on
// its own when the channel is closed and drained, so the termination logic
// that needed explicit care in Java disappears.
//
// The wrapper exists only to give the two implementations the same shape, so
// the report can compare like with like. Idiomatic Go would pass the channel
// directly.
type TaskQueue struct {
	ch chan Task
}

func NewTaskQueue(capacity int) *TaskQueue {
	return &TaskQueue{ch: make(chan Task, capacity)}
}

// AddTask sends a task. A send on a closed channel panics rather than
// returning an error, which is why Close is called by the producer and only
// after the last send: in Go the sender owns the channel's lifetime.
func (q *TaskQueue) AddTask(t Task) {
	q.ch <- t
}

// Tasks exposes the receive side for range. The second return value of a
// channel receive reports whether the channel is still open, which is what the
// worker's range loop consumes implicitly.
func (q *TaskQueue) Tasks() <-chan Task {
	return q.ch
}

// Close signals that no further tasks will be sent.
func (q *TaskQueue) Close() {
	close(q.ch)
}

func (q *TaskQueue) Len() int {
	return len(q.ch)
}
