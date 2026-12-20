package com.luma.recommendations;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class PreferenceService {
    private final JdbcTemplate sql;

    PreferenceService(JdbcTemplate sql) {
        this.sql = sql;
    }

    record Preferences(boolean history, List<String> genres, List<String> authors, List<String> dismissed) {}

    @Transactional(readOnly = true)
    public Preferences read(UUID user) {
        return sql.query("""
                SELECT u.use_reading_history,c.kind,c.value FROM users u
                LEFT JOIN recommendation_choices c ON c.user_id=u.id
                WHERE u.id=? ORDER BY c.created_at,c.id
                """, rows -> {
            if (!rows.next()) throw new AccountProblem(HttpStatus.NOT_FOUND, "Reader not found.");
            var result = new Preferences(rows.getBoolean(1), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            do {
                String kind = rows.getString(2);
                if (kind == null) break;
                switch (kind) {
                    case "GENRE" -> result.genres().add(rows.getString(3));
                    case "AUTHOR" -> result.authors().add(rows.getString(3));
                    case "DISMISS" -> result.dismissed().add(rows.getString(3));
                }
            } while (rows.next());
            return result;
        }, user);
    }

    private void insert(UUID user, String kind, List<String> values) {
        for (var value : values) {
            sql.update("""
                    INSERT INTO recommendation_choices(user_id,kind,value)
                    VALUES (?,?,?) ON CONFLICT DO NOTHING
                    """, user, kind, value.strip().replaceAll("\\s+", " "));
        }
    }

    public void update(UUID user, RecommendationController.Settings settings) {
        sql.update("UPDATE users SET use_reading_history=? WHERE id=?", settings.history(), user);
        sql.update("DELETE FROM recommendation_choices WHERE user_id=? AND kind <> 'DISMISS'", user);
        insert(user, "GENRE", settings.genres());
        insert(user, "AUTHOR", settings.authors());
    }

    public void dismiss(UUID user, List<String> aliases) {
        sql.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", UUID.class, user);
        insert(user, "DISMISS", aliases);
        if (sql.queryForObject("SELECT count(*) FROM recommendation_choices WHERE user_id=? AND kind='DISMISS'",
                Integer.class, user) > 3000) {
            throw new AccountProblem(HttpStatus.CONFLICT, "Dismissal limit reached. Reset personalization to clear it.");
        }
    }

    public void reset(UUID user) {
        sql.update("UPDATE users SET use_reading_history=false WHERE id=?", user);
        sql.update("DELETE FROM recommendation_choices WHERE user_id=?", user);
    }
}
