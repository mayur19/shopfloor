package shopfloor.history;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import shopfloor.util.Rng;

/**
 * Plans the movement history one production "lot tree" at a time: raw
 * batches are issued to a mixing order, the mix is split, each part goes to
 * a finishing order that also draws one more raw material and turns out
 * serialised units. Small leftovers can be carried into the next tree at the
 * same plant (a remnant merge), so genealogy crosses tree boundaries.
 *
 * Both generator passes call {@link #tree(int)} with identical results; the
 * only state carried between trees is material use counters, the raw batch
 * table, the batch and order counters and the pending remnant per plant.
 */
final class HistoryPlanner {
    static final int RAW_MATERIALS_PER_PLANT = 40;
    static final int USES_PER_RAW_BATCH = 25;
    static final int MIN_RAW_SLACK = 200;
    static final int MAX_WRONG_ISSUE = 50;

    /** A movement before it gets a sequence number. */
    static final class Ev {
        final int time;
        final MovementType type;
        int plant;
        final int batch;
        final int material;
        long qty;
        final int from;
        final int order;
        final Ev reverses;
        final boolean pairPart;
        long seq = -1;

        Ev(int time, MovementType type, int plant, int batch, int material, long qty, int from, int order,
           Ev reverses, boolean pairPart) {
            this.time = time;
            this.type = type;
            this.plant = plant;
            this.batch = batch;
            this.material = material;
            this.qty = qty;
            this.from = from;
            this.order = order;
            this.reverses = reverses;
            this.pairPart = pairPart;
        }
    }

    /** A finished unit and the raw batches it was made from. */
    record Unit(int batch, int[] raw) {
    }

    /** A non-raw batch whose final on-hand is now certain. */
    record Final(int batch, int material, long onHand) {
    }

    /** On-hand of a batch as of an effective time (inclusive). */
    record AsOf(int batch, int time, long onHand) {
    }

    /** Everything one tree produced. */
    static final class TreeOut {
        final List<Ev> events = new ArrayList<>();
        final List<Unit> units = new ArrayList<>();
        final List<Final> finals = new ArrayList<>();
        final List<AsOf> asOf = new ArrayList<>();
        /** Raw ordinals issued (correctly) in this tree, with quantities. */
        final List<long[]> rawIssues = new ArrayList<>();
    }

    /** A leftover waiting at a plant; {@code ready} is the effective time it came into existence. */
    private record Remnant(int batch, int material, long qty, TreeSet<Integer> closure, int ready) {
    }

    private final long seed;
    private final int plants;
    private final int spacing;
    private final Map<Long, Integer> rawOrdinalByKey = new HashMap<>();
    private final List<Integer> rawBatchIds = new ArrayList<>();
    private final Map<Integer, Integer> rawOrdinalByBatch = new HashMap<>();
    private final List<Integer> rawMaterial = new ArrayList<>();
    private final List<Integer> rawPlant = new ArrayList<>();
    private final int[] useCounter;
    private final Remnant[] pending;
    private int nextBatch;
    private int nextOrder;
    private int treeStart;
    private final int asOfStride;

    HistoryPlanner(long seed, int plants, int spacing, int asOfStride) {
        this.seed = seed;
        this.plants = plants;
        this.spacing = spacing;
        this.useCounter = new int[plants * RAW_MATERIALS_PER_PLANT];
        this.pending = new Remnant[plants];
        this.asOfStride = asOfStride;
    }

    int rawCount() {
        return rawBatchIds.size();
    }

    int rawBatchId(int ordinal) {
        return rawBatchIds.get(ordinal);
    }

    /** Raw ordinal of a raw batch id. */
    int rawOrdinalOf(int batch) {
        Integer o = rawOrdinalByBatch.get(batch);
        if (o == null) {
            throw new IllegalArgumentException("not a raw batch: " + batch);
        }
        return o;
    }

    int rawMaterial(int ordinal) {
        return rawMaterial.get(ordinal);
    }

    int rawPlant(int ordinal) {
        return rawPlant.get(ordinal);
    }

    int batches() {
        return nextBatch;
    }

    int orders() {
        return nextOrder;
    }

    /** Pending remnants still on hand when generation stops. */
    List<Final> openRemnants() {
        List<Final> out = new ArrayList<>();
        for (Remnant r : pending) {
            if (r != null) {
                out.add(new Final(r.batch(), r.material(), r.qty()));
            }
        }
        return out;
    }

    int treeTime(int k) {
        return k * spacing;
    }

