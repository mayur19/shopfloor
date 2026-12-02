package shopfloor.history;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import shopfloor.util.Fnv;
import shopfloor.util.Rng;
import shopfloor.util.Tsv;

/**
 * Writes the movement history and its answer file. Two passes over the same
 * plan: the first counts movements and adds up how much of each raw batch is
 * consumed, the second writes rows with receipt quantities that make every
 * batch balance exactly, and records the ground truth (traces, as-of stock,
 * balance digests) that the history store is checked against.
 */
public final class MovementGenerator {
    /** About three years of history. */
    static final int HISTORY_SPAN = 3 * 365 * 1440;
    private static final double MOVEMENTS_PER_TREE = 43.0;

    private final long seed;
    private final int plants;
    private final long target;

    public MovementGenerator(long seed, int plants, long targetMovements) {
        this.seed = seed;
        this.plants = plants;
        this.target = targetMovements;
    }

    /** Generates into {@code dir}: movements.tsv.gz and answers.json. Returns the answers. */
    public Answers generate(Path dir) throws IOException {
        Files.createDirectories(dir);
        int spacing = Math.max(1, (int) (HISTORY_SPAN / Math.max(1.0, target / MOVEMENTS_PER_TREE)));
        long expectedUnits = Math.max(1, (long) (target * 0.4));
        Strides strides = new Strides(stride(expectedUnits, 10_000), stride(target / 200, 1_000),
                stride(target / 40, 1_000));
        Pass1 p1 = countPass(spacing, strides);
        return writePass(dir, spacing, strides, p1);
    }

    private static int stride(long population, int wanted) {
        return (int) Math.max(1, population / wanted);
    }

    private record Strides(int unit, int raw, int asOf) {
    }

    /** What the first pass learned. */
    private record Pass1(int trees, long[] demand, int[] lastUse) {
    }

    private Pass1 countPass(int spacing, Strides strides) {
        HistoryPlanner plan = new HistoryPlanner(seed, plants, spacing, strides.asOf());
        long count = 0;
        long[] demand = new long[1024];
        int[] lastUse = new int[1024];
        int k = 0;
        while (count < target) {
            HistoryPlanner.TreeOut t = plan.tree(k);
            count += t.events.size();
            for (long[] ri : t.rawIssues) {
                int ord = (int) ri[0];
                if (ord >= demand.length) {
                    demand = Arrays.copyOf(demand, Math.max(ord + 1, demand.length * 2));
                    lastUse = Arrays.copyOf(lastUse, demand.length);
                }
                demand[ord] += ri[1];
                lastUse[ord] = k;
            }
            k++;
        }
        int raws = plan.rawCount();
        return new Pass1(k, Arrays.copyOf(demand, raws), Arrays.copyOf(lastUse, raws));
    }

    private Answers writePass(Path dir, int spacing, Strides strides, Pass1 p1) throws IOException {
        HistoryPlanner plan = new HistoryPlanner(seed, plants, spacing, strides.asOf());
        Truth truth = new Truth(strides);
        List<List<Integer>> rawsByLastUse = bucketByLastUse(p1);
        long seq = 0;
        Path file = dir.resolve("movements.tsv.gz");
        String digest;
        try (Tsv.Writer w = Tsv.writer(file, Movement.HEADER)) {
            for (int k = 0; k < p1.trees(); k++) {
                HistoryPlanner.TreeOut t = plan.tree(k);
                fillReceipts(t, plan, p1);
                for (int ord : rawsByLastUse.get(k)) {
                    finishRaw(t, plan, p1, ord, truth, plan.treeTime(k) + 4400);
                }
                truth.tree(t);
                for (HistoryPlanner.Ev e : postingOrder(t, k)) {
                    e.seq = seq++;
                    w.row(e.seq, e.time, e.type, e.plant, e.batch, e.material, e.qty, e.from, e.order,
                            e.reverses == null ? -1 : e.reverses.seq);
                }
            }
            digest = w.digest();
        }
        for (HistoryPlanner.Final f : plan.openRemnants()) {
            truth.fin(f.batch(), f.material(), f.onHand());
        }
        Answers a = truth.answers(seq, p1.trees(), plan.rawCount(), plan.batches(), plan.orders(), digest, seed);
        Files.writeString(dir.resolve("answers.json"), a.toJson());
        return a;
    }

    private static List<List<Integer>> bucketByLastUse(Pass1 p1) {
        List<List<Integer>> b = new ArrayList<>(p1.trees());
        for (int k = 0; k < p1.trees(); k++) {
            b.add(new ArrayList<>(0));
        }
        for (int ord = 0; ord < p1.lastUse().length; ord++) {
            b.get(p1.lastUse()[ord]).add(ord);
        }
        return b;
    }

    /** Receipt quantity = consumption + slack; slack depends only on the raw batch. */
    private long slack(int ord, long demand) {
        Rng r = Rng.derive(seed, 200, ord);
        return HistoryPlanner.MIN_RAW_SLACK + demand * r.range(0, 5) / 100 + r.range(0, 50);
    }

