package shopfloor.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import shopfloor.gen.DataSet;
import shopfloor.history.Answers;
import shopfloor.history.HistoryStore;
import shopfloor.history.TraceChecker;
import shopfloor.model.Breakdown;
import shopfloor.model.PlantModel;
import shopfloor.schedule.Disruption;
import shopfloor.schedule.FiniteCapacityScheduler;
import shopfloor.schedule.Fixtures;
import shopfloor.schedule.Report;
import shopfloor.schedule.Rescheduler;
import shopfloor.schedule.Schedule;
import shopfloor.schedule.Validator;
import shopfloor.util.Json;
import shopfloor.util.NotImplemented;

/**
 * Runs every correctness bar from docs/SPEC.md section 8 against one data set
 * and prints pass/total for each. Bars never throw: a stub shows up as
 * "blocked by SF-xxx" and counts as failing.
 */
public final class Bars {

    /** One line of the bars table. */
    public record Line(String id, String name, long passed, long total, String blockedBy, String note) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("name", name);
            m.put("passed", passed);
            m.put("total", total);
            m.put("blockedBy", blockedBy);
            m.put("note", note);
            return m;
        }
    }

    private final DataSet data;
    private final Path fixtures;

    public Bars(DataSet data, Path fixtures) {
        this.data = data;
        this.fixtures = fixtures;
    }

    public List<Line> run() throws IOException {
        List<Line> out = new ArrayList<>();
        out.add(fixtures());
        PlantModel model = DataSet.readModel(data.model());
        Schedule baseline = null;
        String blocked = null;
        try {
            baseline = new FiniteCapacityScheduler().schedule(model);
        } catch (RuntimeException e) {
            blocked = blocker(e);
        }
        out.add(scheduleBar(model, baseline, blocked));
        out.add(planted());
        out.add(repairs(model, baseline, blocked));
        out.addAll(history());
        return out;
    }

    private Line fixtures() throws IOException {
        List<Fixtures.Outcome> res = Fixtures.runAll(fixtures);
        long ok = res.stream().filter(Fixtures.Outcome::passed).count();
        String first = res.stream().filter(o -> !o.passed()).map(o -> o.name() + ": " + o.why()).findFirst()
                .orElse("");
        return new Line("V0", "validator fixtures (hand-worked)", ok, res.size(), null, first);
    }

    private Line scheduleBar(PlantModel model, Schedule s, String blocked) {
        if (s == null) {
            return new Line("S1", "full schedule, zero violations", 0, 1, blocked, "");
        }
        Report r = new Validator(model).validate(s);
        return new Line("S1", "full schedule, zero violations", r.valid() ? 1 : 0, 1, null,
                r.valid() ? "" : r.total() + " violations, first: " + r.violations().get(0));
    }

    private Line planted() throws IOException {
        List<Path> dirs = data.plantedDirs();
        long ok = 0;
        String blocked = null;
        String note = "";
        for (Path d : dirs) {
            PlantModel m = DataSet.readModel(d);
            long target = DataSet.plantedMakespan(d);
            try {
                Schedule s = new FiniteCapacityScheduler().schedule(m);
                Report r = new Validator(m).validate(s);
                if (r.valid() && r.kpis().makespan() * 100 <= target * 103) {
                    ok++;
                } else if (note.isEmpty()) {
                    note = d.getFileName() + ": valid=" + r.valid() + " makespan " + r.kpis().makespan()
                            + " vs planted " + target;
                }
            } catch (RuntimeException e) {
                blocked = blocker(e);
                break;
            }
        }
        return new Line("P1", "planted instances within 3% of planted makespan", ok, dirs.size(), blocked, note);
    }

    private Line repairs(PlantModel model, Schedule baseline, String blocked) {
        List<Breakdown> bds = model.breakdowns();
        if (baseline == null) {
            return new Line("R1", "breakdown repairs valid and under 5 s", 0, bds.size(), blocked, "needs a baseline");
        }
        long ok = 0;
        String note = "";
        for (Breakdown b : bds) {
            try {
                long t0 = System.nanoTime();
                Schedule s = new Rescheduler(model).repair(baseline, b);
                long ms = (System.nanoTime() - t0) / 1_000_000;
                Report r = new Validator(model).validate(s, new Disruption(baseline, b));
                if (r.valid() && ms < 5000) {
                    ok++;
                } else if (note.isEmpty()) {
                    note = "scenario " + b.scenario() + ": valid=" + r.valid() + " in " + ms + " ms";
                }
            } catch (RuntimeException e) {
                return new Line("R1", "breakdown repairs valid and under 5 s", ok, bds.size(), blocker(e), note);
            }
        }
        return new Line("R1", "breakdown repairs valid and under 5 s", ok, bds.size(), null, note);
    }

    private List<Line> history() throws IOException {
        Path answersFile = data.history().resolve("answers.json");
        if (!Files.exists(answersFile)) {
            return List.of(new Line("H1", "history store matches answers", 0, 1, null, "no history generated"));
        }
        Answers a = Answers.read(answersFile);
        List<Line> out = new ArrayList<>();
        try (HistoryStore store = HistoryStore.open(data.store())) {
            String ingestBlock = null;
            try {
                store.ingest(data.history().resolve("movements.tsv.gz"));
            } catch (RuntimeException e) {
                ingestBlock = blocker(e);
            }
            int k = 1;
            for (TraceChecker.Group g : new TraceChecker(store, a).run()) {
                String blockedBy = ingestBlock != null ? ingestBlock : g.blockedBy();
                long passed = ingestBlock != null ? 0 : g.passed();
                out.add(new Line("H" + k++, g.name(), passed, g.total(), blockedBy,
                        g.firstFailures().isEmpty() ? "" : g.firstFailures().get(0)));
            }
        }
        return out;
    }

    private static String blocker(RuntimeException e) {
        String t = NotImplemented.taskOf(e);
        if (t == null) {
            throw e;
        }
        return t;
    }

    public static String table(List<Line> lines) {
        StringBuilder b = new StringBuilder();
        b.append(String.format("%-4s %-50s %15s  %s%n", "bar", "what", "passed", "status"));
        for (Line l : lines) {
            String status = l.blockedBy() != null ? "blocked by " + l.blockedBy()
                    : l.passed() == l.total() ? "PASS" : "FAIL " + l.note();
            b.append(String.format("%-4s %-50s %15s  %s%n", l.id(), l.name(), l.passed() + "/" + l.total(), status));
        }
        return b.toString();
    }

    public static String json(List<Line> lines) {
        List<Object> l = new ArrayList<>();
        for (Line x : lines) {
            l.add(x.toMap());
        }
        return Json.write(l);
    }
}
