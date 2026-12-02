package shopfloor.testing;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * A tiny test runner so the build needs nothing beyond the JDK. Finds every
 * class under shopfloor.tests in the given class directory, runs each public
 * method marked {@link Test} on a fresh instance, and exits non-zero on any
 * failure. Pass a substring as the second argument to run matching tests only.
 */
public final class TestRunner {
    private TestRunner() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : "build/test-classes");
        String filter = args.length > 1 ? args[1] : "";
        List<String> classes = findClasses(root.resolve("shopfloor/tests"));
        int run = 0;
        int failed = 0;
        long t0 = System.nanoTime();
        for (String cn : classes) {
            Class<?> c = Class.forName(cn);
            Method[] ms = c.getDeclaredMethods();
            Arrays.sort(ms, Comparator.comparing(Method::getName));
            for (Method m : ms) {
                if (!m.isAnnotationPresent(Test.class) || !Modifier.isPublic(m.getModifiers())) {
                    continue;
                }
                String name = c.getSimpleName() + "." + m.getName();
                if (!name.contains(filter)) {
                    continue;
                }
                run++;
                long s = System.nanoTime();
                try {
                    m.invoke(c.getDeclaredConstructor().newInstance());
                    System.out.printf("ok    %-60s %6d ms%n", name, (System.nanoTime() - s) / 1_000_000);
                } catch (InvocationTargetException e) {
                    failed++;
                    System.out.printf("FAIL  %s%n      %s%n", name, e.getCause());
                    StackTraceElement[] st = e.getCause().getStackTrace();
                    for (int k = 0; k < Math.min(4, st.length); k++) {
                        System.out.println("        at " + st[k]);
                    }
                }
            }
        }
        System.out.printf("%d tests, %d failed (%.1f s)%n", run, failed, (System.nanoTime() - t0) / 1e9);
        System.exit(failed == 0 && run > 0 ? 0 : 1);
    }

    private static List<String> findClasses(Path dir) throws IOException {
        List<String> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.sorted().toList()) {
                String f = p.getFileName().toString();
                if (f.endsWith(".class") && !f.contains("$")) {
                    out.add("shopfloor.tests." + f.substring(0, f.length() - ".class".length()));
                }
            }
        }
        return out;
    }
}
