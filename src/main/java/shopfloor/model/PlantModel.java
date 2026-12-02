package shopfloor.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the scheduler is given: plants, machines, calendars, setups,
 * orders, operations, materials and breakdown scenarios. Ids are dense and
 * equal to list positions, which the loader and the generator both enforce.
 */
public final class PlantModel {
    public static final int MINUTES_PER_DAY = 1440;

    private final int plants;
    private final int horizon;
    private final int calendarEnd;
    private final List<MachineType> types;
    private final Map<Integer, int[]> setups;
    private final List<List<Interval>> calendars;
    private final List<Machine> machines;
    private final Map<Integer, List<Interval>> downtime;
    private final int materials;
    private final List<Arrival> arrivals;
    private final List<Order> orders;
    private final List<Operation> operations;
    private final List<Breakdown> breakdowns;
    private final Availability[] availability;

    private PlantModel(Builder b) {
        this.plants = b.plants;
        this.horizon = b.horizon;
        this.calendarEnd = b.calendarEnd;
        this.types = List.copyOf(b.types);
        this.setups = Map.copyOf(b.setups);
        this.calendars = b.calendars.stream().map(List::copyOf).toList();
        this.machines = List.copyOf(b.machines);
        Map<Integer, List<Interval>> dt = new HashMap<>();
        b.downtime.forEach((k, v) -> dt.put(k, List.copyOf(v)));
        this.downtime = Collections.unmodifiableMap(dt);
        this.materials = b.materials;
        this.arrivals = List.copyOf(b.arrivals);
        this.orders = List.copyOf(b.orders);
        this.operations = List.copyOf(b.operations);
        this.breakdowns = List.copyOf(b.breakdowns);
        checkDense();
        this.availability = new Availability[machines.size()];
        for (Machine m : machines) {
            availability[m.id()] = Availability.of(calendars.get(m.calendar()), downtimeOf(m.id()));
        }
    }

    private void checkDense() {
        for (int k = 0; k < types.size(); k++) {
            require(types.get(k).id() == k, "machine type ids must be dense");
            require(setups.containsKey(k), "missing setup matrix for type " + k);
            int f = types.get(k).families();
            require(setups.get(k).length == f * f, "setup matrix size for type " + k);
        }
        for (int k = 0; k < machines.size(); k++) {
            Machine m = machines.get(k);
            require(m.id() == k, "machine ids must be dense");
            require(m.type() >= 0 && m.type() < types.size(), "machine " + k + " has unknown type");
            require(m.calendar() >= 0 && m.calendar() < calendars.size(), "machine " + k + " has unknown calendar");
            require(m.speedPermille() > 0, "machine " + k + " speed must be positive");
        }
        for (int k = 0; k < orders.size(); k++) {
            Order o = orders.get(k);
            require(o.id() == k, "order ids must be dense");
            for (int j = 0; j < o.opCount(); j++) {
                Operation op = operations.get(o.firstOp() + j);
                require(op.order() == k && op.seq() == j, "order " + k + " operations must be contiguous");
            }
        }
        for (int k = 0; k < operations.size(); k++) {
            require(operations.get(k).id() == k, "operation ids must be dense");
        }
    }

    private static void require(boolean ok, String msg) {
        if (!ok) {
            throw new IllegalArgumentException("plant model: " + msg);
        }
    }

    public int plants() {
        return plants;
    }

    /** End of the planning horizon in minutes. */
    public int horizon() {
        return horizon;
    }

    /** Calendars are defined up to this minute; work must finish before it. */
    public int calendarEnd() {
        return calendarEnd;
    }

    public List<MachineType> types() {
        return types;
    }

    public List<List<Interval>> calendars() {
        return calendars;
    }

    public List<Machine> machines() {
        return machines;
    }

    public int materials() {
        return materials;
    }

    public List<Arrival> arrivals() {
        return arrivals;
    }

    public List<Order> orders() {
        return orders;
    }

    public List<Operation> operations() {
        return operations;
    }

    public List<Breakdown> breakdowns() {
        return breakdowns;
    }

