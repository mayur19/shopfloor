package shopfloor.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import shopfloor.api.Server;
import shopfloor.bench.Bars;
import shopfloor.bench.Bench;
import shopfloor.gen.DataSet;
import shopfloor.gen.ModelIo;
import shopfloor.gen.PlantGenerator;
import shopfloor.gen.PlantedGenerator;
import shopfloor.gen.Profile;
import shopfloor.history.Answers;
import shopfloor.history.MovementGenerator;
import shopfloor.history.ReferenceReplay;
import shopfloor.model.Breakdown;
import shopfloor.model.PlantModel;
import shopfloor.schedule.Disruption;
import shopfloor.schedule.Fixtures;
import shopfloor.schedule.Report;
import shopfloor.schedule.Schedule;
import shopfloor.schedule.ScheduleIo;
import shopfloor.schedule.Validator;
import shopfloor.schedule.Violation;

/** Command-line entry point. Run with no arguments for usage. */
public final class Main {
    /** The seed every pinned digest and every published number uses. */
    public static final long DEFAULT_SEED = 1729L;

    private static final String USAGE = """
            usage: shopfloor <command> [options]

              gen       --profile tiny|small|medium|full [--out data/<profile>] [--seed N]
                        [--only model,planted,history]
              verify-history --data data/<profile>   check answers.json with the slow reference replay
              fixtures  [--dir tests/fixtures/validator]   run the hand-worked validator cases
              validate  --model DIR --schedule FILE [--breakdown N --baseline FILE]
              bars      --data data/<profile>   every correctness bar, pass/total
              bench     --data data/<profile> [--budgets bench/budgets.json]
              serve     --data data/<profile> [--port 8080] [--web web]
            """;

    private Main() {
    }

    public static void main(String[] argv) throws Exception {
        if (argv.length == 0) {
            System.out.print(USAGE);
            System.exit(2);
        }
        Args a = new Args(argv, 1);
        int code = switch (argv[0]) {
            case "gen" -> gen(a);
            case "verify-history" -> verifyHistory(a);
            case "fixtures" -> fixtures(a);
            case "validate" -> validate(a);
            case "bars" -> bars(a);
            case "bench" -> new Bench(new DataSet(Path.of(a.require("data"))),
                    Path.of(a.get("budgets", "bench/budgets.json"))).run();
            case "serve" -> serve(a);
            default -> {
                System.err.print(USAGE);
                yield 2;
            }
        };
        System.exit(code);
    }

    private static int gen(Args a) throws IOException {
        Profile p = Profile.named(a.require("profile"));
        long seed = a.getLong("seed", DEFAULT_SEED);
        DataSet ds = new DataSet(Path.of(a.get("out", "data/" + p.name())));
        String only = a.get("only", "model,planted,history");
        if (only.contains("model")) {
            long t0 = System.nanoTime();
            PlantModel m = new PlantGenerator(p, seed).generate();
            ModelIo.write(m, ds.model(), p.name(), seed);
            System.out.printf("model: %d plants, %d machines, %d orders, %d operations (%.1f s)%n", m.plants(),
                    m.machines().size(), m.orders().size(), m.operations().size(), secs(t0));
        }
        if (only.contains("planted")) {
            List<int[]> sizes = DataSet.plantedSizes(p);
            for (int i = 0; i < sizes.size(); i++) {
                int[] s = sizes.get(i);
                long t0 = System.nanoTime();
                PlantedGenerator.Planted pl = new PlantedGenerator(seed + 1000 + i).generate(s[0], s[1], s[2]);
                ds.writePlanted(i, pl, p.name(), seed + 1000 + i);
                System.out.printf("planted %02d: %d machines, %d operations, makespan %d (%.1f s)%n", i, s[1], s[2],
                        pl.makespan(), secs(t0));
            }
        }
        if (only.contains("history")) {
            long t0 = System.nanoTime();
            Answers ans = new MovementGenerator(seed, p.plants(), p.movements()).generate(ds.history());
            System.out.printf("history: %d movements, %d batches, %d finished units (%.1f s)%n", ans.movements(),
                    ans.batches(), ans.units(), secs(t0));
        }
        return 0;
    }

    private static double secs(long t0) {
        return (System.nanoTime() - t0) / 1e9;
    }

    private static int verifyHistory(Args a) throws IOException {
        DataSet ds = new DataSet(Path.of(a.require("data")));
        ReferenceReplay r = ReferenceReplay.load(ds.history().resolve("movements.tsv.gz"));
        List<String> bad = r.check(Answers.read(ds.history().resolve("answers.json")));
        bad.stream().limit(20).forEach(System.out::println);
        System.out.println(bad.isEmpty() ? "answers.json agrees with the reference replay (" + r.rows() + " rows)"
                : bad.size() + " mismatches");
        return bad.isEmpty() ? 0 : 1;
    }

    private static int fixtures(Args a) throws IOException {
        List<Fixtures.Outcome> res = Fixtures.runAll(Path.of(a.get("dir", "tests/fixtures/validator")));
        long ok = 0;
        for (Fixtures.Outcome o : res) {
            System.out.printf("%-4s %s%s%n", o.passed() ? "ok" : "FAIL", o.name(), o.passed() ? "" : "  " + o.why());
            ok += o.passed() ? 1 : 0;
        }
        System.out.printf("%d/%d fixtures pass%n", ok, res.size());
        return ok == res.size() ? 0 : 1;
    }

    private static int validate(Args a) throws IOException {
        PlantModel m = ModelIo.read(Path.of(a.require("model")));
        Schedule s = ScheduleIo.read(Path.of(a.require("schedule")));
        Disruption d = null;
        if (a.get("breakdown", null) != null) {
            int n = Integer.parseInt(a.require("breakdown"));
            Breakdown b = m.breakdowns().get(n);
            d = new Disruption(ScheduleIo.read(Path.of(a.require("baseline"))), b);
        }
        long t0 = System.nanoTime();
        Report r = new Validator(m).validate(s, d);
        System.out.printf("validated %d assignments in %.2f s%n", s.size(), secs(t0));
        for (Violation.Code c : Violation.Code.values()) {
            if (r.count(c) > 0) {
                System.out.printf("  %-18s %d%n", c, r.count(c));
            }
        }
        r.violations().stream().limit(10).forEach(v -> System.out.println("  " + v));
        System.out.println(r.valid() ? "VALID " + r.kpis() : "INVALID: " + r.total() + " violations");
        return r.valid() ? 0 : 1;
    }

    private static int bars(Args a) throws IOException {
        DataSet ds = new DataSet(Path.of(a.require("data")));
        List<Bars.Line> lines = new Bars(ds, Path.of(a.get("fixtures", "tests/fixtures/validator"))).run();
        System.out.print(Bars.table(lines));
        Files.writeString(ds.root().resolve("bars.json"), Bars.json(lines));
        return 0;
    }

    private static int serve(Args a) throws IOException {
        DataSet ds = new DataSet(Path.of(a.require("data")));
        Server s = new Server(ds, Path.of(a.get("web", "web")), (int) a.getLong("port", 8080));
        s.start();
        System.out.println("listening on http://127.0.0.1:" + s.port() + "/");
        return s.awaitStop();
    }
}
