package dps;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The shared queue. A ReentrantLock with a Condition rather than a synchronized
 * block, for one reason that matters: Condition.await has a timed form, and a
 * worker that waits with a timeout cannot be stranded. A plain
 * Object.wait()/notify() pair would work until a notify arrived before the
 * matching wait, at which point a worker would sleep forever holding nothing
 * and the pool would never drain. The timeout makes that failure mode
 * impossible rather than unlikely.
 *
 * Termination uses a closed flag rather than poison pills. Poison pills require
 * exactly one pill per worker, so they break quietly if the worker count and
 * the pill count ever disagree. A flag plus signalAll wakes every waiter at
 * once and needs no arithmetic.
 */
public final class TaskQueue {
    private final Deque<Task> queue = new ArrayDeque<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private boolean closed = false;

    /** Longest a worker will block before rechecking the closed flag. */
    private static final long POLL_TIMEOUT_MS = 200;

    public void addTask(Task task) {
        lock.lock();
        try {
            if (closed) {
                throw new IllegalStateException("addTask on a closed queue");
            }
            queue.addLast(task);
            notEmpty.signal();
        } finally {
            // In a finally block so the lock is released even if the guard
            // above throws. This is the single most common way a Java program
            // deadlocks with explicit locks.
            lock.unlock();
        }
    }

    /**
     * Takes the next task, waiting if the queue is momentarily empty.
     *
     * @return the next task, or empty when the queue is closed and drained,
     *         which is the signal for a worker to finish.
     * @throws InterruptedException if the thread is interrupted while waiting,
     *         propagated so the caller decides what interruption means.
     */
    public Optional<Task> getTask() throws InterruptedException {
        lock.lock();
        try {
            while (queue.isEmpty()) {
                if (closed) {
                    return Optional.empty();
                }
                // Returns false on timeout. The return value is ignored because
                // the loop condition is rechecked either way, which also covers
                // spurious wakeups.
                notEmpty.await(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            }
            return Optional.of(queue.removeFirst());
        } finally {
            lock.unlock();
        }
    }

    /** No further tasks will be added. Workers drain what is left and stop. */
    public void close() {
        lock.lock();
        try {
            closed = true;
            notEmpty.signalAll();
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return queue.size();
        } finally {
            lock.unlock();
        }
    }
}
