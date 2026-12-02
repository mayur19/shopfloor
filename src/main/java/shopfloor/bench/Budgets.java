package shopfloor.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import shopfloor.util.Json;

/** The numeric targets in bench/budgets.json. */
public final class Budgets {

    /** One budget. A measurement meets it when it is at or below {@code limit}. */
    public record Budget(String id, String title, double limit, String unit, String scale, String task, String how) {
    }

    private Budgets() {
    }

    public static List<Budget> load(Path p) throws IOException {
        Map<String, Object> root = Json.obj(Json.parse(Files.readString(p)));
        List<Budget> out = new ArrayList<>();
        for (Object o : Json.arr(root.get("budgets"))) {
            Map<String, Object> b = Json.obj(o);
            out.add(new Budget(Json.str(b.get("id")), Json.str(b.get("title")), Json.dbl(b.get("limit")),
                    Json.str(b.get("unit")), Json.str(b.get("scale")), Json.str(b.get("task")),
                    Json.str(b.get("how"))));
        }
        return out;
    }
}
