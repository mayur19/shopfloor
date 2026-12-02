package shopfloor.schedule;

import shopfloor.model.PlantModel;

/** Builds a complete schedule for every operation in the model. */
public interface Scheduler {
    Schedule schedule(PlantModel model);
}
