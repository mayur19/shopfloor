package shopfloor.history;

/**
 * Kinds of material movement. docs/DATA.md gives the meaning of each column
 * for each kind; docs/SPEC.md section 7 gives the balance and genealogy rules.
 */
public enum MovementType {
    /** A raw batch arrives: +qty on {@code batch}. */
    RECEIVE,
    /** {@code qty} of {@code batch} is consumed by work order {@code order}. */
    ISSUE,
    /** Work order {@code order} produces new batch {@code batch} with {@code qty}. */
    PRODUCE,
    /** {@code qty} moves from parent {@code from} into new child {@code batch}. */
    SPLIT,
    /** {@code qty} moves from parent {@code from} into {@code batch}; one row per parent. */
    MERGE,
    /** {@code qty} of {@code batch} is written off. */
    SCRAP,
    /** A stock count correction: signed {@code qty} on {@code batch}. */
    ADJUST,
    /** {@code batch} moves to plant {@code plant}; quantity unchanged. */
    TRANSFER,
    /** {@code qty} of a finished {@code batch} leaves to a customer. */
    SHIP,
    /** Cancels movement {@code reverses} completely, as if it never happened. */
    REVERSAL
}
