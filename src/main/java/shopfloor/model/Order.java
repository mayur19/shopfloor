package shopfloor.model;

/**
 * A production order. Its operations are contiguous: ids firstOp ..
 * firstOp + opCount - 1, in routing order.
 */
public record Order(int id, int plant, int product, int qty, int release, int due, int priority,
                    int firstOp, int opCount) {
}
