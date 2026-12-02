package shopfloor.model;

/** Half-open interval of minutes [start, end). */
public record Interval(int start, int end) {
    public Interval {
        if (end < start) {
            throw new IllegalArgumentException("interval end before start: " + start + ".." + end);
        }
    }

    public int length() {
        return end - start;
    }
}
