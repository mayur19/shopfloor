package shopfloor.history;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import shopfloor.util.Fnv;
import shopfloor.util.Tsv;

/**
 * The slow, obviously-correct oracle for the movement history. It loads
 * every row into hash maps and answers by brute force, which is fine for the
 * tiny and small profiles and hopeless at 50 million rows. Its job is to
 * prove that the generator's answer file is right; the real store
 * ({@link HistoryStore}) is judged against the answer file, not against this.
 */
public final class ReferenceReplay {
    private final List<Movement> rows = new ArrayList<>();
    private final Set<Long> reversed = new HashSet<>();
    private final Map<Integer, Integer> material = new HashMap<>();
    private final Set<Integer> rawBatches = new HashSet<>();
    private final Map<Integer, List<Integer>> parents = new HashMap<>();
    private final Map<Integer, List<Integer>> children = new HashMap<>();
    private Map<Integer, List<Integer>> rowsByBatch;

    private ReferenceReplay() {
    }

    public static ReferenceReplay load(Path movements) throws IOException {
        ReferenceReplay r = new ReferenceReplay();
        try (Tsv.Reader in = Tsv.reader(movements)) {
            for (String[] c = in.next(); c != null; c = in.next()) {
                Movement m = Movement.parse(c);
                r.rows.add(m);
                if (m.type() == MovementType.REVERSAL) {
                    r.reversed.add(m.reverses());
                }
            }
        }
        r.buildGraph();
        return r;
    }

    private void buildGraph() {
        Map<Integer, List<Integer>> issuedTo = new HashMap<>();
        Map<Integer, List<Integer>> producedBy = new HashMap<>();
        for (Movement m : rows) {
            if (reversed.contains(m.seq())) {
                continue;
            }
            switch (m.type()) {
                case RECEIVE -> {
                    rawBatches.add(m.batch());
                    material.put(m.batch(), m.material());
                }
                case ISSUE -> issuedTo.computeIfAbsent(m.order(), k -> new ArrayList<>()).add(m.batch());
                case PRODUCE -> {
                    producedBy.computeIfAbsent(m.order(), k -> new ArrayList<>()).add(m.batch());
                    material.put(m.batch(), m.material());
                }
                case SPLIT, MERGE -> {
                    link(m.from(), m.batch());
                    material.put(m.batch(), m.material());
                }
                default -> {
                }
            }
        }
        producedBy.forEach((order, outs) -> {
            for (int in : issuedTo.getOrDefault(order, List.of())) {
                for (int out : outs) {
                    link(in, out);
                }
            }
        });
    }

    private void link(int parent, int child) {
        parents.computeIfAbsent(child, k -> new ArrayList<>()).add(parent);
        children.computeIfAbsent(parent, k -> new ArrayList<>()).add(child);
    }

    public int rows() {
        return rows.size();
    }

    public static boolean isFinished(int materialCode) {
        return materialCode >= 200_000;
    }

