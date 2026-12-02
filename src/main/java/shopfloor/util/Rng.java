package shopfloor.util;

/**
 * SplitMix64. Small, fast and fully specified, so every generated plant and
 * history is reproducible from its seed on any JVM. Do not swap this for
 * java.util.Random: the pinned digests in the tests depend on the exact stream.
 */
public final class Rng {
    private long state;

    public Rng(long seed) {
        this.state = seed;
    }

    /** A child stream that depends only on the seed and the labels. */
    public static Rng derive(long seed, long... labels) {
        long s = mix(seed ^ 0x5DEECE66DL);
        for (long l : labels) {
            s = mix(s ^ (l * 0x9E3779B97F4A7C15L));
        }
        return new Rng(s);
    }

    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public long nextLong() {
        state += 0x9E3779B97F4A7C15L;
        return mix(state);
    }

    /** Uniform in [0, bound). */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive: " + bound);
        }
        return (int) Long.remainderUnsigned(nextLong(), bound);
    }

    /** Uniform in [lo, hi], both inclusive. */
    public int range(int lo, int hi) {
        return lo + nextInt(hi - lo + 1);
    }

    /** Uniform in [lo, hi], both inclusive. */
    public long rangeLong(long lo, long hi) {
        return lo + Long.remainderUnsigned(nextLong(), hi - lo + 1);
    }

    /** True with probability p. */
    public boolean chance(double p) {
        return nextDouble() < p;
    }

    public double nextDouble() {
        return (nextLong() >>> 11) * 0x1.0p-53;
    }

    /** Log-uniform integer in [lo, hi]; good for order sizes and durations. */
    public int logRange(int lo, int hi) {
        double a = Math.log(lo);
        double b = Math.log(hi + 1.0);
        int v = (int) Math.floor(Math.exp(a + nextDouble() * (b - a)));
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * Index in [0, n) where low indexes are picked much more often (weight of
     * index i is 1/(i+1)^s). Used for product popularity so that families repeat.
     */
    public int skewed(int n, double s) {
        double u = nextDouble();
        double total = 0;
        for (int i = 0; i < n; i++) {
            total += 1.0 / Math.pow(i + 1, s);
        }
        double acc = 0;
        double target = u * total;
        for (int i = 0; i < n; i++) {
            acc += 1.0 / Math.pow(i + 1, s);
            if (acc >= target) {
                return i;
            }
        }
        return n - 1;
    }
}
