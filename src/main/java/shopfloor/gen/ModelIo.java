package shopfloor.gen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import shopfloor.model.Arrival;
import shopfloor.model.Breakdown;
import shopfloor.model.Interval;
import shopfloor.model.Machine;
import shopfloor.model.MachineType;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;
import shopfloor.util.Json;
import shopfloor.util.Tsv;

/**
 * Reads and writes a plant model as a directory of TSV files plus a
 * manifest.json holding row counts and digests. The layout is described in
 * docs/DATA.md.
 */
public final class ModelIo {
    private ModelIo() {
    }

    /** Writes the model and returns the manifest that was written. */
    public static Map<String, Object> write(PlantModel m, Path dir, String profile, long seed) throws IOException {
        Files.createDirectories(dir);
        Map<String, Object> files = new LinkedHashMap<>();
        writeTypes(m, dir, files);
        writeCalendars(m, dir, files);
        writeMachines(m, dir, files);
        writeOrders(m, dir, files);
        writeOperations(m, dir, files);
        writeArrivals(m, dir, files);
        writeBreakdowns(m, dir, files);
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("format", "shopfloor-model/1");
        manifest.put("profile", profile);
        manifest.put("seed", seed);
        manifest.put("plants", (long) m.plants());
        manifest.put("horizon", (long) m.horizon());
        manifest.put("calendarEnd", (long) m.calendarEnd());
        manifest.put("materials", (long) m.materials());
        manifest.put("files", files);
        Files.writeString(dir.resolve("manifest.json"), Json.write(manifest));
        return manifest;
    }

