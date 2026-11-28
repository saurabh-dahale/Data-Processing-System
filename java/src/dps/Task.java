package dps;

/**
 * One unit of work. Immutable, so a task can be handed between threads without
 * any synchronisation of its own: the only shared mutable state in this system
 * is the queue and the result sink, which is what keeps the locking small
 * enough to reason about.
 *
 * A task whose payload is blank is a poisoned record. The generator plants
 * these deliberately so that the exception path is exercised by a normal run
 * rather than only existing in the source.
 */
public final class Task {
    private final int id;
    private final String payload;

    public Task(int id, String payload) {
        this.id = id;
        this.payload = payload;
    }

    public int id() {
        return id;
    }

    public String payload() {
        return payload;
    }

    public boolean isPoisoned() {
        return payload == null || payload.trim().isEmpty();
    }

    @Override
    public String toString() {
        return "Task#" + id;
    }
}