    /** Raw batches a batch was made from, by walking parents. */
    public int[] rawOf(int batch) {
        Set<Integer> seen = new HashSet<>();
        TreeSet<Integer> raw = new TreeSet<>();
        List<Integer> stack = new ArrayList<>(List.of(batch));
        while (!stack.isEmpty()) {
            int b = stack.remove(stack.size() - 1);
            if (!seen.add(b)) {
                continue;
            }
            if (rawBatches.contains(b)) {
                raw.add(b);
            }
            stack.addAll(parents.getOrDefault(b, List.of()));
        }
        return raw.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Finished units made from a batch, by walking children. */
    public long unitsFrom(int batch) {
        Set<Integer> seen = new HashSet<>();
        long n = 0;
        List<Integer> stack = new ArrayList<>(List.of(batch));
        while (!stack.isEmpty()) {
            int b = stack.remove(stack.size() - 1);
            if (!seen.add(b)) {
                continue;
            }
            if (isFinished(material.getOrDefault(b, 0))) {
                n++;
            }
            stack.addAll(children.getOrDefault(b, List.of()));
        }
        return n;
    }

    /** Signed effect of a row on its batch, and on its parent for SPLIT/MERGE. */
    private static long[] effect(Movement m) {
        return switch (m.type()) {
            case RECEIVE, PRODUCE -> new long[] {m.batch(), m.qty()};
            case ISSUE, SCRAP, SHIP -> new long[] {m.batch(), -m.qty()};
            case ADJUST -> new long[] {m.batch(), m.qty()};
            case SPLIT, MERGE -> new long[] {m.batch(), m.qty(), m.from(), -m.qty()};
            case TRANSFER, REVERSAL -> new long[0];
        };
    }

    /** On-hand of a batch counting rows with effective time at or before {@code time}. */
    public long onHandAsOf(int batch, int time) {
        if (rowsByBatch == null) {
            rowsByBatch = new HashMap<>();
            for (int i = 0; i < rows.size(); i++) {
                long[] e = effect(rows.get(i));
                for (int k = 0; k < e.length; k += 2) {
                    rowsByBatch.computeIfAbsent((int) e[k], x -> new ArrayList<>(4)).add(i);
                }
            }
        }
        long v = 0;
        for (int i : rowsByBatch.getOrDefault(batch, List.of())) {
            Movement m = rows.get(i);
            if (m.time() > time || reversed.contains(m.seq())) {
                continue;
            }
            long[] e = effect(m);
            for (int k = 0; k < e.length; k += 2) {
                if (e[k] == batch) {
                    v += e[k + 1];
                }
            }
        }
        return v;
    }

    /** Compares everything against the answer file; returns human-readable mismatches (empty when all agree). */
    public List<String> check(Answers a) {
        List<String> bad = new ArrayList<>();
        if (rows.size() != a.movements()) {
            bad.add("movement count " + rows.size() + " != " + a.movements());
        }
        checkBalance(a, bad);
        for (Answers.Backward b : a.backward()) {
            int[] got = rawOf(b.unit());
            if (!Arrays.equals(got, b.raw())) {
                bad.add("unit " + b.unit() + " raw " + Arrays.toString(got) + " != " + Arrays.toString(b.raw()));
            }
        }
        for (long[] f : a.forward()) {
            long got = unitsFrom((int) f[0]);
            if (got != f[1]) {
                bad.add("raw " + f[0] + " feeds " + got + " units, answer says " + f[1]);
            }
        }
        for (Answers.AsOf s : a.asOf()) {
            long got = onHandAsOf(s.batch(), s.time());
            if (got != s.onHand()) {
                bad.add("batch " + s.batch() + " at " + s.time() + " has " + got + ", answer says " + s.onHand());
            }
        }
        checkTraceDigest(a, bad);
        return bad;
    }

    private void checkBalance(Answers a, List<String> bad) {
        Map<Integer, Long> onHand = new HashMap<>();
        List<Movement> ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparingInt(Movement::time).thenComparingLong(Movement::seq));
        for (Movement m : ordered) {
            if (reversed.contains(m.seq())) {
                continue;
            }
            long[] e = effect(m);
            for (int k = 0; k < e.length; k += 2) {
                long v = onHand.merge((int) e[k], e[k + 1], Long::sum);
                if (v < 0 && bad.size() < 20) {
                    bad.add("batch " + e[k] + " negative (" + v + ") at time " + m.time());
                }
            }
        }
        long digest = 0;
        long total = 0;
        long nonZero = 0;
        Map<Integer, Long> perMat = new TreeMap<>();
        for (Map.Entry<Integer, Long> e : onHand.entrySet()) {
            digest += Fnv.term(e.getKey(), e.getValue());
            total += e.getValue();
            if (e.getValue() != 0) {
                nonZero++;
                perMat.merge(material.getOrDefault(e.getKey(), -1), e.getValue(), Long::sum);
            }
        }
        if (onHand.size() != a.batches()) {
            bad.add("batches " + onHand.size() + " != " + a.batches());
        }
        if (!String.format("%016x", digest).equals(a.balance().digest())) {
            bad.add("balance digest " + String.format("%016x", digest) + " != " + a.balance().digest());
        }
        if (total != a.balance().onHandTotal() || nonZero != a.balance().nonZeroBatches()) {
            bad.add("on-hand total/non-zero " + total + "/" + nonZero + " != " + a.balance().onHandTotal() + "/"
                    + a.balance().nonZeroBatches());
        }
        if (!perMat.equals(a.balance().perMaterial())) {
            bad.add("per-material on-hand differs");
        }
    }

    private void checkTraceDigest(Answers a, List<String> bad) {
        long pairs = 0;
        long digest = 0;
        long units = 0;
        for (Map.Entry<Integer, Integer> e : material.entrySet()) {
            if (!isFinished(e.getValue())) {
                continue;
            }
            units++;
            for (int raw : rawOf(e.getKey())) {
                pairs++;
                digest += Fnv.term(e.getKey(), raw);
            }
        }
        if (units != a.units()) {
            bad.add("units " + units + " != " + a.units());
        }
        if (pairs != a.tracePairs() || !String.format("%016x", digest).equals(a.traceDigest())) {
            bad.add("trace pairs/digest " + pairs + "/" + String.format("%016x", digest) + " != " + a.tracePairs()
                    + "/" + a.traceDigest());
        }
    }
}
