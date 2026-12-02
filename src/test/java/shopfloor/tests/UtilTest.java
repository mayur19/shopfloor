package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;
import static shopfloor.testing.Assert.throwsA;

import java.util.List;
import java.util.Map;

import shopfloor.testing.Test;
import shopfloor.util.Fnv;
import shopfloor.util.Json;
import shopfloor.util.NotImplemented;
import shopfloor.util.Rng;

public class UtilTest {
    @Test
    public void rngIsDeterministicAndInRange() {
        Rng a = new Rng(42);
        Rng b = new Rng(42);
        for (int i = 0; i < 1000; i++) {
            int x = a.range(3, 9);
            eq(x, b.range(3, 9), "same seed, same stream");
            check(x >= 3 && x <= 9, "range out of bounds: " + x);
        }
        // Pinned: changing the generator silently would change every data set.
        eq(-7995527694508729151L, new Rng(1).nextLong(), "first SplitMix64 output for seed 1");
    }

    @Test
    public void derivedStreamsDependOnLabels() {
        check(Rng.derive(7, 1).nextLong() != Rng.derive(7, 2).nextLong(), "labels must change the stream");
        eq(Rng.derive(7, 1, 2).nextLong(), Rng.derive(7, 1, 2).nextLong(), "derive is pure");
    }

    @Test
    public void logRangeStaysInBounds() {
        Rng r = new Rng(3);
        for (int i = 0; i < 10_000; i++) {
            int v = r.logRange(1, 400);
            check(v >= 1 && v <= 400, "logRange out of bounds: " + v);
        }
    }

    @Test
    public void jsonRoundTrip() {
        String text = "{\"a\": [1, 2.5, \"x\\n\"], \"b\": {\"c\": true, \"d\": null}}";
        Map<String, Object> m = Json.obj(Json.parse(text));
        eq(1L, Json.arr(m.get("a")).get(0), "integer");
        eq(2.5, Json.arr(m.get("a")).get(1), "double");
        eq("x\n", Json.arr(m.get("a")).get(2), "escaped string");
        eq(m, Json.parse(Json.write(m)), "write then parse");
    }

    @Test
    public void jsonRejectsGarbage() {
        String msg = throwsA(IllegalArgumentException.class, () -> Json.parse("{\"a\": 1,}")).getMessage();
        check(msg.contains("1:"), "error should carry a position: " + msg);
        throwsA(IllegalArgumentException.class, () -> Json.parse("{\"a\": 1, \"a\": 2}"));
        throwsA(IllegalArgumentException.class, () -> Json.parse("[1] x"));
    }

    @Test
    public void fnvMatchesKnownVector() {
        eq("af63dc4c8601ec8c", new Fnv().update("a").hex(), "FNV-1a 64 of 'a'");
        eq(Fnv.term(1, 2) + Fnv.term(3, 4), Fnv.term(3, 4) + Fnv.term(1, 2), "terms commute");
    }

    @Test
    public void notImplementedCarriesTask() {
        RuntimeException e = new RuntimeException(new NotImplemented("SF-301", "x"));
        eq("SF-301", NotImplemented.taskOf(e), "task found through causes");
        eq(null, NotImplemented.taskOf(new RuntimeException()), "no task");
        eq(List.of(), List.of(), "sanity");
    }
}
