package shopfloor.api;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import shopfloor.gen.DataSet;
import shopfloor.model.Breakdown;
import shopfloor.model.Machine;
import shopfloor.model.PlantModel;
import shopfloor.schedule.Assignment;
import shopfloor.schedule.Schedule;
import shopfloor.util.Json;
import shopfloor.util.NotImplemented;

/**
 * The HTTP API behind the web UI, on the JDK's built-in server, bound to
 * 127.0.0.1. docs/SPEC.md section 9 lists the endpoints; most of them answer
 * 501 with the task that will implement them.
 */
public final class Server {
    private static final int MAX_BODY = 1 << 20;

    private final DataSet data;
    private final Path web;
    private final HttpServer http;
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final Map<String, Object[]> plantedCache = new ConcurrentHashMap<>();
    private volatile PlantModel model;

    public Server(DataSet data, Path web, int port) throws IOException {
        this.data = data;
        this.web = web.toAbsolutePath().normalize();
        this.http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        http.setExecutor(Executors.newFixedThreadPool(4));
        http.createContext("/api/", this::api);
        http.createContext("/", this::file);
    }

    public void start() {
        http.start();
    }

    public int port() {
        return http.getAddress().getPort();
    }

    public void stop() {
        http.stop(0);
        stopped.countDown();
    }

