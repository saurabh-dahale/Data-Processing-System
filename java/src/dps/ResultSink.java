package dps;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The shared output. Every worker writes here, so both the in-memory list and
 * the file handle are guarded by one lock. One lock rather than two because
 * two locks taken in different orders is how deadlocks are built, and nothing
 * here is contended enough to justify the risk.
 *
 * The writer is deliberately fragile: failAtRecord makes one write throw, so a
 * normal run demonstrates that an IOException on the shared resource is caught,
 * logged, and does not take the worker or the run down with it.
 */
public final class ResultSink implements AutoCloseable {
    private final ReentrantLock lock = new ReentrantLock();
    private final List<String> results = new ArrayList<>();
    private final BufferedWriter writer;
    private final int failAtRecord;
    private int written = 0;
    private int writeFailures = 0;

    public ResultSink(Path output, int failAtRecord) throws IOException {
        // Opening the file can fail, and the caller is the right place to
        // decide that, so the IOException is declared rather than swallowed.
        this.writer = Files.newBufferedWriter(output);
        this.failAtRecord = failAtRecord;
    }

    /**
     * Records one result. Returns normally on a write failure after logging it,
     * because losing one line of output is not a reason to abandon the batch.
     */
    public void record(String line, Logger log, String worker) {
        lock.lock();
        try {
            results.add(line);
            written++;
            if (written == failAtRecord) {
                throw new IOException(
                        "simulated disk error writing record " + written);
            }
            writer.write(line);
            writer.newLine();
        } catch (IOException e) {
            writeFailures++;
            log.error(worker, "could not write to the results file: "
                    + e.getMessage() + ". The record is kept in memory and the "
                    + "run continues.");
        } finally {
            lock.unlock();
        }
    }

    public int recorded() {
        lock.lock();
        try {
            return results.size();
        } finally {
            lock.unlock();
        }
    }

    public int writeFailures() {
        lock.lock();
        try {
            return writeFailures;
        } finally {
            lock.unlock();
        }
    }

    public List<String> snapshot() {
        lock.lock();
        try {
            return Collections.unmodifiableList(new ArrayList<>(results));
        } finally {
            lock.unlock();
        }
    }

    /** Implements AutoCloseable so try-with-resources flushes the file. */
    @Override
    public void close() throws IOException {
        lock.lock();
        try {
            writer.flush();
            writer.close();
        } finally {
            lock.unlock();
        }
    }
}
