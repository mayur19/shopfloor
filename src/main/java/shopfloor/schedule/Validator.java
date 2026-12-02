package shopfloor.schedule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import shopfloor.model.Arrival;
import shopfloor.model.Availability;
import shopfloor.model.Interval;
import shopfloor.model.Machine;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;

/**
 * Checks a schedule against every rule in docs/SPEC.md section 4 (and
 * section 5 when given a breakdown). This is the judge for the scheduler
 * and the rescheduler, so it is deliberately plain: no shortcuts that could
 * hide a violation. Machines, orders and materials are checked in parallel.
 */
public final class Validator {
    private final PlantModel model;

    public Validator(PlantModel model) {
        this.model = model;
    }

    public Report validate(Schedule s) {
        return validate(s, null);
    }

    public Report validate(Schedule s, Disruption d) {
        Sink sink = new Sink();
        int nOps = model.operations().size();
        Assignment[] byOp = index(s, sink, nOps);
        List<List<Assignment>> perMachine = groupByMachine(s, sink);
        long setup = IntStream.range(0, perMachine.size()).parallel()
                .mapToLong(m -> checkMachine(m, perMachine.get(m), d, sink)).sum();
        IntStream.range(0, model.orders().size()).parallel()
                .forEach(o -> checkOrder(model.orders().get(o), byOp, sink));
        checkMaterials(byOp, sink);
        long moved = 0;
        if (d != null) {
            moved = checkFrozen(d, byOp, sink);
        }
        return new Report(sink.counts(), sink.kept(), kpis(byOp, setup, moved));
    }

    // ---- indexing ----

    private Assignment[] index(Schedule s, Sink sink, int nOps) {
        Assignment[] byOp = new Assignment[nOps];
        for (Assignment a : s.assignments()) {
            if (a.op() < 0 || a.op() >= nOps) {
                sink.add(Violation.Code.UNKNOWN_OP, a.op(), a.machine(), "no such operation");
            } else if (byOp[a.op()] != null) {
                sink.add(Violation.Code.DUPLICATE, a.op(), a.machine(), "operation assigned more than once");
            } else {
                byOp[a.op()] = a;
            }
        }
        for (int op = 0; op < nOps; op++) {
            if (byOp[op] == null) {
                sink.add(Violation.Code.MISSING, op, -1, "operation has no assignment");
            }
        }
        return byOp;
    }

    private List<List<Assignment>> groupByMachine(Schedule s, Sink sink) {
        int nm = model.machines().size();
        int nOps = model.operations().size();
        List<List<Assignment>> per = new ArrayList<>(nm);
        for (int k = 0; k < nm; k++) {
            per.add(new ArrayList<>());
        }
        boolean[] seen = new boolean[nOps];
        for (Assignment a : s.assignments()) {
            if (a.op() < 0 || a.op() >= nOps || seen[a.op()]) {
                continue; // already reported as UNKNOWN_OP or DUPLICATE
            }
            seen[a.op()] = true;
            if (a.machine() < 0 || a.machine() >= nm) {
                sink.add(Violation.Code.UNKNOWN_MACHINE, a.op(), a.machine(), "no such machine");
                continue;
            }
            per.get(a.machine()).add(a);
        }
        return per;
    }

    // ---- per machine: eligibility, times, setups, double booking ----

