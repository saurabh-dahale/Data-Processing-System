package dps;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A multi-threaded data processing system.
 *
 * A fixed pool of workers drains a shared queue, processes each record and
 * writes the result to a shared sink backed by a file. Two faults are planted
 * on purpose so that a normal run demonstrates the error handling rather than
 * merely containing it: every seventh record has an empty payload, and one
 * write to the results file fails.
 *
 * Usage: java dps.DataProcessingSystem [tasks] [workers] [outputFile]
 */
public final class DataProcessingSystem {

    private static final int POISON_EVERY = 7;
    private static final int FAIL_WRITE_AT_RECORD = 11;

    private static final String[] SAMPLE = {
        "sensor alpha temperature 21.4 humidity 48",
        "sensor beta pressure 1013 altitude 112",
        "gateway heartbeat ok latency 32ms",
        "sensor gamma vibration 0.07 axis z",
        "gateway sync complete records 128",
    };

    public static void main(String[] args) {
        int taskCount = args.length > 0 ? Integer.parseInt(args[0]) : 24;
        int workerCount = args.length > 1 ? Integer.parseInt(args[1]) : 4;
        Path output = Paths.get(args.length > 2 ? args[2] : "results_java.txt");

        Logger log = new Logger();
        TaskQueue queue = new TaskQueue();
        AtomicInteger processedTotal = new AtomicInteger();
        AtomicInteger failedTotal = new AtomicInteger();

        log.info("main", String.format(
                "starting with %d tasks and %d workers, writing to %s",
                taskCount, workerCount, output));

        long start = System.nanoTime();

        // try-with-resources guarantees the file is flushed and closed on every
        // path out of this block, including an exception.
        try (ResultSink sink = new ResultSink(output, FAIL_WRITE_AT_RECORD)) {

            for (int i = 1; i <= taskCount; i++) {
                String payload = (i % POISON_EVERY == 0)
                        ? "" : SAMPLE[i % SAMPLE.length] + " seq=" + i;
                queue.addTask(new Task(i, payload));
            }
            log.info("main", queue.size() + " tasks queued, "
                    + (taskCount / POISON_EVERY) + " of them deliberately empty");

            List<Worker> workers = new ArrayList<>();
            ExecutorService pool = Executors.newFixedThreadPool(workerCount);
            try {
                for (int w = 1; w <= workerCount; w++) {
                    Worker worker = new Worker("worker-" + w, queue, sink, log,
                            processedTotal, failedTotal);
                    workers.add(worker);
                    pool.execute(worker);
                }
                // Closing the queue is what lets the workers finish. Without
                // it they would wait for work that never arrives, which is the
                // deadlock this design has to avoid.
                queue.close();
                pool.shutdown();
                if (!pool.awaitTermination(60, TimeUnit.SECONDS)) {
                    log.error("main", "workers did not finish in 60s, forcing shutdown");
                    pool.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                pool.shutdownNow();
                log.error("main", "interrupted while awaiting workers");
            }

            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            summarise(log, workers, sink, taskCount, processedTotal.get(),
                      failedTotal.get(), elapsedMs, output);

        } catch (IOException e) {
            // Opening or closing the results file failed. Nothing useful can be
            // written, so this one is fatal, and it is reported as such.
            log.error("main", "fatal file error: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void summarise(Logger log, List<Worker> workers,
                                  ResultSink sink, int taskCount,
                                  int processed, int failed, long elapsedMs,
                                  Path output) {
        log.info("main", "------------------------------------------------");
        for (Worker w : workers) {
            log.info("main", String.format("%-9s processed %2d, rejected %d",
                    w.name(), w.processed(), w.failed()));
        }
        log.info("main", String.format(
                "%d tasks, %d processed, %d rejected, %d write failures, %d ms",
                taskCount, processed, failed, sink.writeFailures(), elapsedMs));

        // The accounting check. Every task must be processed exactly once or
        // rejected exactly once. A duplicate or a missing record would mean the
        // queue's synchronisation is wrong, which is the whole point of it.
        int accounted = processed + failed;
        if (accounted == taskCount && sink.recorded() == processed) {
            log.info("main", "accounting checks out: every task handled exactly once");
        } else {
            log.error("main", String.format(
                    "ACCOUNTING FAILURE: %d of %d tasks accounted for, "
                    + "%d results recorded for %d processed",
                    accounted, taskCount, sink.recorded(), processed));
        }
        log.info("main", "results written to " + output.toAbsolutePath());
    }
}
