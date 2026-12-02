package shopfloor.gen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import shopfloor.model.Arrival;
import shopfloor.model.Availability;
import shopfloor.model.Breakdown;
import shopfloor.model.Interval;
import shopfloor.model.Machine;
import shopfloor.model.MachineType;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;
import shopfloor.util.Rng;

/**
 * Seeded generator for the scheduling side: plants, work centres, machines,
 * calendars, setup matrices, products with routings, orders, raw material
 * arrivals and breakdown scenarios. The operation count of a profile is hit
 * exactly. Every plant is generated from its own child stream, so plant 17
 * looks the same whether or not plants 0..16 were generated first.
 */
public final class PlantGenerator {
    /** Twelve weeks of planning. */
    public static final int HORIZON = 12 * 7 * 1440;
    /** Calendars run four weeks past the horizon so late work still has somewhere to go. */
    public static final int CALENDAR_END = 16 * 7 * 1440;

    private final Profile profile;
    private final long seed;

    public PlantGenerator(Profile profile, long seed) {
        this.profile = profile;
        this.seed = seed;
    }

    public PlantModel generate() {
        PlantModel.Builder b = PlantModel.builder().plants(profile.plants()).horizon(HORIZON, CALENDAR_END);
        int[] machinesPer = split(profile.machines(), profile.plants(), Rng.derive(seed, 1));
        int[] opsPer = split(profile.operations(), profile.plants(), Rng.derive(seed, 2));
        int[] materialCount = {0};
        for (int p = 0; p < profile.plants(); p++) {
            new PlantBuild(b, p, machinesPer[p], opsPer[p], materialCount, Rng.derive(seed, 10, p)).run();
        }
        b.materials(materialCount[0]);
        addBreakdowns(b);
        return b.build();
    }

    /** Splits total into n parts of roughly equal size (within about 20%), summing exactly. */
    static int[] split(int total, int n, Rng r) {
        int[] w = new int[n];
        long sum = 0;
        for (int k = 0; k < n; k++) {
            w[k] = r.range(80, 120);
            sum += w[k];
        }
        int[] out = new int[n];
        int used = 0;
        for (int k = 0; k < n; k++) {
            out[k] = (int) (total * (long) w[k] / sum);
            used += out[k];
        }
        for (int k = 0; used < total; k = (k + 1) % n) {
            out[k]++;
            used++;
        }
        return out;
    }

    private void addBreakdowns(PlantModel.Builder b) {
        Rng r = Rng.derive(seed, 3);
        int machines = b.machinesView().size();
        for (int s = 0; s < profile.breakdowns(); s++) {
            int m = r.nextInt(machines);
            int start = r.range(HORIZON / 10, HORIZON * 6 / 10);
            b.breakdown(new Breakdown(s, m, start, r.logRange(30, 2880)));
        }
    }

    /** Generation state for one plant. */
    private static final class PlantBuild {
        private final PlantModel.Builder b;
        private final int plant;
        private final int machineCount;
        private final int opCount;
        private final int[] materialCount;
        private final Rng r;
        private final List<Integer> typeIds = new ArrayList<>();
        private final List<List<Integer>> machinesOfType = new ArrayList<>();
        private final List<Integer> materialIds = new ArrayList<>();
        private final List<Step[]> products = new ArrayList<>();
        private int firstOrder;
        private int firstOp;

        PlantBuild(PlantModel.Builder b, int plant, int machines, int ops, int[] materialCount, Rng r) {
            this.b = b;
            this.plant = plant;
            this.machineCount = machines;
            this.opCount = ops;
            this.materialCount = materialCount;
            this.r = r;
        }

        void run() {
            List<Integer> calendarIds = buildCalendars();
            buildTypesAndMachines(calendarIds);
            buildMaterials();
            buildProducts();
            firstOrder = b.ordersView().size();
            firstOp = b.operationCount();
            buildOrders();
            calibrate();
            relaxNonInterruptible();
            setDueDates();
            buildArrivals();
        }

        private List<Integer> buildCalendars() {
            Set<Integer> holidays = new HashSet<>();
            int nh = r.range(2, 4);
            while (holidays.size() < nh) {
                holidays.add(r.range(3, CALENDAR_END / 1440 - 1));
            }
            List<Calendars> pool = new ArrayList<>(List.of(Calendars.values()));
            int np = r.range(2, 3);
            List<Integer> ids = new ArrayList<>();
            for (int k = 0; k < np; k++) {
                Calendars c = pool.remove(r.nextInt(pool.size()));
                ids.add(b.calendarsView().size());
                b.calendar(c.build(CALENDAR_END, holidays));
            }
            return ids;
        }