    private long checkMachine(int mId, List<Assignment> list, Disruption d, Sink sink) {
        if (list.isEmpty()) {
            return 0;
        }
        Machine m = model.machines().get(mId);
        Availability av = availabilityFor(m, d);
        list.sort(Comparator.comparingInt(Assignment::setupStart).thenComparingInt(Assignment::start));
        int family = m.initialFamily();
        int prevEnd = Integer.MIN_VALUE;
        int prevOp = -1;
        long setupTotal = 0;
        for (Assignment a : list) {
            Operation op = model.operations().get(a.op());
            if (!timesOrdered(a, sink)) {
                continue;
            }
            if (op.type() != m.type() || !op.allows(mId)) {
                sink.add(Violation.Code.INELIGIBLE, a.op(), mId,
                        "operation needs type " + op.type() + (op.allowsAll() ? "" : " and an eligible machine"));
            }
            if (a.setupStart() < prevEnd) {
                sink.add(Violation.Code.DOUBLE_BOOKED, a.op(), mId,
                        "starts at " + a.setupStart() + " while operation " + prevOp + " runs until " + prevEnd);
            }
            int needSetup = model.setupMinutes(m.type(), family, op.family());
            long gotSetup = av.working(a.setupStart(), a.start());
            if (gotSetup != needSetup) {
                sink.add(Violation.Code.SETUP_TIME, a.op(), mId,
                        "setup from family " + family + " needs " + needSetup + " working minutes, got " + gotSetup);
            }
            int needProc = model.procMinutes(op, m);
            long gotProc = av.working(a.start(), a.end());
            if (gotProc != needProc) {
                sink.add(Violation.Code.PROC_TIME, a.op(), mId,
                        "processing needs " + needProc + " working minutes, got " + gotProc);
            }
            if (op.nonInterruptible() && !av.contiguous(a.start(), a.end())) {
                sink.add(Violation.Code.NOT_CONTIGUOUS, a.op(), mId, "non-interruptible step spans a break");
            }
            if (a.end() > model.calendarEnd()) {
                sink.add(Violation.Code.HORIZON, a.op(), mId, "ends at " + a.end() + ", calendars stop at "
                        + model.calendarEnd());
            }
            setupTotal += needSetup;
            family = op.family();
            if (a.end() > prevEnd) {
                prevEnd = a.end();
                prevOp = a.op();
            }
        }
        return setupTotal;
    }

    private static boolean timesOrdered(Assignment a, Sink sink) {
        if (a.setupStart() < 0 || a.setupStart() > a.start() || a.start() >= a.end()) {
            sink.add(Violation.Code.BAD_TIMES, a.op(), a.machine(),
                    "need 0 <= setupStart <= start < end, got " + a.setupStart() + ", " + a.start() + ", " + a.end());
            return false;
        }
        return true;
    }

    private Availability availabilityFor(Machine m, Disruption d) {
        if (d == null || d.breakdown().machine() != m.id()) {
            return model.availability(m.id());
        }
        List<Interval> closed = new ArrayList<>(model.downtimeOf(m.id()));
        closed.add(new Interval(d.breakdown().start(), d.breakdown().end()));
        return Availability.of(model.calendars().get(m.calendar()), closed);
    }

    // ---- per order: release and precedence ----

    private void checkOrder(Order o, Assignment[] byOp, Sink sink) {
        Assignment first = byOp[o.firstOp()];
        if (first != null && first.start() < o.release()) {
            sink.add(Violation.Code.RELEASE, first.op(), first.machine(),
                    "starts at " + first.start() + ", order released at " + o.release());
        }
        for (int k = 1; k < o.opCount(); k++) {
            Assignment prev = byOp[o.firstOp() + k - 1];
            Assignment cur = byOp[o.firstOp() + k];
            if (prev == null || cur == null) {
                continue;
            }
            int lag = model.operations().get(prev.op()).lagAfter();
            if (cur.start() < prev.end() + lag) {
                sink.add(Violation.Code.PRECEDENCE, cur.op(), cur.machine(), "starts at " + cur.start()
                        + ", predecessor " + prev.op() + " ends at " + prev.end() + " plus lag " + lag);
            }
        }
    }

    // ---- materials: cumulative consumption never ahead of cumulative arrivals ----

    private void checkMaterials(Assignment[] byOp, Sink sink) {
        int nMat = model.materials();
        List<List<long[]>> arrivals = new ArrayList<>(nMat);
        List<List<int[]>> uses = new ArrayList<>(nMat);
        for (int k = 0; k < nMat; k++) {
            arrivals.add(new ArrayList<>());
            uses.add(new ArrayList<>());
        }
        for (Arrival a : model.arrivals()) {
            arrivals.get(a.material()).add(new long[] {a.time(), a.qty()});
        }
        for (Operation op : model.operations()) {
            Assignment a = byOp[op.id()];
            if (op.material() >= 0 && a != null) {
                uses.get(op.material()).add(new int[] {a.start(), op.id()});
            }
        }
        IntStream.range(0, nMat).parallel().forEach(k -> sweepMaterial(k, arrivals.get(k), uses.get(k), sink));
    }

