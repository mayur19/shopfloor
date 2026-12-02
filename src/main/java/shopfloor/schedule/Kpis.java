package shopfloor.schedule;

/**
 * Schedule quality figures. Only meaningful for a valid schedule.
 *
 * @param makespan          latest end minute
 * @param weightedTardiness sum over orders of priority x minutes late
 * @param lateOrders        orders finishing after their due minute
 * @param setupMinutes      total working minutes spent on setups
 * @param moved             unfrozen operations whose machine or start changed against the baseline (repairs only)
 */
public record Kpis(long makespan, long weightedTardiness, long lateOrders, long setupMinutes, long moved) {
}
