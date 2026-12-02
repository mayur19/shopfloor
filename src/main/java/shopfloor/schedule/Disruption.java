package shopfloor.schedule;

import shopfloor.model.Breakdown;

/**
 * Context for checking a repaired schedule: the schedule that was running
 * and the breakdown that hit it. See docs/SPEC.md section 5 for which work
 * is frozen.
 */
public record Disruption(Schedule baseline, Breakdown breakdown) {

    /** True if the baseline assignment {@code a} must appear unchanged in the repair. */
    public boolean frozen(Assignment a) {
        int t = breakdown.start();
        if (a.machine() == breakdown.machine()) {
            return a.end() <= t;
        }
        return a.start() < t;
    }
}
