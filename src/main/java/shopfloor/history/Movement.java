package shopfloor.history;

/**
 * One row of the movement history. {@code seq} is posting order, {@code time}
 * is effective time in minutes; the two disagree for late postings. Unused
 * columns hold -1.
 */
public record Movement(long seq, int time, MovementType type, int plant, int batch, int material, long qty,
                       int from, int order, long reverses) {

    public static final String[] HEADER = {"seq", "time", "type", "plant", "batch", "material", "qty", "from",
        "order", "reverses"};

    public static Movement parse(String[] c) {
        return new Movement(Long.parseLong(c[0]), Integer.parseInt(c[1]), MovementType.valueOf(c[2]),
                Integer.parseInt(c[3]), Integer.parseInt(c[4]), Integer.parseInt(c[5]), Long.parseLong(c[6]),
                Integer.parseInt(c[7]), Integer.parseInt(c[8]), Long.parseLong(c[9]));
    }
}