    private static void record(Map<String, Object> files, String name, Tsv.Writer w) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("rows", w.rows());
        f.put("fnv64", w.digest());
        files.put(name, f);
    }

    private static void writeTypes(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer t = Tsv.writer(dir.resolve("machine_types.tsv"), "type", "plant", "families", "non_interruptible");
             Tsv.Writer s = Tsv.writer(dir.resolve("setups.tsv"), "type", "from_family", "to_family", "minutes")) {
            for (MachineType mt : m.types()) {
                t.row(mt.id(), mt.plant(), mt.families(), mt.nonInterruptible() ? 1 : 0);
                int[] sm = m.setupMatrix(mt.id());
                int f = mt.families();
                for (int i = 0; i < f; i++) {
                    for (int j = 0; j < f; j++) {
                        s.row(mt.id(), i, j, sm[i * f + j]);
                    }
                }
            }
            record(files, "machine_types.tsv", t);
            record(files, "setups.tsv", s);
        }
    }

    private static void writeCalendars(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("calendars.tsv"), "calendar", "start", "end")) {
            for (int c = 0; c < m.calendars().size(); c++) {
                for (Interval iv : m.calendars().get(c)) {
                    w.row(c, iv.start(), iv.end());
                }
            }
            record(files, "calendars.tsv", w);
        }
    }

    private static void writeMachines(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("machines.tsv"), "machine", "plant", "type", "speed_permille",
                "calendar", "initial_family");
             Tsv.Writer d = Tsv.writer(dir.resolve("downtime.tsv"), "machine", "start", "end")) {
            for (Machine mm : m.machines()) {
                w.row(mm.id(), mm.plant(), mm.type(), mm.speedPermille(), mm.calendar(), mm.initialFamily());
                for (Interval iv : m.downtimeOf(mm.id())) {
                    d.row(mm.id(), iv.start(), iv.end());
                }
            }
            record(files, "machines.tsv", w);
            record(files, "downtime.tsv", d);
        }
    }

    private static void writeOrders(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("orders.tsv"), "order", "plant", "product", "qty", "release",
                "due", "priority", "first_op", "op_count")) {
            for (Order o : m.orders()) {
                w.row(o.id(), o.plant(), o.product(), o.qty(), o.release(), o.due(), o.priority(), o.firstOp(),
                        o.opCount());
            }
            record(files, "orders.tsv", w);
        }
    }

    private static void writeOperations(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("operations.tsv"), "op", "order", "seq", "type", "family",
                "unit_deci", "lag_after", "non_interruptible", "eligible", "material", "material_per_unit")) {
            StringBuilder sb = new StringBuilder();
            for (Operation op : m.operations()) {
                sb.setLength(0);
                for (int k = 0; k < op.eligible().length; k++) {
                    sb.append(k == 0 ? "" : ",").append(op.eligible()[k]);
                }
                w.row(op.id(), op.order(), op.seq(), op.type(), op.family(), op.unitDeci(), op.lagAfter(),
                        op.nonInterruptible() ? 1 : 0, sb.length() == 0 ? "*" : sb, op.material(),
                        op.materialPerUnit());
            }
            record(files, "operations.tsv", w);
        }
    }

    private static void writeArrivals(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("arrivals.tsv"), "material", "time", "qty")) {
            for (Arrival a : m.arrivals()) {
                w.row(a.material(), a.time(), a.qty());
            }
            record(files, "arrivals.tsv", w);
        }
    }

    private static void writeBreakdowns(PlantModel m, Path dir, Map<String, Object> files) throws IOException {
        try (Tsv.Writer w = Tsv.writer(dir.resolve("breakdowns.tsv"), "scenario", "machine", "start", "duration")) {
            for (Breakdown bd : m.breakdowns()) {
                w.row(bd.scenario(), bd.machine(), bd.start(), bd.duration());
            }
            record(files, "breakdowns.tsv", w);
        }
    }

    // ---- reading ----

    public static PlantModel read(Path dir) throws IOException {
        Map<String, Object> manifest = Json.obj(Json.parse(Files.readString(dir.resolve("manifest.json"))));
        PlantModel.Builder b = PlantModel.builder()
                .plants((int) Json.num(manifest.get("plants")))
                .horizon((int) Json.num(manifest.get("horizon")), (int) Json.num(manifest.get("calendarEnd")))
                .materials((int) Json.num(manifest.get("materials")));
        readTypes(dir, b);
        readCalendars(dir, b);
        forEach(dir.resolve("machines.tsv"), c -> b.machine(new Machine(i(c[0]), i(c[1]), i(c[2]), i(c[3]), i(c[4]), i(c[5]))));
        forEach(dir.resolve("downtime.tsv"), c -> b.downtime(i(c[0]), new Interval(i(c[1]), i(c[2]))));
        forEach(dir.resolve("orders.tsv"), c -> b.order(new Order(i(c[0]), i(c[1]), i(c[2]), i(c[3]), i(c[4]),
                i(c[5]), i(c[6]), i(c[7]), i(c[8]))));
        forEach(dir.resolve("operations.tsv"), c -> b.operation(new Operation(i(c[0]), i(c[1]), i(c[2]), i(c[3]),
                i(c[4]), i(c[5]), i(c[6]), "1".equals(c[7]), ints(c[8]), i(c[9]), i(c[10]))));
        forEach(dir.resolve("arrivals.tsv"), c -> b.arrival(new Arrival(i(c[0]), i(c[1]), Long.parseLong(c[2]))));
        forEach(dir.resolve("breakdowns.tsv"), c -> b.breakdown(new Breakdown(i(c[0]), i(c[1]), i(c[2]), i(c[3]))));
        return b.build();
    }

    private static void readTypes(Path dir, PlantModel.Builder b) throws IOException {
        List<String[]> types = new ArrayList<>();
        forEach(dir.resolve("machine_types.tsv"), types::add);
        List<int[]> matrices = new ArrayList<>();
        for (String[] t : types) {
            int f = i(t[2]);
            matrices.add(new int[f * f]);
        }
        forEach(dir.resolve("setups.tsv"), c -> {
            int t = i(c[0]);
            int f = i(types.get(t)[2]);
            matrices.get(t)[i(c[1]) * f + i(c[2])] = i(c[3]);
        });
        for (int k = 0; k < types.size(); k++) {
            String[] t = types.get(k);
            b.type(new MachineType(i(t[0]), i(t[1]), i(t[2]), "1".equals(t[3])), matrices.get(k));
        }
    }

    private static void readCalendars(Path dir, PlantModel.Builder b) throws IOException {
        List<List<Interval>> cals = new ArrayList<>();
        forEach(dir.resolve("calendars.tsv"), c -> {
            int id = i(c[0]);
            while (cals.size() <= id) {
                cals.add(new ArrayList<>());
            }
            cals.get(id).add(new Interval(i(c[1]), i(c[2])));
        });
        cals.forEach(b::calendar);
    }

    private interface RowFn {
        void accept(String[] cells) throws IOException;
    }

    private static void forEach(Path p, RowFn fn) throws IOException {
        try (Tsv.Reader r = Tsv.reader(p)) {
            for (String[] c = r.next(); c != null; c = r.next()) {
                try {
                    fn.accept(c);
                } catch (RuntimeException e) {
                    throw new IOException(p + ":" + r.line() + ": " + e.getMessage(), e);
                }
            }
        }
    }

    private static int i(String s) {
        return Integer.parseInt(s);
    }

    private static int[] ints(String s) {
        if (s.equals("*")) {
            return new int[0];
        }
        String[] parts = s.split(",");
        int[] out = new int[parts.length];
        for (int k = 0; k < parts.length; k++) {
            out[k] = Integer.parseInt(parts[k]);
        }
        return out;
    }
}
