package shopfloor.util;

/**
 * Thrown by every piece of Shopfloor that has not been written yet. The
 * message always names the task in docs/TASKS.md that will replace the stub,
 * so a failing runner can say what is blocking it.
 */
public final class NotImplemented extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String task;

    public NotImplemented(String task, String what) {
        super(what + " is not implemented yet (" + task + ")");
        this.task = task;
    }

    public String task() {
        return task;
    }

    /** Returns the task id if {@code t} or one of its causes is a NotImplemented. */
    public static String taskOf(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof NotImplemented ni) {
                return ni.task();
            }
        }
        return null;
    }
}
