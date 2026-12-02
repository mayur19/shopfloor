package shopfloor.model;

/**
 * A group of interchangeable machines inside one plant (a work centre).
 * Every operation names a type, and may further restrict itself to a subset
 * of that type's machines. Setup times are defined per type between product
 * families.
 */
public record MachineType(int id, int plant, int families, boolean nonInterruptible) {
}
