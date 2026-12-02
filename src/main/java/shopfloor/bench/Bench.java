package shopfloor.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import shopfloor.gen.DataSet;
import shopfloor.model.PlantModel;
import shopfloor.util.Json;

/**
 * Measures what can be measured today against bench/budgets.json. Anything
 * not yet built is reported as BLOCKED with its task. A number measured on a
 * profile other than "full" is printed but marked NOT ELIGIBLE: budgets are
 * only met at full scale on the 4-core target.
 */
public final class Bench {
    private final DataSet data;
    private final Path budgetsFile;

    public Bench(DataSet data, Path budgetsFile) {
        this.data = data;
        this.budgetsFile = budgetsFile;
    }

    public int run() throws IOException {
        String profile = data.profile();
        boolean eligible = profile.equals("full");
        List<Map<String, Object>> results = new ArrayList<>();
        int met = 0;
        List<Budgets.Budget> budgets = Budgets.load(budgetsFile);
        System.out.printf("profile %s, %d cores available%s%n", profile, Runtime.getRuntime().availableProcessors(),
                eligible ? "" : " (NOT ELIGIBLE: budgets apply to the full profile only)");
        System.out.printf("%-4s %-58s %12s %12s  %s%n", "id", "budget", "limit", "measured", "status");
        for (Budgets.Budget b : budgets) {
            Double v = measure(b);
            String status;
            if (v == null) {
                status = "BLOCKED by " + b.task();
            } else if (v > b.limit()) {
                status = "MISSED";
            } else if (!eligible) {
                status = "NOT ELIGIBLE";
            } else {
                status = "MET";
                met++;
            }
            System.out.printf("%-4s %-58s %12s %12s  %s%n", b.id(), b.title(), fmt(b.limit(), b.unit()),
                    v == null ? "-" : fmt(v, b.unit()), status);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", b.id());
            r.put("limit", b.limit());
            r.put("measured", v);
            r.put("status", status);
            results.add(r);
        }
        System.out.printf("%d/%d budgets met%n", met, budgets.size());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", profile);
        out.put("cores", (long) Runtime.getRuntime().availableProcessors());
        out.put("met", (long) met);
        out.put("results", new ArrayList<Object>(results));
        Files.writeString(data.root().resolve("bench.json"), Json.write(out));
        return 0;
    }

    private static String fmt(double v, String unit) {
        return (v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v)) + " " + unit;
    }

    /** Returns the measurement in the budget's unit, or null when the measured part is not built yet. */
    private Double measure(Budgets.Budget b) throws IOException {
        if (b.id().equals("B04")) {
            return modelLoadMillis();
        }
        return null;
    }

    /** Median of three cold loads of the plant model (2M operations at full scale). */
    private Double modelLoadMillis() throws IOException {
        long[] ms = new long[3];
        for (int k = 0; k < ms.length; k++) {
            long t0 = System.nanoTime();
            PlantModel m = DataSet.readModel(data.model());
            ms[k] = (System.nanoTime() - t0) / 1_000_000;
            if (m.operations().isEmpty()) {
                throw new IllegalStateException("empty plant model in " + data.model());
            }
        }
        Arrays.sort(ms);
        return (double) ms[1];
    }
}
