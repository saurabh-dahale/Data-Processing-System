package dps;

import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One worker. Pulls tasks until the queue is closed and drained, processes
 * each, and writes the result to the shared sink.
 *
 * The run method catches rather than throws, because a task that fails is a
 * data problem and not a reason to lose a worker. The one exception is
 * interruption, which is a request to stop and is honoured by restoring the
 * flag and returning.
 */
public final class Worker implements Runnable {
    private final String name;
    private final TaskQueue queue;
    private final ResultSink sink;
    private final Logger log;
    private final AtomicInteger processedTotal;
    private final AtomicInteger failedTotal;

    private int processed = 0;
    private int failed = 0;

    public Worker(String name, TaskQueue queue, ResultSink sink, Logger log,
                  AtomicInteger processedTotal, AtomicInteger failedTotal) {
        this.name = name;
        this.queue = queue;
        this.sink = sink;
        this.log = log;
        this.processedTotal = processedTotal;
        this.failedTotal = failedTotal;
    }

    /**
     * The work itself. A short sleep stands in for computation, and a poisoned
     * payload raises the exception the error handling exists to catch.
     */
    private String process(Task task) throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextInt(20, 80));
        if (task.isPoisoned()) {
            throw new IllegalArgumentException(
                    "empty payload in " + task + ", cannot be processed");
        }
        String[] words = task.payload().trim().split("\\s+");
        int checksum = 0;
        for (char c : task.payload().toCharArray()) {
            checksum = (checksum * 31 + c) & 0xFFFF;
        }
        return String.format("%-9s %-8s words=%-3d checksum=0x%04X  %s",
                name, task, words.length, checksum, task.payload());
    }

    @Override
    public void run() {
        log.info(name, "started");
        try {
            while (true) {
                Optional<Task> next = queue.getTask();
                if (!next.isPresent()) {
                    break;          // queue closed and drained
                }
                Task task = next.get();
                try {
                    sink.record(process(task), log, name);
                    processed++;
                    processedTotal.incrementAndGet();
                } catch (IllegalArgumentException e) {
                    // A bad record. Logged and skipped so the batch survives it.
                    failed++;
                    failedTotal.incrementAndGet();
                    log.warn(name, "rejected " + task + ": " + e.getMessage());
                }
            }
        } catch (InterruptedException e) {
            // Restoring the flag is what lets the pool above notice that this
            // thread was asked to stop. Swallowing it silently is the classic
            // way an interrupt gets lost.
            Thread.currentThread().interrupt();
            log.error(name, "interrupted while waiting for work, stopping early");
        } finally {
            log.info(name, String.format(
                    "finished, %d processed, %d rejected", processed, failed));
        }
    }

    public String name() {
        return name;
    }

    public int processed() {
        return processed;
    }

    public int failed() {
        return failed;
    }
}
