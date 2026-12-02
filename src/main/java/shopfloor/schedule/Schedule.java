package shopfloor.schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** An immutable list of assignments, in no particular order. */
public final class Schedule {
    private final List<Assignment> assignments;

    public Schedule(List<Assignment> assignments) {
        this.assignments = Collections.unmodifiableList(new ArrayList<>(assignments));
    }

    public List<Assignment> assignments() {
        return assignments;
    }

    public int size() {
        return assignments.size();
    }

    /** Index from operation id to assignment; null where an operation is missing. */
    public Assignment[] byOperation(int operationCount) {
        Assignment[] out = new Assignment[operationCount];
        for (Assignment a : assignments) {
            if (a.op() >= 0 && a.op() < operationCount && out[a.op()] == null) {
                out[a.op()] = a;
            }
        }
        return out;
    }
}
