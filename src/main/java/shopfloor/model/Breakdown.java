package shopfloor.model;

/** A machine that stops at {@code start} and is unusable for {@code duration} minutes. */
public record Breakdown(int scenario, int machine, int start, int duration) {
    public int end() {
        return start + duration;
    }
}
