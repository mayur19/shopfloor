package shopfloor.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The minutes a machine can work: its calendar minus planned downtime minus
 * any breakdown. Stored as sorted, disjoint, non-adjacent intervals with a
 * prefix sum so "working minutes between a and b" is two binary searches.
 */
public final class Availability {
    private final int[] starts;
    private final int[] ends;
    private final long[] before; // working minutes before interval k

    private Availability(int[] starts, int[] ends) {
        this.starts = starts;
        this.ends = ends;
        this.before = new long[starts.length + 1];
        for (int k = 0; k < starts.length; k++) {
            before[k + 1] = before[k] + (ends[k] - starts[k]);
        }
    }

    /** Builds from calendar intervals (sorted) minus the given closed windows. */
    public static Availability of(List<Interval> calendar, List<Interval> closed) {
        List<Interval> cut = new ArrayList<>(closed);
        cut.sort((a, b) -> Integer.compare(a.start(), b.start()));
        List<int[]> out = new ArrayList<>();
        for (Interval iv : calendar) {
            int s = iv.start();
            int e = iv.end();
            for (Interval c : cut) {
                if (c.end() <= s || c.start() >= e) {
                    continue;
                }
                if (c.start() > s) {
                    add(out, s, c.start());
                }
                s = Math.max(s, c.end());
                if (s >= e) {
                    break;
                }
            }
            if (s < e) {
                add(out, s, e);
            }
        }
        int[] st = new int[out.size()];
        int[] en = new int[out.size()];
        for (int k = 0; k < out.size(); k++) {
            st[k] = out.get(k)[0];
            en[k] = out.get(k)[1];
        }
        return new Availability(st, en);
    }

    private static void add(List<int[]> out, int s, int e) {
        if (!out.isEmpty()) {
            int[] last = out.get(out.size() - 1);
            if (s < last[1]) {
                throw new IllegalArgumentException("calendar intervals overlap or are unsorted at " + s);
            }
            if (s == last[1]) {
                last[1] = e;
                return;
            }
        }
        out.add(new int[] {s, e});
    }

    /** Working minutes in [0, t). */
    public long workedBefore(int t) {
        int k = Arrays.binarySearch(starts, t);
        if (k >= 0) {
            return before[k];
        }
        int ins = -k - 1; // first interval starting after t
        if (ins == 0) {
            return 0;
        }
        int j = ins - 1;
        return before[j] + Math.min(t, ends[j]) - starts[j];
    }

    /** Working minutes in [a, b). */
    public long working(int a, int b) {
        if (b <= a) {
            return 0;
        }
        return workedBefore(b) - workedBefore(a);
    }

    /** True if [a, b) lies inside a single available interval. */
    public boolean contiguous(int a, int b) {
        int k = Arrays.binarySearch(starts, a);
        int j = k >= 0 ? k : -k - 2;
        return j >= 0 && starts[j] <= a && b <= ends[j];
    }

    /** True if minute t is available (t lies inside an interval). */
    public boolean isOpen(int t) {
        int k = Arrays.binarySearch(starts, t);
        int j = k >= 0 ? k : -k - 2;
        return j >= 0 && t < ends[j];
    }

    public int intervals() {
        return starts.length;
    }

    public int start(int k) {
        return starts[k];
    }

    public int end(int k) {
        return ends[k];
    }

    public long total() {
        return before[starts.length];
    }

    public int shortestInterval() {
        int min = Integer.MAX_VALUE;
        for (int k = 0; k < starts.length; k++) {
            min = Math.min(min, ends[k] - starts[k]);
        }
        return min;
    }
}