        private void buildTypesAndMachines(List<Integer> calendarIds) {
            int nTypes = Math.max(1, Math.min(r.range(10, 18), machineCount / 3));
            int[] perType = new int[nTypes];
            int[] weights = new int[nTypes];
            int wsum = 0;
            for (int t = 0; t < nTypes; t++) {
                perType[t] = 1;
                weights[t] = r.range(1, 5);
                wsum += weights[t];
            }
            for (int left = machineCount - nTypes; left > 0; left--) {
                int pick = r.nextInt(wsum);
                int t = 0;
                while (pick >= weights[t]) {
                    pick -= weights[t++];
                }
                perType[t]++;
            }
            for (int t = 0; t < nTypes; t++) {
                int typeId = b.typeCount();
                int families = r.range(4, 14);
                boolean ni = r.chance(0.15);
                b.type(new MachineType(typeId, plant, families, ni), SetupMatrices.generate(families, r));
                typeIds.add(typeId);
                int cal = calendarIds.get(r.nextInt(calendarIds.size()));
                List<Integer> ms = new ArrayList<>();
                for (int k = 0; k < perType[t]; k++) {
                    int id = b.machinesView().size();
                    int c = r.chance(0.1) ? calendarIds.get(r.nextInt(calendarIds.size())) : cal;
                    b.machine(new Machine(id, plant, typeId, r.range(800, 1250), c, r.nextInt(families)));
                    addDowntime(id);
                    ms.add(id);
                }
                machinesOfType.add(ms);
            }
        }

        private void addDowntime(int machine) {
            int n = r.range(0, 3);
            for (int k = 0; k < n; k++) {
                int s = r.range(0, CALENDAR_END - 1000);
                b.downtime(machine, new Interval(s, s + r.range(120, 720)));
            }
        }

        private void buildMaterials() {
            int n = Math.max(2, Math.min(r.range(15, 40), opCount / 50 + 2));
            for (int k = 0; k < n; k++) {
                materialIds.add(materialCount[0]++);
            }
        }

        private record Step(int type, int family, int unitDeci, int lag, int[] eligible, int material, int perUnit) {
        }

        private void buildProducts() {
            int n = Math.max(3, Math.min(r.range(40, 120), opCount / 8));
            for (int p = 0; p < n; p++) {
                int len = r.range(3, 14);
                Step[] steps = new Step[len];
                int prevType = -1;
                for (int s = 0; s < len; s++) {
                    int ti = r.nextInt(typeIds.size());
                    if (typeIds.size() > 1 && ti == prevType) {
                        ti = (ti + 1 + r.nextInt(typeIds.size() - 1)) % typeIds.size();
                    }
                    prevType = ti;
                    int type = typeIds.get(ti);
                    int families = b.typeOf(type).families();
                    int[] elig = r.chance(0.15) ? subset(machinesOfType.get(ti)) : new int[0];
                    int lag = r.chance(0.6) ? 0 : r.logRange(5, 240);
                    int mat = s == 0 ? materialIds.get(r.nextInt(materialIds.size())) : -1;
                    int per = s == 0 ? r.range(1, 20) : 0;
                    steps[s] = new Step(type, r.nextInt(families), r.logRange(1, 60), lag, elig, mat, per);
                }
                products.add(steps);
            }
        }

        private int[] subset(List<Integer> ms) {
            int k = r.range(1, Math.max(1, ms.size() / 2));
            List<Integer> pool = new ArrayList<>(ms);
            int[] out = new int[k];
            for (int i = 0; i < k; i++) {
                out[i] = pool.remove(r.nextInt(pool.size()));
            }
            java.util.Arrays.sort(out);
            return out;
        }

        private void buildOrders() {
            int left = opCount;
            while (left > 0) {
                int prod = r.skewed(products.size(), 1.1);
                Step[] steps = products.get(prod);
                int len = Math.min(steps.length, left);
                int id = b.ordersView().size();
                int first = b.operationCount();
                int qty = r.logRange(1, 400);
                int release = r.range(0, HORIZON * 55 / 100);
                for (int s = 0; s < len; s++) {
                    Step st = steps[s];
                    int lag = s == len - 1 ? 0 : st.lag();
                    b.operation(new Operation(first + s, id, s, st.type(), st.family(), st.unitDeci(), lag,
                            b.typeOf(st.type()).nonInterruptible(), st.eligible(), st.material(), st.perUnit()));
                }
                b.order(new Order(id, plant, prod, qty, release, release, r.range(1, 5), first, len));
                left -= len;
            }
        }

