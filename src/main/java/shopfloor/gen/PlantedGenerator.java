package shopfloor.gen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

import shopfloor.model.Interval;
import shopfloor.model.Machine;
import shopfloor.model.MachineType;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;
import shopfloor.schedule.Assignment;
import shopfloor.schedule.Schedule;
import shopfloor.util.Rng;

/**
 * Instances with a planted solution. Every machine is first packed with work
 * back to back (no idle time, real setups between families), and only then
 * are the pieces chained into orders whose precedence and release dates the
 * packing already satisfies. The packed schedule is therefore feasible, and
 * its makespan is a known target: the scheduler must come within 3% of it
 * (bar P1 in docs/SPEC.md).
 *
 * Planted instances use round-the-clock calendars and no materials, so they
 * isolate sequencing quality from calendar handling.
 */
public final class PlantedGenerator {

    /** The instance, the planted schedule and its makespan. */
    public record Planted(PlantModel model, Schedule schedule, long makespan) {
    }

    private record Piece(int machine, int type, int family, int proc, int setupStart, int start, int end) {
    }

    private static final class Chain {
        final int maxLen;
        final List<Piece> pieces = new ArrayList<>();
        int end;

        Chain(int maxLen) {
            this.maxLen = maxLen;
        }
    }

    private final long seed;

    public PlantedGenerator(long seed) {
        this.seed = seed;
    }

    public Planted generate(int plants, int machines, int operations) {
        if (machines < plants || operations < machines) {
            throw new IllegalArgumentException("need machines >= plants and operations >= machines");
        }
        PlantModel.Builder b = PlantModel.builder().plants(plants)
                .horizon(PlantGenerator.HORIZON, PlantGenerator.CALENDAR_END).materials(0);
        b.calendar(List.of(new Interval(0, PlantGenerator.CALENDAR_END)));
        int[] machinesPer = PlantGenerator.split(machines, plants, Rng.derive(seed, 1));
        int[] opsPer = PlantGenerator.split(operations, plants, Rng.derive(seed, 2));
        List<Assignment> assignments = new ArrayList<>();
        long makespan = 0;
        for (int p = 0; p < plants; p++) {
            Rng r = Rng.derive(seed, 20, p);
            List<Piece> pieces = packPlant(b, p, machinesPer[p], opsPer[p], r);
            makespan = Math.max(makespan, pieces.stream().mapToLong(Piece::end).max().orElse(0));
            chainIntoOrders(b, p, pieces, r, assignments);
        }
        return new Planted(b.build(), new Schedule(assignments), makespan);
    }

    private List<Piece> packPlant(PlantModel.Builder b, int plant, int machines, int ops, Rng r) {
        int nTypes = Math.max(1, Math.min(r.range(6, 14), machines / 2));
        int[] opsPerMachine = PlantGenerator.split(ops, machines, r);
        List<Piece> pieces = new ArrayList<>(ops);
        int[] typeIds = new int[nTypes];
        for (int t = 0; t < nTypes; t++) {
            int families = r.range(4, 12);
            typeIds[t] = b.typeCount();
            b.type(new MachineType(typeIds[t], plant, families, r.chance(0.15)), SetupMatrices.generate(families, r));
        }
        for (int k = 0; k < machines; k++) {
            int type = typeIds[k < nTypes ? k : r.nextInt(nTypes)];
            int families = b.typeOf(type).families();
            int id = b.machinesView().size();
            int family = r.nextInt(families);
            b.machine(new Machine(id, plant, type, 1000, 0, family));
            int count = opsPerMachine[k];
            int budget = Math.max(2, (int) (PlantGenerator.HORIZON * 0.85 / count) - 40);
            int t = 0;
            for (int j = 0; j < count; j++) {
                int f = r.chance(0.6) ? family : r.nextInt(families);
                int setup = setupOf(b, type, family, f);
                int proc = r.logRange(Math.max(1, budget / 3), Math.max(2, budget * 2));
                pieces.add(new Piece(id, type, f, proc, t, t + setup, t + setup + proc));
                t += setup + proc;
                family = f;
            }
        }
        return pieces;
    }

    private static int setupOf(PlantModel.Builder b, int type, int from, int to) {
        return b.setupView(type)[from * b.typeOf(type).families() + to];
    }

    private void chainIntoOrders(PlantModel.Builder b, int plant, List<Piece> pieces, Rng r, List<Assignment> out) {
        pieces.sort(Comparator.comparingInt(Piece::start).thenComparingInt(Piece::machine));
        PriorityQueue<Chain> busy = new PriorityQueue<>(Comparator.comparingInt(c -> c.end));
        List<Chain> ready = new ArrayList<>();
        List<Chain> chains = new ArrayList<>();
        for (Piece pc : pieces) {
            while (!busy.isEmpty() && busy.peek().end <= pc.start()) {
                ready.add(busy.poll());
            }
            Chain c;
            if (!ready.isEmpty() && r.chance(0.85)) {
                int idx = r.nextInt(ready.size());
                c = ready.get(idx);
                ready.set(idx, ready.get(ready.size() - 1));
                ready.remove(ready.size() - 1);
            } else {
                c = new Chain(r.range(3, 14));
                chains.add(c);
            }
            c.pieces.add(pc);
            c.end = pc.end();
            if (c.pieces.size() < c.maxLen) {
                busy.add(c);
            }
        }
        for (Chain c : chains) {
            emitOrder(b, plant, c, r, out);
        }
    }

    private void emitOrder(PlantModel.Builder b, int plant, Chain c, Rng r, List<Assignment> out) {
        int orderId = b.ordersView().size();
        int first = b.operationCount();
        int n = c.pieces.size();
        for (int k = 0; k < n; k++) {
            Piece pc = c.pieces.get(k);
            int lag = 0;
            if (k + 1 < n && r.chance(0.4)) {
                int gap = c.pieces.get(k + 1).start() - pc.end();
                lag = r.range(0, Math.min(gap, 240));
            }
            boolean ni = b.typeOf(pc.type()).nonInterruptible();
            int[] elig = r.chance(0.15) ? new int[] {pc.machine()} : new int[0];
            b.operation(new Operation(first + k, orderId, k, pc.type(), pc.family(), pc.proc() * 10, lag, ni, elig,
                    -1, 0));
            out.add(new Assignment(first + k, pc.machine(), pc.setupStart(), pc.start(), pc.end()));
        }
        Piece head = c.pieces.get(0);
        int release = Math.max(0, head.start() - r.range(0, 60));
        int due = c.pieces.get(n - 1).end();
        b.order(new Order(orderId, plant, 0, 1, release, due, r.range(1, 5), first, n));
    }
}
