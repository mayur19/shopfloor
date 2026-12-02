package shopfloor.model;

/**
 * One step of an order's routing.
 *
 * @param unitDeci          processing time per unit in tenths of a minute at nominal speed
 * @param lagAfter          minimum calendar minutes between this step's end and the next step's start
 * @param nonInterruptible  processing must sit inside one available interval of the machine
 * @param eligible          machine ids allowed; empty means every machine of the type
 * @param material          raw material consumed when the step starts, or -1
 * @param materialPerUnit   material quantity per unit of the order
 */
public record Operation(int id, int order, int seq, int type, int family, int unitDeci, int lagAfter,
                        boolean nonInterruptible, int[] eligible, int material, int materialPerUnit) {

    public boolean allowsAll() {
        return eligible.length == 0;
    }

    public boolean allows(int machineId) {
        if (eligible.length == 0) {
            return true;
        }
        for (int m : eligible) {
            if (m == machineId) {
                return true;
            }
        }
        return false;
    }
}