        /** Scales unit times per work centre so each runs at a chosen utilisation. */
        private void calibrate() {
            int nTypes = typeIds.size();
            double[] demand = new double[nTypes];
            int base = typeIds.get(0);
            for (int id = firstOp; id < b.operationCount(); id++) {
                Operation op = b.operation(id);
                demand[op.type() - base] += b.ordersView().get(op.order()).qty() * (double) op.unitDeci() / 10.0;
            }
            double[] target = new double[nTypes];
            for (int t = 0; t < nTypes; t++) {
                target[t] = r.range(45, 75) / 100.0;
            }
            int bottlenecks = Math.min(nTypes, r.range(1, 2));
            for (int k = 0; k < bottlenecks; k++) {
                target[r.nextInt(nTypes)] = 0.85;
            }
            double[] factor = new double[nTypes];
            for (int t = 0; t < nTypes; t++) {
                double cap = 0;
                for (int m : machinesOfType.get(t)) {
                    Machine mm = b.machinesView().get(m);
                    Availability a = Availability.of(b.calendarsView().get(mm.calendar()), b.downtimeView(m));
                    cap += a.working(0, HORIZON) * mm.speedPermille() / 1000.0;
                }
                factor[t] = demand[t] <= 0 ? 1.0 : Math.min(20.0, target[t] * cap / demand[t]);
            }
            for (int id = firstOp; id < b.operationCount(); id++) {
                Operation op = b.operation(id);
                int u = (int) Math.max(1, Math.round(op.unitDeci() * factor[op.type() - base]));
                b.replaceOperation(withUnit(op, u, op.nonInterruptible()));
            }
        }

        private static Operation withUnit(Operation op, int unitDeci, boolean ni) {
            return new Operation(op.id(), op.order(), op.seq(), op.type(), op.family(), unitDeci, op.lagAfter(),
                    ni, op.eligible(), op.material(), op.materialPerUnit());
        }

        /** A non-interruptible step that cannot fit any shift of its machines becomes interruptible. */
        private void relaxNonInterruptible() {
            int base = typeIds.get(0);
            int[] shortest = new int[typeIds.size()];
            int[] slowest = new int[typeIds.size()];
            for (int t = 0; t < typeIds.size(); t++) {
                shortest[t] = Integer.MAX_VALUE;
                slowest[t] = Integer.MAX_VALUE;
                for (int m : machinesOfType.get(t)) {
                    Machine mm = b.machinesView().get(m);
                    Availability a = Availability.of(b.calendarsView().get(mm.calendar()), b.downtimeView(m));
                    shortest[t] = Math.min(shortest[t], a.shortestInterval());
                    slowest[t] = Math.min(slowest[t], mm.speedPermille());
                }
            }
            for (int id = firstOp; id < b.operationCount(); id++) {
                Operation op = b.operation(id);
                if (!op.nonInterruptible()) {
                    continue;
                }
                int t = op.type() - base;
                long qty = b.ordersView().get(op.order()).qty();
                long proc = (qty * op.unitDeci() * 100L + slowest[t] - 1) / slowest[t];
                if (proc > shortest[t] * 8L / 10) {
                    b.replaceOperation(withUnit(op, op.unitDeci(), false));
                }
            }
        }

        private void setDueDates() {
            for (int id = firstOrder; id < b.ordersView().size(); id++) {
                Order o = b.ordersView().get(id);
                long work = 0;
                for (int k = 0; k < o.opCount(); k++) {
                    Operation op = b.operation(o.firstOp() + k);
                    work += (o.qty() * (long) op.unitDeci() + 9) / 10 + op.lagAfter();
                }
                double slack = r.chance(0.08) ? r.range(105, 120) / 100.0 : r.range(130, 400) / 100.0;
                long due = o.release() + (long) Math.ceil(work * slack) + 1440;
                b.replaceOrder(new Order(o.id(), o.plant(), o.product(), o.qty(), o.release(),
                        (int) Math.min(due, HORIZON), o.priority(), o.firstOp(), o.opCount()));
            }
        }

        private void buildArrivals() {
            long[] demand = new long[materialIds.size()];
            int base = materialIds.get(0);
            for (int id = firstOp; id < b.operationCount(); id++) {
                Operation op = b.operation(id);
                if (op.material() >= 0) {
                    demand[op.material() - base] += (long) b.ordersView().get(op.order()).qty() * op.materialPerUnit();
                }
            }
            for (int k = 0; k < demand.length; k++) {
                if (demand[k] == 0) {
                    continue;
                }
                boolean tight = r.chance(0.2);
                long total = tight ? demand[k] : demand[k] * r.range(102, 110) / 100;
                int n = r.range(4, 10);
                int[] times = new int[n];
                long[] w = new long[n];
                long ws = 0;
                for (int i = 0; i < n; i++) {
                    times[i] = i == 0 ? 0 : r.range(1, HORIZON * 7 / 10);
                    w[i] = r.range(1, 10);
                    ws += w[i];
                }
                java.util.Arrays.sort(times);
                long used = 0;
                for (int i = 0; i < n; i++) {
                    long q = i == n - 1 ? total - used : total * w[i] / ws;
                    used += q;
                    if (q > 0) {
                        b.arrival(new Arrival(base + k, times[i], q));
                    }
                }
            }
        }
    }
}
