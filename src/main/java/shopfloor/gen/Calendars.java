package shopfloor.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import shopfloor.model.Interval;

/**
 * Shift patterns. Minute 0 is Monday 00:00 of week one. Shift handovers leave
 * 15-minute gaps, the one-shift pattern has a lunch break, and plant holidays
 * remove whole days, so availability is fragmented the way real calendars are.
 */
public enum Calendars {
    /** Three shifts Monday to Friday, night shift running into the next morning. */
    THREE_SHIFT_5D,
    /** Two shifts Monday to Saturday. */
    TWO_SHIFT_6D,
    /** Around the clock, holidays ignored (furnaces, kilns). */
    CONTINUOUS,
    /** One shift Monday to Friday with a 30-minute lunch break. */
    ONE_SHIFT_5D;

    private static final int DAY = 1440;

    public List<Interval> build(int calendarEnd, Set<Integer> holidays) {
        List<Interval> out = new ArrayList<>();
        if (this == CONTINUOUS) {
            out.add(new Interval(0, calendarEnd));
            return out;
        }
        int days = calendarEnd / DAY;
        for (int d = 0; d < days; d++) {
            if (holidays.contains(d) || !worksOn(d % 7)) {
                continue;
            }
            int base = d * DAY;
            for (int[] s : shifts()) {
                int a = base + s[0];
                int b = Math.min(calendarEnd, base + s[1]);
                if (a < b) {
                    out.add(new Interval(a, b));
                }
            }
        }
        return out;
    }

    private boolean worksOn(int weekday) {
        return switch (this) {
            case THREE_SHIFT_5D, ONE_SHIFT_5D -> weekday < 5;
            case TWO_SHIFT_6D -> weekday < 6;
            case CONTINUOUS -> true;
        };
    }

    private int[][] shifts() {
        return switch (this) {
            case THREE_SHIFT_5D -> new int[][] {{360, 840}, {855, 1320}, {1335, DAY + 360}};
            case TWO_SHIFT_6D -> new int[][] {{360, 840}, {855, 1320}};
            case ONE_SHIFT_5D -> new int[][] {{420, 690}, {720, 930}};
            case CONTINUOUS -> new int[][] {{0, DAY}};
        };
    }
}
