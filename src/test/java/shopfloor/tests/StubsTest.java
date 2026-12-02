package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;
import static shopfloor.testing.Assert.throwsA;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import shopfloor.gen.PlantGenerator;
import shopfloor.gen.Profile;
import shopfloor.model.PlantModel;
import shopfloor.schedule.FiniteCapacityScheduler;
import shopfloor.schedule.Rescheduler;
import shopfloor.schedule.Schedule;
import shopfloor.testing.Test;
import shopfloor.util.NotImplemented;

public class StubsTest {
    @Test
    public void stubsNameTheirTasks() {
        PlantModel m = new PlantGenerator(Profile.TINY, 1).generate();
        eq("SF-301", throwsA(NotImplemented.class, () -> new FiniteCapacityScheduler().schedule(m)).task(),
                "scheduler");
        eq("SF-401", throwsA(NotImplemented.class,
                () -> new Rescheduler(m).repair(new Schedule(java.util.List.of()), m.breakdowns().get(0))).task(),
                "rescheduler");
    }

    @Test
    public void everyTaskIdInTheCodeExistsInTasksMd() throws Exception {
        String tasks = Files.readString(Path.of("docs/TASKS.md"));
        Pattern id = Pattern.compile("SF-\\d{3}");
        TreeSet<String> missing = new TreeSet<>();
        try (Stream<Path> files = Stream.concat(Files.walk(Path.of("src")), Files.walk(Path.of("web/src")))) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                Matcher mt = id.matcher(Files.readString(p));
                while (mt.find()) {
                    if (!tasks.contains("### " + mt.group() + " ")) {
                        missing.add(mt.group() + " (" + p.getFileName() + ")");
                    }
                }
            }
        }
        check(missing.isEmpty(), "task ids used in code but not defined in docs/TASKS.md: " + missing);
    }
}
