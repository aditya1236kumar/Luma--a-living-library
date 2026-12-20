package com.luma.analytics;

import java.time.*;
import java.util.*;
import static java.time.temporal.ChronoUnit.DAYS;

/** Disjoint session instants come from PostgreSQL. Local completion dates are already calendar dates. */
final class ReadingCalendar {
    record Day(LocalDate date, long seconds, long pages, long books, boolean active) {}
    record Streak(int current, int longest) {}
    private record Span(LocalDate first, LocalDate last) {}
    private static final class Counts {
        Duration time = Duration.ZERO;
        long pages;
        long books;
    }

    private final ZoneId zone;
    private final LocalDate today;
    private final Map<LocalDate, Counts> recent = new TreeMap<>();
    private final List<Span> spans = new ArrayList<>();
    private Duration elapsed = Duration.ZERO;

    ReadingCalendar(LocalDate today, ZoneId zone) {
        this.zone = zone;
        this.today = today;
        today.minusDays(365).datesUntil(today.plusDays(1)).forEach(day -> recent.put(day, new Counts()));
    }

    void session(Instant start, Instant end) {
        if (!start.isBefore(end)) return;
        elapsed = elapsed.plus(Duration.between(start, end));
        LocalDate first = start.atZone(zone).toLocalDate();
        LocalDate last = end.minusNanos(1).atZone(zone).toLocalDate();
        spans.add(new Span(first, last));
        LocalDate day = first.isBefore(today.minusDays(365)) ? today.minusDays(365) : first;
        while (!day.isAfter(last) && !day.isAfter(today)) {
            Instant lower = day.atStartOfDay(zone).toInstant();
            Instant upper = day.plusDays(1).atStartOfDay(zone).toInstant();
            var part = Duration.between(start.isAfter(lower) ? start : lower, end.isBefore(upper) ? end : upper);
            var counts = recent.get(day);
            if (part.isPositive()) counts.time = counts.time.plus(part);
            day = day.plusDays(1);
        }
    }

    void completed(LocalDate day, long books) {
        if (day.isAfter(today)) return;
        spans.add(new Span(day, day));
        if (recent.containsKey(day)) recent.get(day).books += books;
    }

    void pages(LocalDate day, long pages) {
        if (recent.containsKey(day)) recent.get(day).pages += pages;
    }

    long seconds() {
        return elapsed.toSeconds();
    }

    List<Day> days() {
        var result = new ArrayList<Day>();
        recent.forEach((date, c) -> result.add(new Day(date, c.time.toSeconds(), c.pages, c.books,
                c.time.isPositive() || c.books > 0)));
        return result;
    }

    // Merge inclusive date spans, so multiple sessions and finishes on one day count once.
    Streak streak() {
        spans.sort(Comparator.comparing(Span::first));
        LocalDate last = null;
        int current = 0;
        int longest = 0;
        for (Span span : spans) {
            if (last == null || span.first().isAfter(last.plusDays(1))) {
                current = Math.toIntExact(DAYS.between(span.first(), span.last()) + 1);
            } else if (span.last().isAfter(last)) {
                current += Math.toIntExact(DAYS.between(last, span.last()));
            } else continue;
            last = span.last();
            longest = Math.max(longest, current);
        }
        return new Streak(last != null && !last.isBefore(today.minusDays(1)) ? current : 0, longest);
    }
}