    public int awaitStop() throws IOException {
        try {
            stopped.await();
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    private PlantModel model() throws IOException {
        PlantModel m = model;
        if (m == null) {
            synchronized (this) {
                if (model == null) {
                    model = DataSet.readModel(data.model());
                }
                m = model;
            }
        }
        return m;
    }

    private void api(HttpExchange ex) {
        try {
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            if (ex.getRequestBody().readNBytes(MAX_BODY + 1).length > MAX_BODY) {
                send(ex, 413, error("TOO_LARGE", "request body over 1 MiB"));
                return;
            }
            Map<String, String> q = query(ex.getRequestURI());
            if (method.equals("GET") && path.equals("/api/summary")) {
                send(ex, 200, summary());
            } else if (method.equals("GET") && path.equals("/api/machines")) {
                send(ex, 200, machines(intParam(q, "plant", 0)));
            } else if (method.equals("GET") && path.equals("/api/breakdowns")) {
                send(ex, 200, breakdowns());
            } else if (method.equals("GET") && path.startsWith("/api/planted/")) {
                send(ex, 200, planted(path.substring("/api/planted/".length()), q));
            } else if (method.equals("GET") && path.equals("/api/schedule")) {
                throw new NotImplemented("SF-701", "schedule window API");
            } else if (method.equals("POST") && path.startsWith("/api/breakdowns/")) {
                throw new NotImplemented("SF-702", "breakdown replay API");
            } else if (method.equals("GET") && path.startsWith("/api/trace/")) {
                throw new NotImplemented("SF-703", "batch trace API");
            } else {
                send(ex, 404, error("NOT_FOUND", "no such endpoint"));
            }
        } catch (NotImplemented e) {
            sendQuiet(ex, 501, error("NOT_IMPLEMENTED", e.getMessage()));
        } catch (IllegalArgumentException e) {
            sendQuiet(ex, 400, error("BAD_REQUEST", e.getMessage()));
        } catch (IOException | RuntimeException e) {
            System.err.println("api error on " + ex.getRequestURI() + ": " + e);
            sendQuiet(ex, 500, error("INTERNAL", "internal error, see server log"));
        } finally {
            ex.close();
        }
    }

    private Map<String, Object> summary() throws IOException {
        PlantModel m = model();
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("profile", data.profile());
        s.put("plants", (long) m.plants());
        s.put("machines", (long) m.machines().size());
        s.put("orders", (long) m.orders().size());
        s.put("operations", (long) m.operations().size());
        s.put("horizon", (long) m.horizon());
        Path bars = data.root().resolve("bars.json");
        s.put("bars", Files.exists(bars) ? Json.parse(Files.readString(bars)) : null);
        List<Object> planted = new ArrayList<>();
        for (Path d : data.plantedDirs()) {
            planted.add(d.getFileName().toString());
        }
        s.put("planted", planted);
        return s;
    }

    private List<Object> machines(int plant) throws IOException {
        List<Object> out = new ArrayList<>();
        for (Machine mm : model().machines()) {
            if (mm.plant() == plant) {
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("id", (long) mm.id());
                o.put("type", (long) mm.type());
                o.put("speed", (long) mm.speedPermille());
                out.add(o);
            }
        }
        return out;
    }

    private List<Object> breakdowns() throws IOException {
        List<Object> out = new ArrayList<>();
        for (Breakdown b : model().breakdowns()) {
            out.add(List.of((long) b.scenario(), (long) b.machine(), (long) b.start(), (long) b.duration()));
        }
        return out;
    }

    /** Planted schedule rows for the first {@code rows} machines in [from, to). Lets the Gantt show real data today. */
    private Map<String, Object> planted(String instance, Map<String, String> q) throws IOException {
        if (!instance.matches("\\d{2}")) {
            throw new IllegalArgumentException("instance must be two digits");
        }
        Path dir = data.planted().resolve(instance);
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("no planted instance " + instance);
        }
        Object[] cached = plantedCache.computeIfAbsent(instance, k -> {
            try {
                return new Object[] {DataSet.readModel(dir), DataSet.readPlanted(dir), DataSet.plantedMakespan(dir)};
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        PlantModel m = (PlantModel) cached[0];
        Schedule s = (Schedule) cached[1];
        int from = intParam(q, "from", 0);
        int to = intParam(q, "to", m.horizon());
        int rows = Math.min(500, intParam(q, "rows", 60));
        List<Object> out = new ArrayList<>();
        for (Assignment a : s.assignments()) {
            if (a.machine() < rows && a.end() > from && a.setupStart() < to) {
                int family = m.operations().get(a.op()).family();
                out.add(new long[] {a.op(), a.machine(), a.setupStart(), a.start(), a.end(), family,
                    m.operations().get(a.op()).order()});
            }
        }
        Map<String, Object> r = new HashMap<>();
        r.put("machines", (long) Math.min(rows, m.machines().size()));
        r.put("makespan", cached[2]);
        r.put("rows", out);
        return r;
    }

    private static int intParam(Map<String, String> q, String key, int def) {
        String v = q.get(key);
        if (v == null) {
            return def;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be an integer");
        }
    }

    private static Map<String, String> query(URI u) {
        Map<String, String> q = new HashMap<>();
        String raw = u.getRawQuery();
        if (raw == null) {
            return q;
        }
        for (String part : raw.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                q.put(java.net.URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8),
                        java.net.URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        return q;
    }

    private static Map<String, Object> error(String code, String message) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("code", code);
        e.put("message", message);
        return Map.of("error", e);
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        byte[] b = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream o = ex.getResponseBody()) {
            o.write(b);
        }
    }

    private static void sendQuiet(HttpExchange ex, int status, Object body) {
        try {
            send(ex, status, body);
        } catch (IOException ignored) {
            // the client went away; nothing useful to do
        }
    }

    private void file(HttpExchange ex) throws IOException {
        try (ex) {
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) {
                p = "/index.html";
            }
            Path f = web.resolve(p.substring(1)).normalize();
            if (!f.startsWith(web) || !Files.isRegularFile(f)) {
                ex.sendResponseHeaders(404, -1);
                return;
            }
            ex.getResponseHeaders().set("Content-Type", contentType(f.toString()));
            ex.sendResponseHeaders(200, Files.size(f));
            try (InputStream in = Files.newInputStream(f); OutputStream o = ex.getResponseBody()) {
                in.transferTo(o);
            }
        }
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (name.endsWith(".js")) {
            return "text/javascript";
        }
        if (name.endsWith(".css")) {
            return "text/css";
        }
        return "application/octet-stream";
    }
}
