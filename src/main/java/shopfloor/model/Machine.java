package shopfloor.model;

/**
 * One machine. Speed is in per mille of nominal: 1250 runs a quarter faster
 * than the routing says, 800 a fifth slower.
 */
public record Machine(int id, int plant, int type, int speedPermille, int calendar, int initialFamily) {
}
