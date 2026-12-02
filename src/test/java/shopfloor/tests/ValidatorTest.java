package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import shopfloor.gen.PlantedGenerator;
import shopfloor.schedule.Assignment;
import shopfloor.schedule.Fixtures;
import shopfloor.schedule.Report;
import shopfloor.schedule.Schedule;
import shopfloor.schedule.Validator;
import shopfloor.schedule.Violation;
import shopfloor.testing.Test;

public class ValidatorTest {
    @Test
    public void everyHandWorkedFixturePasses() throws Exception {
        List<Fixtures.Outcome> res = Fixtures.runAll(Path.of("tests/fixtures/validator"));
        check(res.size() >= 20, "expected at least 20 fixtures, found " + res.size());
        for (Fixtures.Outcome o : res) {
            check(o.passed(), o.name() + ": " + o.why());
        }
    }

    @Test
    public void plantedSchedulesAreValid() {
        for (int[] size : new int[][] {{1, 5, 300}, {1, 40, 4_000}, {3, 400, 40_000}}) {
            PlantedGenerator.Planted p = new PlantedGenerator(99 + size[1]).generate(size[0], size[1], size[2]);
            Report r = new Validator(p.model()).validate(p.schedule());
            check(r.valid(), "planted schedule must be valid: " + r.violations());
            eq(p.makespan(), r.kpis().makespan(), "makespan");
            eq(0L, r.kpis().weightedTardiness(), "planted orders are due when they finish");
            eq(size[2], p.model().operations().size(), "exact operation count");
        }
    }

    @Test
    public void shiftingOneOperationIsCaught() {
        PlantedGenerator.Planted p = new PlantedGenerator(5).generate(1, 8, 800);
        List<Assignment> as = new ArrayList<>(p.schedule().assignments());
        Assignment a = as.get(as.size() / 2);
        as.set(as.size() / 2, new Assignment(a.op(), a.machine(), a.setupStart() + 1, a.start() + 1, a.end() + 1));
        Report r = new Validator(p.model()).validate(new Schedule(as));
        check(!r.valid(), "a one-minute shift on a packed machine must be caught");
        check(r.count(Violation.Code.DOUBLE_BOOKED) + r.count(Violation.Code.PRECEDENCE) > 0,
                "expected a double booking or precedence violation, got " + r.counts());
    }

    @Test
    public void reportKeepsAtMostAThousandViolations() {
        PlantedGenerator.Planted p = new PlantedGenerator(6).generate(1, 10, 3_000);
        Report r = new Validator(p.model()).validate(new Schedule(List.of()));
        eq(3_000L, r.count(Violation.Code.MISSING), "every operation missing");
        eq(Report.KEPT, r.violations().size(), "kept list is capped");
    }
}
