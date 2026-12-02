package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import shopfloor.history.Answers;
import shopfloor.history.HistoryStore;
import shopfloor.history.MovementGenerator;
import shopfloor.history.ReferenceReplay;
import shopfloor.history.TraceChecker;
import shopfloor.testing.Test;

public class HistoryTest {
    /** Pinned digest of movements.tsv.gz content for 20,000 movements, 2 plants, seed 1729. */
    private static final String TINY_FILE = "e521f5c7a16ff07a";

    private static Path generated;

    private static synchronized Path tiny() throws IOException {
        if (generated == null) {
            generated = Files.createTempDirectory("sf-history");
            new MovementGenerator(1729, 2, 20_000).generate(generated);
        }
        return generated;
    }

    @Test
    public void answersAgreeWithReferenceReplay() throws Exception {
        Path d = tiny();
        ReferenceReplay r = ReferenceReplay.load(d.resolve("movements.tsv.gz"));
        List<String> bad = r.check(Answers.read(d.resolve("answers.json")));
        check(bad.isEmpty(), "mismatches: " + bad);
    }

    @Test
    public void historyIsPinned() throws Exception {
        Answers a = Answers.read(tiny().resolve("answers.json"));
        eq(TINY_FILE, a.fileDigest(), "movements file digest");
        check(a.movements() >= 20_000, "at least the target number of movements");
        check(!a.backward().isEmpty() && !a.forward().isEmpty() && !a.asOf().isEmpty(), "samples present");
    }

    @Test
    public void historyHasTheHardCases() throws Exception {
        ReferenceReplay r = ReferenceReplay.load(tiny().resolve("movements.tsv.gz"));
        String text;
        try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(tiny().resolve("movements.tsv.gz")))) {
            text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        for (String kind : new String[] {"REVERSAL", "MERGE", "TRANSFER", "ADJUST", "SCRAP", "SHIP", "SPLIT"}) {
            check(text.contains("\t" + kind + "\t"), "history should contain " + kind + " rows");
        }
        long late = 0;
        int prev = Integer.MIN_VALUE;
        for (String line : text.split("\n")) {
            String[] c = line.split("\t");
            if (c[0].equals("seq")) {
                continue;
            }
            int t = Integer.parseInt(c[1]);
            if (t < prev) {
                late++;
            }
            prev = t;
        }
        check(late > 100, "posting order should often disagree with effective time, got " + late);
        check(r.rows() > 0, "rows loaded");
    }

    @Test
    public void checkerPassesAgainstTheReferenceAndBlocksOnTheStub() throws Exception {
        Path d = tiny();
        Answers a = Answers.read(d.resolve("answers.json"));
        ReferenceReplay ref = ReferenceReplay.load(d.resolve("movements.tsv.gz"));
        for (TraceChecker.Group g : new TraceChecker(new ReplayStore(ref, a), a).run()) {
            check(g.ok(), g.name() + " " + g.passed() + "/" + g.total() + " " + g.firstFailures());
        }
        try (HistoryStore stub = HistoryStore.open(Files.createTempDirectory("sf-store"))) {
            List<TraceChecker.Group> gs = new TraceChecker(stub, a).run();
            eq("SF-601", gs.get(0).blockedBy(), "backward trace blocked by its task");
            eq(0L, gs.get(0).passed(), "nothing passes on the stub");
        }
    }

    /** Adapter so the checker can be tested against the oracle. Too slow for anything but tiny data. */
    private record ReplayStore(ReferenceReplay ref, Answers a) implements HistoryStore {
        @Override
        public void ingest(Path movements) {
        }

        @Override
        public int[] rawOf(int batch) {
            return ref.rawOf(batch);
        }

        @Override
        public long unitsFrom(int batch) {
            return ref.unitsFrom(batch);
        }

        @Override
        public long onHandAsOf(int batch, int time) {
            return ref.onHandAsOf(batch, time);
        }

        @Override
        public Answers.Balance balance() {
            return ref.check(a).isEmpty() ? a.balance() : null;
        }

        @Override
        public Map<String, String> traceAll() {
            Map<String, String> m = new java.util.LinkedHashMap<>();
            m.put("units", String.valueOf(a.units()));
            m.put("pairs", String.valueOf(a.tracePairs()));
            m.put("digest", ref.check(a).isEmpty() ? a.traceDigest() : "mismatch");
            return m;
        }

        @Override
        public void close() {
        }
    }
}
