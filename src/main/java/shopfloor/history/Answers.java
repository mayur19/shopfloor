package shopfloor.history;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import shopfloor.util.Json;

/**
 * Ground truth for one generated history. The history store must reproduce
 * every figure here from movements.tsv.gz alone. See docs/SPEC.md section 7.
 *
 * @param backward   sampled finished units with the exact set of raw batches they came from
 * @param forward    sampled raw batches with the number of finished units made from them
 * @param asOf       on-hand of sampled batches at effective times
 * @param tracePairs sum over every finished unit of the size of its raw set
 * @param traceDigest order-independent digest of every (unit, raw batch) pair
 */
public record Answers(long seed, long movements, long trees, long rawBatches, long batches, long orders, long units,
                      String fileDigest, List<Backward> backward, List<long[]> forward, List<AsOf> asOf,
                      Balance balance, long tracePairs, String traceDigest) {

    public record Backward(int unit, int[] raw) {
    }

    public record AsOf(int batch, int time, long onHand) {
    }

    /** Final on-hand of every batch, summarised. */
    public record Balance(String digest, long onHandTotal, long nonZeroBatches, Map<Integer, Long> perMaterial) {
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", "shopfloor-history-answers/1");
        m.put("seed", seed);
        m.put("movements", movements);
        m.put("trees", trees);
        m.put("rawBatches", rawBatches);
        m.put("batches", batches);
        m.put("orders", orders);
        m.put("units", units);
        m.put("fileDigest", fileDigest);
        m.put("tracePairs", tracePairs);
        m.put("traceDigest", traceDigest);
        Map<String, Object> bal = new LinkedHashMap<>();
        bal.put("digest", balance.digest());
        bal.put("onHandTotal", balance.onHandTotal());
        bal.put("nonZeroBatches", balance.nonZeroBatches());
        Map<String, Object> pm = new LinkedHashMap<>();
        balance.perMaterial().forEach((k, v) -> pm.put(String.valueOf(k), v));
        bal.put("perMaterial", pm);
        m.put("balance", bal);
        List<Object> bw = new ArrayList<>();
        for (Backward b : backward) {
            long[] raw = new long[b.raw().length];
            for (int i = 0; i < raw.length; i++) {
                raw[i] = b.raw()[i];
            }
            bw.add(List.of((long) b.unit(), raw));
        }
        m.put("backward", bw);
        List<Object> fw = new ArrayList<>(forward);
        m.put("forward", fw);
        List<Object> ao = new ArrayList<>();
        for (AsOf a : asOf) {
            ao.add(new long[] {a.batch(), a.time(), a.onHand()});
        }
        m.put("asOf", ao);
        return Json.write(m);
    }

    public static Answers read(Path p) throws IOException {
        Map<String, Object> m = Json.obj(Json.parse(Files.readString(p)));
        Map<String, Object> bal = Json.obj(m.get("balance"));
        Map<Integer, Long> pm = new TreeMap<>();
        Json.obj(bal.get("perMaterial")).forEach((k, v) -> pm.put(Integer.parseInt(k), Json.num(v)));
        List<Backward> bw = new ArrayList<>();
        for (Object o : Json.arr(m.get("backward"))) {
            List<Object> pair = Json.arr(o);
            List<Object> raw = Json.arr(pair.get(1));
            int[] r = new int[raw.size()];
            for (int i = 0; i < r.length; i++) {
                r[i] = (int) Json.num(raw.get(i));
            }
            bw.add(new Backward((int) Json.num(pair.get(0)), r));
        }
        List<long[]> fw = new ArrayList<>();
        for (Object o : Json.arr(m.get("forward"))) {
            List<Object> pair = Json.arr(o);
            fw.add(new long[] {Json.num(pair.get(0)), Json.num(pair.get(1))});
        }
        List<AsOf> ao = new ArrayList<>();
        for (Object o : Json.arr(m.get("asOf"))) {
            List<Object> t = Json.arr(o);
            ao.add(new AsOf((int) Json.num(t.get(0)), (int) Json.num(t.get(1)), Json.num(t.get(2))));
        }
        return new Answers(Json.num(m.get("seed")), Json.num(m.get("movements")), Json.num(m.get("trees")),
                Json.num(m.get("rawBatches")), Json.num(m.get("batches")), Json.num(m.get("orders")),
                Json.num(m.get("units")), Json.str(m.get("fileDigest")), bw, fw, ao,
                new Balance(Json.str(bal.get("digest")), Json.num(bal.get("onHandTotal")),
                        Json.num(bal.get("nonZeroBatches")), pm),
                Json.num(m.get("tracePairs")), Json.str(m.get("traceDigest")));
    }
}
