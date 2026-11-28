package dps;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.locks.ReentrantLock;

/**
 * A timestamped logger. System.out is itself synchronised, but two println
 * calls from different threads can still interleave within one logical line,
 * so the format and the write are held under one lock and emitted as a single
 * string.
 */
public final class Logger {
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private final ReentrantLock lock = new ReentrantLock();

    private void emit(String level, String who, String message) {
        lock.lock();
        try {
            System.out.printf("%s  %-5s  %-9s  %s%n",
                    LocalTime.now().format(TIME), level, who, message);
        } finally {
            lock.unlock();
        }
    }

    public void info(String who, String message) {
        emit("INFO", who, message);
    }

    public void warn(String who, String message) {
        emit("WARN", who, message);
    }

    public void error(String who, String message) {
        emit("ERROR", who, message);
    }
}
