package shopfloor.tests;

import static shopfloor.testing.Assert.check;
import static shopfloor.testing.Assert.eq;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import shopfloor.gen.Calendars;
import shopfloor.model.Availability;
import shopfloor.model.Interval;
import shopfloor.testing.Test;

public class AvailabilityTest {
    private static final List<Interval> TWO_SHIFTS = List.of(new Interval(0, 480), new Interval(540, 1020));

    @Test
    public void workingMinutesSkipBreaks() {
        Availability a = Availability.of(TWO_SHIFTS, List.of());
        eq(30L, a.working(460, 550), "20 before the break + 10 after");
        eq(0L, a.working(480, 540), "the break itself");
        eq(960L, a.total(), "two shifts");
        eq(0L, a.working(700, 700), "empty span");
        check(a.contiguous(0, 480), "a whole shift is contiguous");
        check(!a.contiguous(470, 545), "spanning the break is not");
        check(!a.isOpen(500) && a.isOpen(540), "open/closed minutes");
    }

    @Test
    public void downtimeIsCutOut() {
        Availability a = Availability.of(TWO_SHIFTS, List.of(new Interval(20, 40), new Interval(470, 560)));
        eq(30L, a.working(0, 50), "fixture 11: setup from 0 ends at 50");
        eq(20L, a.working(30, 60), "fixture 12: only 40-60 counts");
        eq(3, a.intervals(), "0-20, 40-470 and 560-1020");
        eq(20, a.shortestInterval(), "shortest piece");
    }

    @Test
    public void adjacentIntervalsMerge() {
        Availability a = Availability.of(List.of(new Interval(0, 100), new Interval(100, 200)), List.of());
        eq(1, a.intervals(), "adjacent intervals become one");
        check(a.contiguous(50, 150), "so work may run across the seam");
    }

    @Test
    public void shiftPatternsHaveExpectedHours() {
        Set<Integer> none = new HashSet<>();
        int week = 7 * 1440;
        eq((long) 5 * (480 + 465 + 465), sum(Calendars.THREE_SHIFT_5D.build(week, none)), "three shifts");
        eq((long) 6 * (480 + 465), sum(Calendars.TWO_SHIFT_6D.build(week, none)), "two shifts");
        eq((long) 5 * (270 + 210), sum(Calendars.ONE_SHIFT_5D.build(week, none)), "one shift with lunch");
        eq((long) week, sum(Calendars.CONTINUOUS.build(week, none)), "continuous");
        eq((long) 4 * (270 + 210), sum(Calendars.ONE_SHIFT_5D.build(week, Set.of(2))), "a holiday removes a day");
    }

    private static long sum(List<Interval> ivs) {
        return Availability.of(ivs, List.of()).total();
    }
}
