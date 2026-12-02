package shopfloor.gen;

import java.util.List;

/**
 * Named data sizes. "full" is the size the budgets are written for; the
 * others exist so the code can be developed and tested on a laptop. Runs at
 * anything other than full are reported as NOT ELIGIBLE against budgets.
 */
public record Profile(String name, int plants, int machines, int operations, long movements,
                      int breakdowns, int plantedInstances) {

    public static final Profile TINY = new Profile("tiny", 1, 12, 2_000, 20_000L, 5, 4);
    public static final Profile SMALL = new Profile("small", 2, 120, 50_000, 1_000_000L, 10, 8);
    public static final Profile MEDIUM = new Profile("medium", 8, 1_000, 400_000, 10_000_000L, 25, 12);
    public static final Profile FULL = new Profile("full", 40, 5_000, 2_000_000, 50_000_000L, 50, 20);

    public static List<Profile> all() {
        return List.of(TINY, SMALL, MEDIUM, FULL);
    }

    public static Profile named(String name) {
        for (Profile p : all()) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        throw new IllegalArgumentException("unknown profile '" + name + "' (tiny, small, medium, full)");
    }

    public boolean isFull() {
        return this.equals(FULL);
    }
}
