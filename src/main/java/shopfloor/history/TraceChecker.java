package shopfloor.history;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import shopfloor.util.NotImplemented;

/**
 * Bar H1: the history store must reproduce the answer file exactly.
 * Each group counts pass/total; a group that hits a stub stops early and
 * records the task that blocks it.
 */
public final class TraceChecker {

    /** Result of one group of checks. */
    public record Group(String name, long passed, long total, String blockedBy, List<String> firstFailures) {
        public boolean ok() {
            return passed == total && blockedBy == null;
        }
    }

    private final HistoryStore store;
    private final Answers answers;

    public TraceChecker(HistoryStore store, Answers answers) {
        this.store = store;
        this.answers = answers;
    }

    public List<Group> run() {
        List<Group> out = new ArrayList<>();
        out.add(backward());
        out.add(forward());
        out.add(asOf());
        out.add(balance());
        out.add(population());
        return out;
    }

    private interface Check {
        String failure() throws Exception;
    }

    private static Group group(String name, List<Check> checks) {
        long passed = 0;
        List<String> fails = new ArrayList<>();
        for (Check c : checks) {
            try {
                String f = c.failure();
                if (f == null) {
                    passed++;
                } else if (fails.size() < 5) {
                    fails.add(f);
                }
            } catch (Exception e) {
                String task = NotImplemented.taskOf(e);
                if (task != null) {
                    return new Group(name, passed, checks.size(), task, fails);
                }
                if (fails.size() < 5) {
                    fails.add(e.toString());
                }
            }
        }
        return new Group(name, passed, checks.size(), null, fails);
    }

    private Group backward() {
        List<Check> cs = new ArrayList<>();
        for (Answers.Backward b : answers.backward()) {
            cs.add(() -> {
                int[] got = store.rawOf(b.unit());
                return Arrays.equals(got, b.raw()) ? null
                        : "unit " + b.unit() + ": got " + Arrays.toString(got) + ", want " + Arrays.toString(b.raw());
            });
        }
        return group("backward trace", cs);
    }

    private Group forward() {
        List<Check> cs = new ArrayList<>();
        for (long[] f : answers.forward()) {
            cs.add(() -> {
                long got = store.unitsFrom((int) f[0]);
                return got == f[1] ? null : "raw " + f[0] + ": got " + got + " units, want " + f[1];
            });
        }
        return group("forward trace", cs);
    }

    private Group asOf() {
        List<Check> cs = new ArrayList<>();
        for (Answers.AsOf a : answers.asOf()) {
            cs.add(() -> {
                long got = store.onHandAsOf(a.batch(), a.time());
                return got == a.onHand() ? null
                        : "batch " + a.batch() + " at " + a.time() + ": got " + got + ", want " + a.onHand();
            });
        }
        return group("as-of on-hand", cs);
    }

    private Group balance() {
        Check c = () -> {
            Answers.Balance got = store.balance();
            return got.equals(answers.balance()) ? null : "balance differs: " + got.digest() + " vs "
                    + answers.balance().digest();
        };
        return group("batch balance", List.of(c));
    }

    private Group population() {
        Check c = () -> {
            Map<String, String> got = store.traceAll();
            Map<String, String> want = new LinkedHashMap<>();
            want.put("units", String.valueOf(answers.units()));
            want.put("pairs", String.valueOf(answers.tracePairs()));
            want.put("digest", answers.traceDigest());
            return want.equals(got) ? null : "population trace " + got + " vs " + want;
        };
        return group("every unit traced", List.of(c));
    }
}
