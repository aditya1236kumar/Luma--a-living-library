package com.luma.auth;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Only return an owned resource's display data. Never return storage keys or vectors. */
@RestController
@RequestMapping("/api/v1/me")
class PrivateResourceController {
    private final JdbcTemplate sql;

    PrivateResourceController(JdbcTemplate sql) { this.sql = sql; }

    record Summary(UUID id, String label) {}

    @GetMapping("/{kind:bookshelves|conversations|notes|history}/{id}")
    Summary read(@AuthenticationPrincipal AccountService.Profile user, @PathVariable String kind,
                 @PathVariable UUID id) {
        String query = switch (kind) {
            case "bookshelves" -> "SELECT name FROM bookshelves WHERE id=? AND user_id=?";
            case "conversations" -> "SELECT title FROM chat_conversations WHERE id=? AND user_id=?";
            case "notes" -> "SELECT body FROM notes WHERE id=? AND user_id=?";
            case "history" -> """
                    SELECT b.title FROM reading_sessions s JOIN reading_progress p ON s.progress_id=p.id
                    JOIN books b ON b.id=p.book_id WHERE s.id=? AND p.user_id=?
                    """;
            default -> throw missing();
        };
        return sql.query(query, (rs, i) -> new Summary(id, rs.getString(1)), id, user.id())
                .stream().findFirst().orElseThrow(this::missing);
    }

    private AccountProblem missing() {
        return new AccountProblem(HttpStatus.NOT_FOUND, "Resource not found.");
    }
}
