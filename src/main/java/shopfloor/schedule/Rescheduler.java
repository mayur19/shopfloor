package shopfloor.schedule;

import shopfloor.model.Breakdown;
import shopfloor.model.PlantModel;
import shopfloor.util.NotImplemented;

/**
 * Repairs a running schedule after a breakdown: frozen work stays put, the
 * interrupted operation restarts, and everything downstream that is affected
 * moves. Must answer in under five seconds at full load (budget B02).
 */
public final class Rescheduler {
    private final PlantModel model;

    public Rescheduler(PlantModel model) {
        this.model = model;
    }

    public Schedule repair(Schedule running, Breakdown breakdown) {
        if (model == null || running == null || breakdown == null) {
            throw new IllegalArgumentException("model, schedule and breakdown are required");
        }
        throw new NotImplemented("SF-401", "breakdown rescheduling");
    }
}