    private void sweepMaterial(int material, List<long[]> arr, List<int[]> use, Sink sink) {
        arr.sort(Comparator.comparingLong(x -> x[0]));
        use.sort(Comparator.<int[]>comparingInt(x -> x[0]).thenComparingInt(x -> x[1]));
        long have = 0;
        long used = 0;
        int ai = 0;
        int k = 0;
        while (k < use.size()) {
            int t = use.get(k)[0];
            while (ai < arr.size() && arr.get(ai)[0] <= t) {
                have += arr.get(ai++)[1];
            }
            int groupStart = k;
            while (k < use.size() && use.get(k)[0] == t) {
                used += need(use.get(k)[1]);
                k++;
            }
            if (used > have) {
                for (int g = groupStart; g < k; g++) {
                    int opId = use.get(g)[1];
                    sink.add(Violation.Code.MATERIAL, opId, -1, "material " + material + ": " + used
                            + " consumed by minute " + t + ", only " + have + " arrived");
                }
            }
        }
    }

    private long need(int opId) {
        Operation op = model.operations().get(opId);
        return (long) model.orders().get(op.order()).qty() * op.materialPerUnit();
    }

    // ---- repairs: frozen work and work before the breakdown ----

    private long checkFrozen(Disruption d, Assignment[] byOp, Sink sink) {
        Assignment[] base = d.baseline().byOperation(byOp.length);
        long moved = 0;
        for (int op = 0; op < byOp.length; op++) {
            Assignment was = base[op];
            Assignment now = byOp[op];
            if (now == null) {
                continue;
            }
            if (was != null && d.frozen(was)) {
                if (!was.equals(now)) {
                    sink.add(Violation.Code.FROZEN_CHANGED, op, now.machine(), "started before the breakdown at "
                            + d.breakdown().start() + " and must not move");
                }
                continue;
            }
            if (now.setupStart() < d.breakdown().start()) {
                sink.add(Violation.Code.BEFORE_BREAKDOWN, op, now.machine(), "unfrozen work set up at "
                        + now.setupStart() + ", before the breakdown at " + d.breakdown().start());
            }
            if (was == null || was.machine() != now.machine() || was.start() != now.start()) {
                moved++;
            }
        }
        return moved;
    }

    // ---- figures ----

    private Kpis kpis(Assignment[] byOp, long setup, long moved) {
        long makespan = Arrays.stream(byOp).filter(a -> a != null).mapToLong(Assignment::end).max().orElse(0);
        long tardy = 0;
        long late = 0;
        for (Order o : model.orders()) {
            Assignment last = byOp[o.firstOp() + o.opCount() - 1];
            if (last != null && last.end() > o.due()) {
                tardy += (long) o.priority() * (last.end() - o.due());
                late++;
            }
        }
        return new Kpis(makespan, tardy, late, setup, moved);
    }

    /** Thread-safe collector of violations. */
    private static final class Sink {
        private final long[] counts = new long[Violation.Code.values().length];
        private final List<Violation> kept = new ArrayList<>();

        synchronized void add(Violation.Code c, int op, int machine, String detail) {
            counts[c.ordinal()]++;
            if (kept.size() < Report.KEPT) {
                kept.add(new Violation(c, op, machine, detail));
            }
        }

        synchronized Map<Violation.Code, Long> counts() {
            Map<Violation.Code, Long> m = new EnumMap<>(Violation.Code.class);
            for (Violation.Code c : Violation.Code.values()) {
                m.put(c, counts[c.ordinal()]);
            }
            return m;
        }

        synchronized List<Violation> kept() {
            List<Violation> out = new ArrayList<>(kept);
            out.sort(Comparator.comparing(Violation::code).thenComparingInt(Violation::op));
            return out;
        }
    }
}
