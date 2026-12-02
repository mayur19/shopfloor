package shopfloor.schedule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import shopfloor.model.Arrival;
import shopfloor.model.Breakdown;
import shopfloor.model.Interval;
import shopfloor.model.Machine;
import shopfloor.model.MachineType;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;
import shopfloor.util.Json;

/**
 * Hand-worked validator cases in tests/fixtures/validator. Each file holds a
 * tiny plant, a schedule (and optionally a breakdown with the baseline it
 * hit) and the exact violation counts and figures expected. The arithmetic
 * behind each one is in the file's "note" and in docs/SPEC.md section 4.3.
 */
public final class Fixtures {
    private Fixtures() {
    }

    /** One fixture and what the validator must say about it. */
    public record Fixture(String name, String note, PlantModel model, Schedule schedule, Disruption disruption,
                          boolean expectValid, Map<Violation.Code, Long> expectCounts, Map<String, Long> expectKpis) {
    }

    /** Outcome of running one fixture. */
    public record Outcome(String name, boolean passed, String why) {
    }

    public static List<Fixture> loadAll(Path dir) throws IOException {
        List<Fixture> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                out.add(load(p));
            }
        }
        return out;
    }

    public static List<Outcome> runAll(Path dir) throws IOException {
        List<Outcome> out = new ArrayList<>();
        for (Fixture f : loadAll(dir)) {
            out.add(run(f));
        }
        return out;
    }

    public static Outcome run(Fixture f) {
        Report r = new Validator(f.model()).validate(f.schedule(), f.disruption());
        List<String> why = new ArrayList<>();
        if (r.valid() != f.expectValid()) {
            why.add("valid=" + r.valid() + ", expected " + f.expectValid() + " " + r.violations());
        }
        for (Violation.Code c : Violation.Code.values()) {
            long want = f.expectCounts().getOrDefault(c, 0L);
            if (r.count(c) != want) {
                why.add(c + "=" + r.count(c) + ", expected " + want);
            }
        }
        Kpis k = r.kpis();
        Map<String, Long> got = Map.of("makespan", k.makespan(), "weightedTardiness", k.weightedTardiness(),
                "lateOrders", k.lateOrders(), "setupMinutes", k.setupMinutes(), "moved", k.moved());
        f.expectKpis().forEach((name, want) -> {
            if (!want.equals(got.get(name))) {
                why.add(name + "=" + got.get(name) + ", expected " + want);
            }
        });
        return new Outcome(f.name(), why.isEmpty(), String.join("; ", why));
    }

    public static Fixture load(Path p) throws IOException {
        Map<String, Object> j = Json.obj(Json.parse(Files.readString(p)));
        PlantModel.Builder b = PlantModel.builder().plants(1)
                .horizon((int) Json.num(j.get("horizon")), (int) Json.num(j.get("calendarEnd")))
                .materials((int) Json.num(j.get("materials")));
        for (Object c : Json.arr(j.get("calendars"))) {
            b.calendar(intervals(c));
        }
        List<Object> types = Json.arr(j.get("types"));
        for (int t = 0; t < types.size(); t++) {
            Map<String, Object> o = Json.obj(types.get(t));
            int f = (int) Json.num(o.get("families"));
            int[] m = new int[f * f];
            List<Object> rows = Json.arr(o.get("setup"));
            for (int i = 0; i < f; i++) {
                List<Object> row = Json.arr(rows.get(i));
                for (int k = 0; k < f; k++) {
                    m[i * f + k] = (int) Json.num(row.get(k));
                }
            }
            b.type(new MachineType(t, 0, f, Boolean.TRUE.equals(o.get("nonInterruptible"))), m);
        }
        List<Object> machines = Json.arr(j.get("machines"));
        for (int k = 0; k < machines.size(); k++) {
            Map<String, Object> o = Json.obj(machines.get(k));
            b.machine(new Machine(k, 0, (int) Json.num(o.get("type")), (int) Json.num(o.get("speed")),
                    (int) Json.num(o.get("calendar")), (int) Json.num(o.get("initialFamily"))));
            for (Interval iv : intervals(o.get("downtime"))) {
                b.downtime(k, iv);
            }
        }
        for (Object a : Json.arr(j.get("arrivals"))) {
            List<Object> t = Json.arr(a);
            b.arrival(new Arrival((int) Json.num(t.get(0)), (int) Json.num(t.get(1)), Json.num(t.get(2))));
        }
        loadOrders(b, Json.arr(j.get("orders")));
        Schedule schedule = schedule(j.get("schedule"));
        Disruption d = null;
        if (j.containsKey("breakdown")) {
            Map<String, Object> o = Json.obj(j.get("breakdown"));
            d = new Disruption(schedule(j.get("baseline")), new Breakdown(0, (int) Json.num(o.get("machine")),
                    (int) Json.num(o.get("start")), (int) Json.num(o.get("duration"))));
        }
        Map<String, Object> e = Json.obj(j.get("expect"));
        Map<Violation.Code, Long> counts = new EnumMap<>(Violation.Code.class);
        if (e.containsKey("counts")) {
            Json.obj(e.get("counts")).forEach((k, v) -> counts.put(Violation.Code.valueOf(k), Json.num(v)));
        }
        Map<String, Long> kpis = new java.util.LinkedHashMap<>();
        if (e.containsKey("kpis")) {
            Json.obj(e.get("kpis")).forEach((k, v) -> kpis.put(k, Json.num(v)));
        }
        return new Fixture(Json.str(j.get("name")), Json.str(j.get("note")), b.build(), schedule, d,
                Boolean.TRUE.equals(e.get("valid")), counts, kpis);
    }

    private static void loadOrders(PlantModel.Builder b, List<Object> orders) {
        for (int o = 0; o < orders.size(); o++) {
            Map<String, Object> m = Json.obj(orders.get(o));
            List<Object> ops = Json.arr(m.get("ops"));
            int first = b.operationCount();
            for (int s = 0; s < ops.size(); s++) {
                Map<String, Object> op = Json.obj(ops.get(s));
                List<Object> el = Json.arr(op.get("eligible"));
                int[] elig = new int[el.size()];
                for (int k = 0; k < elig.length; k++) {
                    elig[k] = (int) Json.num(el.get(k));
                }
                b.operation(new Operation(first + s, o, s, (int) Json.num(op.get("type")),
                        (int) Json.num(op.get("family")), (int) Json.num(op.get("unitDeci")),
                        (int) Json.num(op.get("lag")), Boolean.TRUE.equals(op.get("ni")), elig,
                        (int) Json.num(op.get("material")), (int) Json.num(op.get("perUnit"))));
            }
            b.order(new Order(o, 0, o, (int) Json.num(m.get("qty")), (int) Json.num(m.get("release")),
                    (int) Json.num(m.get("due")), (int) Json.num(m.get("priority")), first, ops.size()));
        }
    }

    private static List<Interval> intervals(Object o) {
        List<Interval> out = new ArrayList<>();
        for (Object iv : Json.arr(o)) {
            List<Object> p = Json.arr(iv);
            out.add(new Interval((int) Json.num(p.get(0)), (int) Json.num(p.get(1))));
        }
        return out;
    }

    private static Schedule schedule(Object o) {
        List<Assignment> out = new ArrayList<>();
        for (Object r : Json.arr(o)) {
            List<Object> t = Json.arr(r);
            out.add(new Assignment((int) Json.num(t.get(0)), (int) Json.num(t.get(1)), (int) Json.num(t.get(2)),
                    (int) Json.num(t.get(3)), (int) Json.num(t.get(4))));
        }
        return new Schedule(out);
    }
}