    public List<Interval> downtimeOf(int machine) {
        return downtime.getOrDefault(machine, List.of());
    }

    public Map<Integer, List<Interval>> downtime() {
        return downtime;
    }

    public int[] setupMatrix(int type) {
        return setups.get(type).clone();
    }

    public Availability availability(int machine) {
        return availability[machine];
    }

    /** Setup minutes on a machine of {@code type} when going from family {@code from} to {@code to}. */
    public int setupMinutes(int type, int from, int to) {
        int f = types.get(type).families();
        return setups.get(type)[from * f + to];
    }

    /** Processing minutes of {@code op} on machine {@code m}, rounded up. */
    public int procMinutes(Operation op, Machine m) {
        long qty = orders.get(op.order()).qty();
        long num = qty * op.unitDeci() * 100L;
        return (int) ((num + m.speedPermille() - 1) / m.speedPermille());
    }

    /** Processing minutes at nominal speed, used for due dates and loads. */
    public int nominalMinutes(Operation op) {
        long qty = orders.get(op.order()).qty();
        return (int) ((qty * op.unitDeci() + 9) / 10);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable assembly area used by the generator, the loader and fixtures. */
    public static final class Builder {
        private int plants;
        private int horizon;
        private int calendarEnd;
        private final List<MachineType> types = new ArrayList<>();
        private final Map<Integer, int[]> setups = new HashMap<>();
        private final List<List<Interval>> calendars = new ArrayList<>();
        private final List<Machine> machines = new ArrayList<>();
        private final Map<Integer, List<Interval>> downtime = new HashMap<>();
        private int materials;
        private final List<Arrival> arrivals = new ArrayList<>();
        private final List<Order> orders = new ArrayList<>();
        private final List<Operation> operations = new ArrayList<>();
        private final List<Breakdown> breakdowns = new ArrayList<>();

        public Builder plants(int n) {
            this.plants = n;
            return this;
        }

        public Builder horizon(int h, int calEnd) {
            this.horizon = h;
            this.calendarEnd = calEnd;
            return this;
        }

        public Builder type(MachineType t, int[] setupMatrix) {
            types.add(t);
            setups.put(t.id(), setupMatrix.clone());
            return this;
        }

        public Builder calendar(List<Interval> iv) {
            calendars.add(new ArrayList<>(iv));
            return this;
        }

        public Builder machine(Machine m) {
            machines.add(m);
            return this;
        }

        public Builder downtime(int machine, Interval iv) {
            downtime.computeIfAbsent(machine, k -> new ArrayList<>()).add(iv);
            return this;
        }

        public Builder materials(int n) {
            this.materials = n;
            return this;
        }

        public Builder arrival(Arrival a) {
            arrivals.add(a);
            return this;
        }

        public Builder order(Order o) {
            orders.add(o);
            return this;
        }

        public Builder operation(Operation op) {
            operations.add(op);
            return this;
        }

        public Builder breakdown(Breakdown b) {
            breakdowns.add(b);
            return this;
        }

        public int operationCount() {
            return operations.size();
        }

        public Operation operation(int id) {
            return operations.get(id);
        }

        public void replaceOperation(Operation op) {
            operations.set(op.id(), op);
        }

        public void replaceOrder(Order o) {
            orders.set(o.id(), o);
        }

        public List<Order> ordersView() {
            return Collections.unmodifiableList(orders);
        }

        public List<Machine> machinesView() {
            return Collections.unmodifiableList(machines);
        }

        public List<List<Interval>> calendarsView() {
            return Collections.unmodifiableList(calendars);
        }

        public List<Interval> downtimeView(int machine) {
            return downtime.getOrDefault(machine, List.of());
        }

        /** The setup matrix as stored; callers must not modify it. */
        public int[] setupView(int type) {
            return setups.get(type);
        }

        public int typeCount() {
            return types.size();
        }

        public MachineType typeOf(int id) {
            return types.get(id);
        }

        public PlantModel build() {
            return new PlantModel(this);
        }
    }
}