    TreeOut tree(int k) {
        Rng r = Rng.derive(seed, 100, k);
        TreeOut out = new TreeOut();
        int plant = r.nextInt(plants);
        int product = r.nextInt(200);
        int t = treeTime(k);
        treeStart = t;
        int orderA = nextOrder++;
        TreeSet<Integer> closure = new TreeSet<>();
        long total = issueRaw(out, r, plant, t, orderA, r.range(2, 4), closure);
        int interMat = 100_000 + plant * 1000 + product;
        int ba = nextBatch++;
        long qtyA = total * r.range(920, 990) / 1000;
        out.events.add(ev(t + 120, MovementType.PRODUCE, plant, ba, interMat, qtyA, -1, orderA));
        int cur = ba;
        long curQty = qtyA;
        List<long[]> curEvents = new ArrayList<>();
        curEvents.add(new long[] {t + 120, qtyA});
        Remnant rem = pending[plant];
        if (rem != null && rem.ready() < t + 150 && r.chance(0.5)) {
            int m = nextBatch++;
            out.events.add(ev(t + 150, MovementType.MERGE, plant, m, interMat, qtyA, ba, -1));
            out.events.add(ev(t + 150, MovementType.MERGE, plant, m, interMat, rem.qty(), rem.batch(), -1));
            out.finals.add(new Final(ba, interMat, 0));
            out.finals.add(new Final(rem.batch(), rem.material(), 0));
            closure.addAll(rem.closure());
            pending[plant] = null;
            cur = m;
            curQty = qtyA + rem.qty();
            curEvents.clear();
            curEvents.add(new long[] {t + 150, curQty});
        }
        if (r.chance(0.3)) {
            long s = r.rangeLong(1, Math.max(1, curQty / 50));
            out.events.add(ev(t + 160, MovementType.SCRAP, plant, cur, interMat, s, -1, -1));
            curQty -= s;
            curEvents.add(new long[] {t + 160, -s});
        }
        long keep = r.chance(0.2) ? r.rangeLong(1, Math.max(1, curQty / 100)) : 0;
        int nc = r.range(2, 3);
        long[] parts = split(curQty - keep, nc, r);
        int[] children = new int[nc];
        for (int i = 0; i < nc; i++) {
            children[i] = nextBatch++;
            out.events.add(ev(t + 180, MovementType.SPLIT, plant, children[i], interMat, parts[i], cur, -1));
        }
        curEvents.add(new long[] {t + 180, -(curQty - keep)});
        if (keep > 0 && r.chance(0.3)) {
            long adj = r.rangeLong(1, keep);
            out.events.add(ev(t + 200, MovementType.ADJUST, plant, cur, interMat, -adj, -1, -1));
            keep -= adj;
            curEvents.add(new long[] {t + 200, -adj});
        }
        out.finals.add(new Final(cur, interMat, keep));
        recordAsOf(out, cur, curEvents);
        for (int i = 0; i < nc; i++) {
            finishChild(out, r, plant, product, t, i, children[i], parts[i], interMat, closure);
        }
        return out;
    }

    private void finishChild(TreeOut out, Rng r, int plant, int product, int t, int i, int child, long qty,
                             int interMat, TreeSet<Integer> closure) {
        int childPlant = plant;
        if (plants > 1 && r.chance(0.05)) {
            childPlant = (plant + 1 + r.nextInt(plants - 1)) % plants;
            out.events.add(ev(t + 240, MovementType.TRANSFER, childPlant, child, interMat, 0, -1, -1));
        }
        int orderB = nextOrder++;
        long left = r.chance(0.25) ? r.rangeLong(1, Math.max(1, qty / 20)) : 0;
        if (left >= qty) {
            left = 0;
        }
        out.events.add(ev(t + 300 + i * 60, MovementType.ISSUE, childPlant, child, interMat, qty - left, -1, orderB));
        TreeSet<Integer> unitClosure = new TreeSet<>(closure);
        if (r.chance(0.4)) {
            issueRaw(out, r, plant, t + 310 + i * 60, orderB, 1, unitClosure);
        }
        int[] raw = unitClosure.stream().mapToInt(Integer::intValue).toArray();
        int finMat = 200_000 + plant * 1000 + product;
        int n = r.range(2, 12);
        for (int u = 0; u < n; u++) {
            int unit = nextBatch++;
            out.events.add(ev(t + 600 + i * 60 + u, MovementType.PRODUCE, childPlant, unit, finMat, 1, -1, orderB));
            out.units.add(new Unit(unit, raw));
            boolean shipped = r.chance(0.7);
            if (shipped) {
                out.events.add(ev(t + r.range(1440, 4320), MovementType.SHIP, childPlant, unit, finMat, 1, -1, -1));
            }
            out.finals.add(new Final(unit, finMat, shipped ? 0 : 1));
        }
        if (left > 0 && pending[childPlant] == null && r.chance(0.3) && closure.size() < 40) {
            pending[childPlant] = new Remnant(child, interMat, left, new TreeSet<>(closure), t + 180);
        } else if (left > 0 && r.chance(0.5)) {
            out.events.add(ev(t + 900, MovementType.SCRAP, childPlant, child, interMat, left, -1, -1));
            out.finals.add(new Final(child, interMat, 0));
        } else {
            out.finals.add(new Final(child, interMat, left));
        }
    }

