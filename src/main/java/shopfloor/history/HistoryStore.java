package shopfloor.history;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * The material history: 50 million movements on disk, indexed for genealogy
 * and as-of stock queries, surviving restarts. docs/SPEC.md section 7 defines
 * every query; docs/TASKS.md milestones M5 and M6 plan the implementation.
 */
public interface HistoryStore extends AutoCloseable {

    /** Opens (creating if needed) the store in {@code dir}. */
    static HistoryStore open(Path dir) throws IOException {
        return DiskHistoryStore.open(dir);
    }

    /** Appends every row of a movements file. Rows arrive in posting order. */
    void ingest(Path movements) throws IOException;

    /** Raw batches a batch was made from, sorted ascending. Reversed movements do not count. */
    int[] rawOf(int batch) throws IOException;

    /** Number of finished units made, directly or indirectly, from {@code batch}. */
    long unitsFrom(int batch) throws IOException;

    /** On-hand of {@code batch} counting movements with effective time at or before {@code time}. */
    long onHandAsOf(int batch, int time) throws IOException;

    /** Final on-hand of every batch, summarised the same way as {@link Answers.Balance}. */
    Answers.Balance balance() throws IOException;

    /** Trace every finished unit: returns {"units", "pairs"} counts and the digest as hex under "digest". */
    Map<String, String> traceAll() throws IOException;

    @Override
    void close() throws IOException;
}
