package shopfloor.util;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Tab-separated files with a header line. Files ending in .gz are compressed.
 * The writer keeps an FNV digest of every byte it writes so the generator can
 * pin its output without reading it back.
 */
public final class Tsv {
    private Tsv() {
    }

    public static Writer writer(Path p, String... header) throws IOException {
        Files.createDirectories(p.toAbsolutePath().getParent());
        OutputStream out = Files.newOutputStream(p);
        if (p.toString().endsWith(".gz")) {
            out = new GZIPOutputStream(out, 1 << 16);
        }
        Writer w = new Writer(new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), 1 << 16));
        w.row((Object[]) header);
        return w;
    }

    public static Reader reader(Path p) throws IOException {
        InputStream in = Files.newInputStream(p);
        if (p.toString().endsWith(".gz")) {
            in = new GZIPInputStream(in, 1 << 16);
        }
        return new Reader(p, new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16));
    }

    public static final class Writer implements Closeable {
        private final BufferedWriter out;
        private final Fnv digest = new Fnv();
        private final StringBuilder line = new StringBuilder(128);
        private long rows = -1;

        private Writer(BufferedWriter out) {
            this.out = out;
        }

        public void row(Object... cells) throws IOException {
            line.setLength(0);
            for (int k = 0; k < cells.length; k++) {
                if (k > 0) {
                    line.append('\t');
                }
                line.append(cells[k]);
            }
            line.append('\n');
            String s = line.toString();
            digest.update(s);
            out.write(s);
            rows++;
        }

        /** Data rows written, not counting the header. */
        public long rows() {
            return rows;
        }

        public String digest() {
            return digest.hex();
        }

        @Override
        public void close() throws IOException {
            out.close();
        }
    }

    public static final class Reader implements Closeable {
        private final Path path;
        private final BufferedReader in;
        private final String[] header;
        private long lineNo = 1;

        private Reader(Path path, BufferedReader in) throws IOException {
            this.path = path;
            this.in = in;
            String h = in.readLine();
            if (h == null) {
                throw new IOException(path + ": empty file");
            }
            this.header = h.split("\t", -1);
        }

        public String[] header() {
            return header.clone();
        }

        /** Next row split into cells, or null at end of file. */
        public String[] next() throws IOException {
            String l = in.readLine();
            if (l == null) {
                return null;
            }
            lineNo++;
            String[] cells = l.split("\t", -1);
            if (cells.length != header.length) {
                throw new IOException(path + ":" + lineNo + ": expected " + header.length
                        + " cells, got " + cells.length);
            }
            return cells;
        }

        public long line() {
            return lineNo;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
