package shopfloor.util;

import java.nio.charset.StandardCharsets;

/** 64-bit FNV-1a, used for file digests that are pinned in tests. */
public final class Fnv {
    private static final long OFFSET = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;
    private long h = OFFSET;

    public Fnv update(byte[] b, int off, int len) {
        long x = h;
        for (int i = off; i < off + len; i++) {
            x ^= (b[i] & 0xff);
            x *= PRIME;
        }
        h = x;
        return this;
    }

    public Fnv update(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        return update(b, 0, b.length);
    }

    public long value() {
        return h;
    }

    public String hex() {
        return String.format("%016x", h);
    }

    /**
     * Order-independent accumulator: the sum of mixed values. Lets the
     * generator digest millions of facts in whatever order it finalises them
     * while the store recomputes the same value in id order.
     */
    public static long term(long a, long b) {
        return Rng.mix(a * 0x9E3779B97F4A7C15L ^ Rng.mix(b + 0x632BE59BD9B4E019L));
    }
}
