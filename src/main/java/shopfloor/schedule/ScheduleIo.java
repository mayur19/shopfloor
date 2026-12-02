package shopfloor.schedule;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import shopfloor.util.Tsv;

/** Schedules on disk: one TSV row per assignment. */
public final class ScheduleIo {
    private ScheduleIo() {
    }

    public static void write(Schedule s, Path p) throws IOException {
        try (Tsv.Writer w = Tsv.writer(p, "op", "machine", "setup_start", "start", "end")) {
            for (Assignment a : s.assignments()) {
                w.row(a.op(), a.machine(), a.setupStart(), a.start(), a.end());
            }
        }
    }

    public static Schedule read(Path p) throws IOException {
        List<Assignment> out = new ArrayList<>();
        try (Tsv.Reader r = Tsv.reader(p)) {
            for (String[] c = r.next(); c != null; c = r.next()) {
                out.add(new Assignment(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]),
                        Integer.parseInt(c[3]), Integer.parseInt(c[4])));
            }
        }
        return new Schedule(out);
    }
}
