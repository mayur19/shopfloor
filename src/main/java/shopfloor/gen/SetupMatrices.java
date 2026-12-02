package shopfloor.gen;

import shopfloor.util.Rng;

/**
 * Sequence-dependent setup matrices. Families sit on a light-to-dark scale:
 * moving up is cheap, moving back down needs cleaning, and some pairs are
 * deliberately worse than going through a third family (triangle violations),
 * so "always pick the nearest family" is not safe.
 */
public final class SetupMatrices {
    public static final int MAX_SETUP = 240;

    private SetupMatrices() {
    }

    public static int[] generate(int f, Rng r) {
        int[] m = new int[f * f];
        int step = r.range(4, 9);
        for (int i = 0; i < f; i++) {
            for (int j = 0; j < f; j++) {
                int v;
                if (i == j) {
                    v = r.range(0, 8);
                } else {
                    v = 10 + Math.abs(i - j) * step + (j < i ? r.range(10, 40) : 0) + r.range(0, 10);
                }
                m[i * f + j] = Math.min(MAX_SETUP, v);
            }
        }
        if (f >= 3 && r.chance(0.3)) {
            int spikes = r.range(1, f);
            for (int k = 0; k < spikes; k++) {
                int i = r.nextInt(f);
                int j = r.nextInt(f);
                if (i != j) {
                    m[i * f + j] = r.range(200, MAX_SETUP);
                }
            }
        }
        return m;
    }
}