    /** Issues {@code count} raw materials to {@code order}; returns the quantity issued. */
    private long issueRaw(TreeOut out, Rng r, int plant, int t, int order, int count, TreeSet<Integer> closure) {
        long total = 0;
        int base = plant * RAW_MATERIALS_PER_PLANT;
        int first = r.nextInt(RAW_MATERIALS_PER_PLANT);
        for (int j = 0; j < count; j++) {
            int mat = base + (first + j * 7) % RAW_MATERIALS_PER_PLANT;
            int idx = useCounter[mat]++ / USES_PER_RAW_BATCH;
            int draws = r.chance(0.3) ? 2 : 1;
            for (int d = 0; d < draws; d++) {
                int ord = rawFor(out, r, plant, mat, idx + d);
                int bid = rawBatchIds.get(ord);
                long q = r.range(500, 20_000);
                int when = t + r.range(0, 60);
                if (order > 0 && r.chance(0.02)) {
                    long wq = r.range(1, MAX_WRONG_ISSUE);
                    Ev wrong = new Ev(when, MovementType.ISSUE, plant, bid, mat, wq, -1, order - 1, null, true);
                    out.events.add(wrong);
                    out.events.add(new Ev(when + 1, MovementType.REVERSAL, plant, bid, mat, wq, -1, order - 1,
                            wrong, true));
                    when += 2;
                }
                out.events.add(ev(when, MovementType.ISSUE, plant, bid, mat, q, -1, order));
                out.rawIssues.add(new long[] {ord, q});
                closure.add(bid);
                total += q;
            }
        }
        return total;
    }

    /**
     * The raw batch for (material, index), creating it on first use. Its
     * receipt is dated before the start of the current tree, and every later
     * tree starts later, so no batch is ever issued before it arrives.
     */
    private int rawFor(TreeOut out, Rng r, int plant, int mat, int idx) {
        long key = ((long) mat << 32) | idx;
        Integer ord = rawOrdinalByKey.get(key);
        if (ord != null) {
            return ord;
        }
        int o = rawBatchIds.size();
        int bid = nextBatch++;
        rawOrdinalByKey.put(key, o);
        rawBatchIds.add(bid);
        rawOrdinalByBatch.put(bid, o);
        rawMaterial.add(mat);
        rawPlant.add(plant);
        // Quantity is filled in by the second pass once total demand is known.
        out.events.add(ev(Math.max(0, treeStart - r.range(60, 10_080)), MovementType.RECEIVE, plant, bid, mat, -1, -1, -1));
        return o;
    }

    private static long[] split(long total, int n, Rng r) {
        long[] w = new long[n];
        long ws = 0;
        for (int i = 0; i < n; i++) {
            w[i] = r.range(1, 10);
            ws += w[i];
        }
        long[] out = new long[n];
        long used = 0;
        for (int i = 0; i < n; i++) {
            out[i] = i == n - 1 ? total - used : Math.max(1, total * w[i] / ws);
            used += out[i];
        }
        return out;
    }

    private void recordAsOf(TreeOut out, int batch, List<long[]> events) {
        if (Long.remainderUnsigned(Rng.mix(seed ^ batch), asOfStride) != 0) {
            return;
        }
        int first = (int) events.get(0)[0];
        int last = (int) events.get(events.size() - 1)[0];
        int[] probes = {first - 1, first, (first + last) / 2, last};
        for (int p : probes) {
            long v = 0;
            for (long[] e : events) {
                if (e[0] <= p) {
                    v += e[1];
                }
            }
            out.asOf.add(new AsOf(batch, p, v));
        }
    }

    private static Ev ev(int time, MovementType type, int plant, int batch, int material, long qty, int from,
                         int order) {
        return new Ev(time, type, plant, batch, material, qty, from, order, null, false);
    }
}
