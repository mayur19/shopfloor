package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import shopfloor.api.Server;
import shopfloor.gen.DataSet;
import shopfloor.gen.ModelIo;
import shopfloor.gen.PlantGenerator;
import shopfloor.gen.PlantedGenerator;
import shopfloor.gen.Profile;
import shopfloor.testing.Test;

public class ServerTest {
    @Test
    public void apiAnswersAndNamesMissingWork() throws Exception {
        Path root = Files.createTempDirectory("sf-server");
        DataSet ds = new DataSet(root);
        ModelIo.write(new PlantGenerator(Profile.TINY, 3).generate(), ds.model(), "tiny", 3);
        ds.writePlanted(0, new PlantedGenerator(4).generate(1, 5, 200), "tiny", 4);
        Path web = Files.createTempDirectory("sf-web");
        Files.writeString(web.resolve("index.html"), "<!doctype html><title>t</title>");
        Server s = new Server(ds, web, 0);
        s.start();
        try {
            HttpClient c = HttpClient.newHttpClient();
            String base = "http://127.0.0.1:" + s.port();
            HttpResponse<String> r = get(c, base + "/api/summary");
            eq(200, r.statusCode(), "summary status");
            check(r.body().contains("\"operations\": 2000"), "summary body: " + r.body());
            r = get(c, base + "/api/planted/00?rows=5");
            eq(200, r.statusCode(), "planted status");
            check(r.body().contains("\"makespan\""), "planted body");
            r = get(c, base + "/api/schedule");
            eq(501, r.statusCode(), "schedule is not built yet");
            check(r.body().contains("SF-701"), "names its task: " + r.body());
            eq(400, get(c, base + "/api/planted/../../etc").statusCode(), "bad instance name");
            eq(404, get(c, base + "/../../etc/passwd").statusCode(), "no escaping the web root");
            eq(200, get(c, base + "/").statusCode(), "index served");
        } finally {
            s.stop();
        }
    }

    private static HttpResponse<String> get(HttpClient c, String url) throws Exception {
        return c.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
