package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import shopfloor.gen.ModelIo;
import shopfloor.gen.PlantGenerator;
import shopfloor.gen.Profile;
import shopfloor.model.Machine;
import shopfloor.model.Operation;
import shopfloor.model.Order;
import shopfloor.model.PlantModel;
import shopfloor.testing.Test;
import shopfloor.util.Json;

public class GeneratorTest {
    /** Pinned digests of the tiny profile at the default seed. Update only on purpose, and say why in the commit. */
    private static final String TINY_OPERATIONS = "6ff71f2cb2ea5a25";
    private static final String TINY_SETUPS = "3691082eefebc6c2";

    private static PlantModel tiny() {
        return new PlantGenerator(Profile.TINY, 1729).generate();
    }

    @Test
    public void hitsExactSizes() {
        PlantModel m = new PlantGenerator(new Profile("t", 3, 60, 7_777, 0, 4, 1), 11).generate();
        eq(3, m.plants(), "plants");
        eq(60, m.machines().size(), "machines");
        eq(7_777, m.operations().size(), "operations");
        eq(4, m.breakdowns().size(), "breakdown scenarios");
    }

    @Test
    public void modelIsInternallyConsistent() {
        PlantModel m = tiny();
        for (Order o : m.orders()) {
            check(o.due() >= o.release(), "due before release in order " + o.id());
            check(o.release() >= 0 && o.release() < m.horizon(), "release inside the horizon");
        }
        for (Operation op : m.operations()) {
            check(op.unitDeci() >= 1, "unit time must be positive");
            for (int e : op.eligible()) {
                Machine mm = m.machines().get(e);
                check(mm.type() == op.type(), "eligible machine of the wrong type");
            }
            check((op.seq() == 0) == (op.material() >= 0), "only first steps consume material");
            if (op.nonInterruptible()) {
                for (Machine mm : m.machines()) {
                    if (mm.type() == op.type() && op.allows(mm.id())) {
                        check(m.procMinutes(op, mm) <= m.availability(mm.id()).shortestInterval(),
                                "non-interruptible step " + op.id() + " cannot fit any shift of machine " + mm.id());
                    }
                }
            }
        }
        long[] demand = new long[m.materials()];
        long[] supply = new long[m.materials()];
        m.operations().stream().filter(op -> op.material() >= 0).forEach(op ->
                demand[op.material()] += (long) m.orders().get(op.order()).qty() * op.materialPerUnit());
        m.arrivals().forEach(a -> supply[a.material()] += a.qty());
        for (int k = 0; k < demand.length; k++) {
            check(supply[k] >= demand[k], "material " + k + " arrives short: " + supply[k] + " < " + demand[k]);
        }
    }

    @Test
    public void sameSeedSameFilesAndRoundTrip() throws Exception {
        Path a = Files.createTempDirectory("sf-gen-a");
        Path b = Files.createTempDirectory("sf-gen-b");
        Map<String, Object> ma = ModelIo.write(tiny(), a, "tiny", 1729);
        Map<String, Object> mb = ModelIo.write(ModelIo.read(a), b, "tiny", 1729);
        eq(ma.get("files"), mb.get("files"), "write -> read -> write gives identical files");
        Map<String, Object> files = Json.obj(ma.get("files"));
        eq(TINY_OPERATIONS, Json.str(Json.obj(files.get("operations.tsv")).get("fnv64")), "pinned operations.tsv");
        eq(TINY_SETUPS, Json.str(Json.obj(files.get("setups.tsv")).get("fnv64")), "pinned setups.tsv");
    }

    @Test
    public void seedDecidesEverything() {
        PlantModel a = tiny();
        PlantModel b = tiny();
        PlantModel c = new PlantGenerator(Profile.TINY, 1730).generate();
        eq(a.orders(), b.orders(), "same seed, same orders");
        check(!a.orders().equals(c.orders()), "different seed, different orders");
    }
}
