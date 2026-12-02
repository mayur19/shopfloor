package shopfloor.schedule;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What the validator found. Counts cover every violation; the list keeps
 * only the first {@link #KEPT} so a badly broken schedule does not eat memory.
 */
public record Report(Map<Violation.Code, Long> counts, List<Violation> violations, Kpis kpis) {
    public static final int KEPT = 1_000;

    public Report {
        EnumMap<Violation.Code, Long> copy = new EnumMap<>(Violation.Code.class);
        copy.putAll(counts);
        counts = Collections.unmodifiableMap(copy);
        violations = List.copyOf(violations);
    }

    public boolean valid() {
        return counts.values().stream().allMatch(c -> c == 0);
    }

    public long total() {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    public long count(Violation.Code c) {
        return counts.getOrDefault(c, 0L);
    }
}
