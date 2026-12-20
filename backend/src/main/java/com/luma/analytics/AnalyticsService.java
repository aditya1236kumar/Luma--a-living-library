package com.luma.analytics;

import java.time.*;
import java.util.*;
import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AnalyticsService {
    record Favorite(String name, long books) {}
    record Summary(long books, long undated, Double averageRating, long ratings) {}
    record Goals(Integer dailyMinutes, Integer monthlyPages, Integer annualBooks,
                 long todaySeconds, long monthPages, long yearBooks) {}
    record Dashboard(String zone, LocalDate today, Instant nextMidnight, Summary summary, long seconds,
                     long pages, long sessions, long sessionsWithPages, ReadingCalendar.Streak streak,
                     List<ReadingCalendar.Day> days, List<Favorite> authors, List<Favorite> genres,
                     Goals goals, Set<String> achievements) {}

    // Free-form provider subjects such as place names are not automatically genres.
    private static final String GENRES = """
            lower(c.name) IN ('science fiction','fiction','fantasy','nonfiction','memoir','classics',
                'philosophy','historical fiction','mystery','thriller','horror','romance','biography',
                'autobiography','history','poetry','drama','adventure','graphic novels','short stories')
            """;
    private static final String FAVORITES = """
            FROM reading_progress p LEFT JOIN ratings r ON r.book_id=p.book_id AND r.user_id=p.user_id
            """;
    private static final String BEST = """
            WHERE p.user_id=? AND (p.favorite OR r.stars>=4)
            """;
    private final JdbcTemplate sql;

    AnalyticsService(JdbcTemplate sql) {
        this.sql = sql;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Dashboard dashboard(UUID user, ZoneId zone, Instant now) {
        LocalDate today = now.atZone(zone).toLocalDate();
        var cutoff = now.atOffset(ZoneOffset.UTC);
        var calendar = new ReadingCalendar(today, zone);
        var summary = sql.queryForObject("""
                SELECT count(*) FILTER (WHERE p.status='FINISHED'),
                       count(*) FILTER (WHERE p.status='FINISHED' AND p.completed_on IS NULL),
                       round(avg(r.stars),2)::float8,count(r.stars)
                """ + FAVORITES + " WHERE p.user_id=?",
                (r,i) -> new Summary(r.getLong(1), r.getLong(2), r.getObject(3,Double.class), r.getLong(4)), user);
        sql.query("""
                SELECT completed_on,count(*) FROM reading_progress
                WHERE user_id=? AND status='FINISHED' AND completed_on<=?
                GROUP BY completed_on
                """, r -> { calendar.completed(r.getObject(1, LocalDate.class), r.getLong(2)); }, user, today);

        // Coalesce overlaps across ALL books before splitting time into local days.
        sql.query("""
                WITH merged AS (
                    SELECT range_agg(tstzrange(s.started_at,s.ended_at,'[)')) AS periods
                    FROM reading_progress p JOIN reading_sessions s ON s.progress_id=p.id
                    WHERE p.user_id=? AND s.ended_at<=?
                )
                SELECT lower(period),upper(period) FROM merged CROSS JOIN LATERAL unnest(periods) AS period
                """, r -> { calendar.session(r.getTimestamp(1).toInstant(), r.getTimestamp(2).toInstant()); },
                user, cutoff);

        // Counts are independent of elapsed time. Never interpolate a page rate across midnight.
        record Pages(LocalDate date, long count, long known, long pages) {}
        var rows = sql.query("""
                SELECT ((s.ended_at - interval '1 microsecond') AT TIME ZONE ?)::date AS day,
                       count(*),count(s.pages_read),coalesce(sum(s.pages_read),0)
                FROM reading_progress p JOIN reading_sessions s ON s.progress_id=p.id
                WHERE p.user_id=? AND s.ended_at<=? GROUP BY day
                """, (r,i) -> new Pages(r.getObject(1,LocalDate.class), r.getLong(2), r.getLong(3), r.getLong(4)),
                zone.getId(), user, cutoff);
        long pages = 0, sessions = 0, known = 0;
        for (var row : rows) {
            calendar.pages(row.date(), row.pages());
            pages += row.pages();
            sessions += row.count();
            known += row.known();
        }

        var authors = favorites(user, """
                JOIN book_authors ba ON ba.book_id=p.book_id JOIN authors c ON c.id=ba.author_id
                """, "");
        var genres = favorites(user, """
                JOIN book_categories bc ON bc.book_id=p.book_id JOIN categories c ON c.id=bc.category_id
                """, " AND " + GENRES);
        boolean explored = sql.queryForObject("""
                SELECT count(DISTINCT c.id)>=3 AND count(DISTINCT p.book_id)>=3
                FROM reading_progress p JOIN book_categories bc ON bc.book_id=p.book_id
                JOIN categories c ON c.id=bc.category_id
                WHERE p.user_id=? AND p.status='FINISHED' AND
                """ + GENRES, Boolean.class, user);
        var streak = calendar.streak();
        var awards = new LinkedHashSet<String>();
        if (summary.books() >= 1) awards.add("FIRST_BOOK");
        if (streak.longest() >= 7) awards.add("SEVEN_DAYS");
        if (summary.books() >= 10) awards.add("TEN_BOOKS");
        if (pages >= 1000) awards.add("THOUSAND_PAGES");
        if (explored) awards.add("GENRE_EXPLORER");

        var days = calendar.days();
        var goals = sql.queryForObject("""
                SELECT u.daily_minutes,u.monthly_pages,g.target_books FROM users u
                LEFT JOIN reading_goals g ON g.user_id=u.id AND g.goal_year=? WHERE u.id=?
                """, (r,i) -> new Goals(r.getObject(1,Integer.class), r.getObject(2,Integer.class),
                r.getObject(3,Integer.class), days.getLast().seconds(),
                days.stream().filter(d -> !d.date().isBefore(today.withDayOfMonth(1))).mapToLong(ReadingCalendar.Day::pages).sum(),
                days.stream().filter(d -> d.date().getYear()==today.getYear()).mapToLong(ReadingCalendar.Day::books).sum()),
                today.getYear(), user);
        return new Dashboard(zone.getId(), today, today.plusDays(1).atStartOfDay(zone).toInstant(),
                summary, calendar.seconds(), pages, sessions, known, streak, days, authors, genres, goals, awards);
    }

    private List<Favorite> favorites(UUID user, String join, String filter) {
        return sql.query("SELECT min(c.name),count(DISTINCT p.book_id) AS works " + FAVORITES + join + BEST + filter
                + " GROUP BY lower(c.name) ORDER BY works DESC,lower(c.name) LIMIT 5",
                (r,i) -> new Favorite(r.getString(1),r.getLong(2)), user);
    }

    @Transactional
    public void save(UUID user, ZoneId zone, Instant now, AnalyticsController.Targets goals) {
        int year = now.atZone(zone).getYear();
        if (goals.year() != year) {
            throw new AccountProblem(HttpStatus.CONFLICT, "The challenge year has changed. Refresh your dashboard.");
        }
        sql.update("UPDATE users SET daily_minutes=?, monthly_pages=? WHERE id=?",
                goals.dailyMinutes(), goals.monthlyPages(), user);
        if (goals.annualBooks() == null) {
            sql.update("DELETE FROM reading_goals WHERE user_id=? AND goal_year=?", user, year);
        } else {
            sql.update("""
                    INSERT INTO reading_goals(user_id,goal_year,target_books) VALUES (?,?,?)
                    ON CONFLICT(user_id,goal_year) DO UPDATE SET target_books=excluded.target_books
                    """, user, year, goals.annualBooks());
        }
    }
}
