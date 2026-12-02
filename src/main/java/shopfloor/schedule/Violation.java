package shopfloor.schedule;

/** One broken rule. {@code op} and {@code machine} are -1 when not applicable. */
public record Violation(Code code, int op, int machine, String detail) {

    /** Every rule the validator enforces; docs/SPEC.md section 4 defines each one. */
    public enum Code {
        /** An operation has no assignment. */
        MISSING,
        /** An operation is assigned more than once. */
        DUPLICATE,
        /** The assignment names an operation id that does not exist. */
        UNKNOWN_OP,
        /** The assignment names a machine id that does not exist. */
        UNKNOWN_MACHINE,
        /** The machine is of the wrong type or outside the operation's eligible set. */
        INELIGIBLE,
        /** setupStart, start and end are not ordered, or negative. */
        BAD_TIMES,
        /** Working minutes in [setupStart, start) differ from the sequence-dependent setup. */
        SETUP_TIME,
        /** Working minutes in [start, end) differ from the processing time on that machine. */
        PROC_TIME,
        /** A non-interruptible operation spans a break. */
        NOT_CONTIGUOUS,
        /** Two assignments occupy the same machine at the same minute. */
        DOUBLE_BOOKED,
        /** A step starts before its predecessor ended plus the transfer lag. */
        PRECEDENCE,
        /** The first step starts before the order is released. */
        RELEASE,
        /** A step starts before enough of its raw material has arrived. */
        MATERIAL,
        /** Work ends after the last calendar minute. */
        HORIZON,
        /** After a breakdown, work that had already started was moved or dropped. */
        FROZEN_CHANGED,
        /** After a breakdown, unfrozen work was placed before the breakdown time. */
        BEFORE_BREAKDOWN
    }
}
