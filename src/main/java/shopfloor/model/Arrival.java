package shopfloor.model;

/** A delivery of raw material that becomes usable at {@code time}. */
public record Arrival(int material, int time, long qty) {
}
