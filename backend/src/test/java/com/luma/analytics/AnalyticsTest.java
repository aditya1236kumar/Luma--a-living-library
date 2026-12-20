package com.luma.analytics;

import com.luma.DatabaseTestSupport;
import com.luma.auth.AccountProblem;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@Transactional
class AnalyticsTest extends DatabaseTestSupport {
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate sql;
    private final ZoneId zone = ZoneId.of("Asia/Kolkata");
    private final Instant now = Instant.parse("2026-01-01T06:00:00Z");

    private UUID user() {
        return sql.queryForObject("INSERT INTO users(email,display_name) VALUES (?,'Reader') RETURNING id",
                UUID.class, UUID.randomUUID()+"@example.invalid");
    }

    private UUID finish(UUID user, String isbn, LocalDate date) {
        return sql.queryForObject("""
                INSERT INTO reading_progress(user_id,book_id,status,percent,completed_on,favorite)
                SELECT ?,book_id,'FINISHED',100,?,true FROM book_editions WHERE isbn=? RETURNING id
                """, UUID.class, user, date, isbn);
    }

    private void log(UUID progress, String start, String end, Integer pages) {
        sql.update("""
                INSERT INTO reading_sessions(progress_id,started_at,ended_at,pages_read)
                VALUES (?,?::timestamptz,?::timestamptz,?)
                """, progress,start,end,pages);
    }

    @Test
    void handlesEmptyLibraryAndUndatedFinishesWithoutImaginaryActivity() {
        var owner = user();
        var empty = analytics.dashboard(owner,zone,now);
        assertThat(empty.achievements()).isEmpty();
        assertThat(empty.summary().averageRating()).isNull();
        assertThat(empty.days()).hasSize(366).noneMatch(ReadingCalendar.Day::active);
        finish(owner,"9780441172719",null);
        var result = analytics.dashboard(owner,zone,now);
        assertThat(result.summary().undated()).isOne();
        assertThat(result.achievements()).containsExactly("FIRST_BOOK");
        assertThat(result.streak().longest()).isZero();
        assertThat(result.goals().yearBooks()).isZero();
        assertThat(result.seconds()).isZero();
        assertThat(result.pages()).isZero();
    }

    @Test
    void mergesOverlappingSessionsSplitsMidnightAndScopesGoalsToOwnerAndLocalYear() {
        var owner = user();
        var a = finish(owner,"9780441172719",LocalDate.of(2026,1,1));
        var b = finish(owner,"9780375704024",LocalDate.of(2025,12,31));
        var other = finish(user(),"9780441172719",LocalDate.of(2026,1,1));
        log(other,"2026-01-01T01:00Z","2026-01-01T03:00Z",9999);
        log(a,"2025-12-31T18:20Z","2025-12-31T18:40Z",25);
        log(b,"2025-12-31T18:10Z","2025-12-31T18:30Z",10);
        log(a,"2025-12-31T18:45Z","2025-12-31T18:50Z",null);
        sql.update("INSERT INTO ratings(user_id,book_id,stars) SELECT user_id,book_id,4 FROM reading_progress WHERE id=?",a);
        analytics.save(owner,zone,now,new AnalyticsController.Targets(2026,15,25,3));
        analytics.save(owner,zone,now,new AnalyticsController.Targets(2026,15,25,1));
        var result = analytics.dashboard(owner,zone,now);
        assertThat(result.goals()).isEqualTo(new AnalyticsService.Goals(15,25,1,900,25,1));
        assertThat(result.seconds()).isEqualTo(2100);
        assertThat(result.pages()).isEqualTo(35);
        assertThat(result.sessionsWithPages()).isEqualTo(2);
        assertThat(result.sessions()).isEqualTo(3);
        assertThat(result.summary()).isEqualTo(new AnalyticsService.Summary(2,0,4.0,1));
        assertThat(result.streak()).isEqualTo(new ReadingCalendar.Streak(2,2));
        assertThat(result.authors()).contains(new AnalyticsService.Favorite("Frank Herbert",1));
        assertThat(result.genres()).contains(new AnalyticsService.Favorite("Science fiction",1));
        assertThat(analytics.dashboard(owner,ZoneId.of("UTC"),now).goals().monthPages()).isZero();
        var next = analytics.dashboard(owner,zone,Instant.parse("2026-12-31T18:30:00Z"));
        assertThat(next.goals()).isEqualTo(new AnalyticsService.Goals(15,25,null,0,0,0));
        analytics.save(owner,zone,now,new AnalyticsController.Targets(2026,null,null,null));
        assertThat(analytics.dashboard(owner,zone,now).goals().annualBooks()).isNull();
        assertThatThrownBy(() -> analytics.save(owner,zone,now,new AnalyticsController.Targets(2025,1,1,1)))
                .isInstanceOf(AccountProblem.class);
    }

    @Test
    void achievementsAreUniqueRecomputedAndIndependentOfDatabaseOrder() {
        var owner = user();
        var date = LocalDate.of(2025,12,31);
        var ids = java.util.List.of("9780441172719","9780375704024","9780525559474","9781400031702",
                "9780307278449","9780593652886","9780399590504","9780307744432","9780142004234","9780593311295");
        for(int i=0;i<ids.size();i++) finish(owner,ids.get(i),date.minusDays(i));
        var id=sql.queryForObject("SELECT id FROM reading_progress WHERE user_id=? LIMIT 1",UUID.class,owner);
        log(id,"2025-12-31T10:00Z","2025-12-31T10:20Z",1000);
        var first = analytics.dashboard(owner,zone,now);
        assertThat(first.achievements()).containsExactlyInAnyOrder("FIRST_BOOK","SEVEN_DAYS","TEN_BOOKS","THOUSAND_PAGES","GENRE_EXPLORER");
        assertThat(first.streak()).isEqualTo(new ReadingCalendar.Streak(10,10));
        assertThat(analytics.dashboard(owner,zone,now)).isEqualTo(first);
        sql.update("DELETE FROM reading_sessions WHERE progress_id=?", id);
        assertThat(analytics.dashboard(owner,zone,now).achievements()).doesNotContain("THOUSAND_PAGES");
    }

    @Test
    void daylightSavingUsesActualElapsedSecondsAndExclusiveEnd() {
        var ny = ZoneId.of("America/New_York");
        for(var date:java.util.List.of(LocalDate.of(2024,3,10),LocalDate.of(2024,11,3))) {
            var calendar = new ReadingCalendar(date.plusDays(1),ny);
            calendar.session(date.atStartOfDay(ny).toInstant(),date.plusDays(1).atStartOfDay(ny).toInstant());
            assertThat(calendar.days().get(364).seconds()).isEqualTo((date.getMonthValue()==3?23:25)*3600L);
            assertThat(calendar.days().getLast().active()).isFalse();
            assertThat(calendar.streak()).isEqualTo(new ReadingCalendar.Streak(1,1));
        }
    }

    @Test
    void gapsResetCurrentStreakAndLeapDayCountsOnce() {
        var calendar = new ReadingCalendar(LocalDate.of(2024,3,4),zone);
        calendar.completed(LocalDate.of(2024,3,1),1);
        calendar.completed(LocalDate.of(2024,2,28),2);
        calendar.completed(LocalDate.of(2024,2,29),1);
        calendar.completed(LocalDate.of(2024,2,29),1);
        assertThat(calendar.streak()).isEqualTo(new ReadingCalendar.Streak(0,3));
        calendar.completed(LocalDate.of(2024,3,4),1);
        assertThat(calendar.streak()).isEqualTo(new ReadingCalendar.Streak(1,3));
    }
}
