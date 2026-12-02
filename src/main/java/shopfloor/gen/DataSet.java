package shopfloor.gen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import shopfloor.model.PlantModel;
import shopfloor.schedule.Schedule;
import shopfloor.schedule.ScheduleIo;
import shopfloor.util.Json;

/**
 * Directory layout of one generated data set:
 * <pre>
 *   data/&lt;profile&gt;/model/          the plant model (manifest.json + TSV files)
 *   data/&lt;profile&gt;/planted/NN/     planted instances: model files, planted.tsv, planted.json
 *   data/&lt;profile&gt;/history/        movements.tsv.gz and answers.json
 *   data/&lt;profile&gt;/store/          where the history store keeps its files
 * </pre>
 */
public final class DataSet {
    private final Path root;

    public DataSet(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    public Path model() {
        return root.resolve("model");
    }

    public Path planted() {
        return root.resolve("planted");
    }

    public Path history() {
        return root.resolve("history");
    }

    public Path store() {
        return root.resolve("store");
    }

    public String profile() throws IOException {
        Map<String, Object> m = Json.obj(Json.parse(Files.readString(model().resolve("manifest.json"))));
        return Json.str(m.get("profile"));
    }

    /** Sizes of the planted instances for a profile: the last one is as large as the profile itself. */
    public static List<int[]> plantedSizes(Profile p) {
        List<int[]> out = new ArrayList<>();
        int n = p.plantedInstances();
        double perMachine = (double) p.operations() / p.machines();
        for (int i = 0; i < n; i++) {
            double f = n == 1 ? 1.0 : (double) i / (n - 1);
            int machines = (int) Math.round(Math.min(p.machines(), 5 * Math.pow(p.machines() / 5.0, f)));
            machines = Math.max(2, machines);
            int ops = i == n - 1 ? p.operations() : (int) Math.round(machines * perMachine);
            int plants = Math.max(1, Math.min(p.plants(), (int) Math.round(machines / 125.0)));
            out.add(new int[] {plants, machines, ops});
        }
        return out;
    }

    public void writePlanted(int index, PlantedGenerator.Planted pl, String profile, long seed) throws IOException {
        Path dir = planted().resolve(String.format("%02d", index));
        ModelIo.write(pl.model(), dir, profile + "-planted", seed);
        ScheduleIo.write(pl.schedule(), dir.resolve("planted.tsv"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("makespan", pl.makespan());
        m.put("machines", (long) pl.model().machines().size());
        m.put("operations", (long) pl.model().operations().size());
        Files.writeString(dir.resolve("planted.json"), Json.write(m));
    }

    public List<Path> plantedDirs() throws IOException {
        if (!Files.isDirectory(planted())) {
            return List.of();
        }
        try (var s = Files.list(planted())) {
            return s.filter(Files::isDirectory).sorted().toList();
        }
    }

    public static long plantedMakespan(Path dir) throws IOException {
        return Json.num(Json.obj(Json.parse(Files.readString(dir.resolve("planted.json")))).get("makespan"));
    }

    public static PlantModel readModel(Path dir) throws IOException {
        return ModelIo.read(dir);
    }

    public static Schedule readPlanted(Path dir) throws IOException {
        return ScheduleIo.read(dir.resolve("planted.tsv"));
    }
}
