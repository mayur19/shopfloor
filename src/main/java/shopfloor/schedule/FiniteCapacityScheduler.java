package shopfloor.schedule;

import shopfloor.model.PlantModel;
import shopfloor.util.NotImplemented;

/**
 * The production scheduler: finite capacity, sequence-dependent setups,
 * calendars, material availability and transfer lags, all 40 plants on four
 * cores. See docs/SPEC.md section 6 for the objectives and docs/TASKS.md
 * milestone M3 for the plan.
 */
public final class FiniteCapacityScheduler implements Scheduler {
    @Override
    public Schedule schedule(PlantModel model) {
        throw new NotImplemented("SF-301", "finite-capacity scheduler");
    }
}