    private void fillReceipts(HistoryPlanner.TreeOut t, HistoryPlanner plan, Pass1 p1) {
        for (HistoryPlanner.Ev e : t.events) {
            if (e.type == MovementType.RECEIVE) {
                int ord = plan.rawOrdinalOf(e.batch);
                e.qty = p1.demand()[ord] + slack(ord, p1.demand()[ord]);
            }
        }
    }

    /** After a raw batch's last use: maybe scrap or count-correct some of the slack, then finalise it. */
    private void finishRaw(HistoryPlanner.TreeOut t, HistoryPlanner plan, Pass1 p1, int ord, Truth truth, int time) {
        long left = slack(ord, p1.demand()[ord]);
        Rng r = Rng.derive(seed, 201, ord);
        int bid = plan.rawBatchId(ord);
        int mat = plan.rawMaterial(ord);
        int plant = plan.rawPlant(ord);
        if (r.chance(0.3)) {
            long s = r.rangeLong(1, left);
            t.events.add(new HistoryPlanner.Ev(time, MovementType.SCRAP, plant, bid, mat, s, -1, -1, null, false));
            left -= s;
        }
        if (left > 0 && r.chance(0.2)) {
            long a = r.rangeLong(1, left);
            t.events.add(new HistoryPlanner.Ev(time + 1, MovementType.ADJUST, plant, bid, mat, -a, -1, -1, null, false));
            left -= a;
        }
        truth.fin(bid, mat, left);
    }

    /**
     * Rows go out in effective-time order, except that about 2% are posted
     * late (at the end of their tree). Wrong-issue/reversal pairs stay in place.
     */
    private List<HistoryPlanner.Ev> postingOrder(HistoryPlanner.TreeOut t, int k) {
        List<HistoryPlanner.Ev> evs = new ArrayList<>(t.events);
        evs.sort((a, b) -> Integer.compare(a.time, b.time)); // stable
        Rng r = Rng.derive(seed, 300, k);
        List<HistoryPlanner.Ev> onTime = new ArrayList<>(evs.size());
        List<HistoryPlanner.Ev> late = new ArrayList<>();
        for (HistoryPlanner.Ev e : evs) {
            if (!e.pairPart && r.chance(0.02)) {
                late.add(e);
            } else {
                onTime.add(e);
            }
        }
        onTime.addAll(late);
        return onTime;
    }

    /** Ground truth collected while writing. */
    private static final class Truth {
        private final Strides strides;
        private final List<Answers.Backward> backward = new ArrayList<>();
        private final Map<Integer, long[]> forward = new TreeMap<>();
        private final List<Answers.AsOf> asOf = new ArrayList<>();
        private final Map<Integer, Long> perMaterial = new TreeMap<>();
        private long units;
        private long tracePairs;
        private long traceDigest;
        private long balanceDigest;
        private long onHandTotal;
        private long nonZero;
        private long finals;

        Truth(Strides strides) {
            this.strides = strides;
        }

        void tree(HistoryPlanner.TreeOut t) {
            for (HistoryPlanner.Unit u : t.units) {
                units++;
                tracePairs += u.raw().length;
                for (int raw : u.raw()) {
                    traceDigest += Fnv.term(u.batch(), raw);
                    if (sampled(raw, strides.raw())) {
                        forward.computeIfAbsent(raw, x -> new long[1])[0]++;
                    }
                }
                if (sampled(u.batch(), strides.unit())) {
                    backward.add(new Answers.Backward(u.batch(), u.raw().clone()));
                }
            }
            for (HistoryPlanner.Final f : t.finals) {
                fin(f.batch(), f.material(), f.onHand());
            }
            for (HistoryPlanner.AsOf a : t.asOf) {
                asOf.add(new Answers.AsOf(a.batch(), a.time(), a.onHand()));
            }
            for (HistoryPlanner.Ev e : t.events) {
                if (e.type == MovementType.RECEIVE && sampled(e.batch, strides.raw())) {
                    forward.computeIfAbsent(e.batch, x -> new long[1]);
                }
            }
        }

        private static boolean sampled(int id, int stride) {
            return Long.remainderUnsigned(Rng.mix(0x5EEDL ^ id), stride) == 0;
        }

        void fin(int batch, int material, long onHand) {
            if (onHand < 0) {
                throw new IllegalStateException("generator bug: batch " + batch + " ends at " + onHand);
            }
            finals++;
            balanceDigest += Fnv.term(batch, onHand);
            onHandTotal += onHand;
            if (onHand != 0) {
                nonZero++;
                perMaterial.merge(material, onHand, Long::sum);
            }
        }

        Answers answers(long movements, int trees, int raws, int batches, int orders, String fileDigest, long seed) {
            if (finals != batches) {
                throw new IllegalStateException("generator bug: " + finals + " batches finalised, " + batches
                        + " created");
            }
            List<long[]> fwd = new ArrayList<>();
            forward.forEach((raw, c) -> fwd.add(new long[] {raw, c[0]}));
            return new Answers(seed, movements, trees, raws, batches, orders, units, fileDigest,
                    backward, fwd, asOf, new Answers.Balance(String.format("%016x", balanceDigest), onHandTotal,
                    nonZero, perMaterial), tracePairs, String.format("%016x", traceDigest));
        }
    }
}
