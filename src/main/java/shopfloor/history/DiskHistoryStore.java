package shopfloor.history;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import shopfloor.util.NotImplemented;

/**
 * Placeholder for the on-disk history store. Only directory handling exists;
 * every query names the task that will implement it.
 */
final class DiskHistoryStore implements HistoryStore {
    private final Path dir;

    private DiskHistoryStore(Path dir) {
        this.dir = dir;
    }

    static DiskHistoryStore open(Path dir) throws IOException {
        Files.createDirectories(dir);
        return new DiskHistoryStore(dir);
    }

    @Override
    public void ingest(Path movements) {
        throw new NotImplemented("SF-501", "movement ingest into " + dir);
    }

    @Override
    public int[] rawOf(int batch) {
        throw new NotImplemented("SF-601", "backward trace");
    }

    @Override
    public long unitsFrom(int batch) {
        throw new NotImplemented("SF-602", "forward trace");
    }

    @Override
    public long onHandAsOf(int batch, int time) {
        throw new NotImplemented("SF-603", "as-of on-hand query");
    }

    @Override
    public Answers.Balance balance() {
        throw new NotImplemented("SF-604", "batch balance report");
    }

    @Override
    public Map<String, String> traceAll() {
        throw new NotImplemented("SF-605", "whole-population trace");
    }

    @Override
    public void close() {
        // nothing is held open yet
    }
}
