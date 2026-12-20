package com.luma.auth;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.luma.users.User;
import com.luma.users.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.luma.auth.AccountMail.Purpose;

@Service
public class AccountService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository grants;
    private final PasswordEncoder passwords;
    private final JdbcTemplate sql;
    private final ApplicationEventPublisher events;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    AccountService(UserRepository users, RoleRepository roles, UserRoleRepository grants,
                   PasswordEncoder passwords, JdbcTemplate sql, ApplicationEventPublisher events) {
        this.users = users;
        this.roles = roles;
        this.grants = grants;
        this.passwords = passwords;
        this.sql = sql;
        this.events = events;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public record Profile(UUID id, String email, String displayName, List<String> roles) {}
    record Identity(UUID id, long epoch, Instant login) {
        static Identity of(User user) {
            return new Identity(user.getId(), user.getSessionEpoch(), Instant.now());
        }
    }

    public java.util.List<String> roleNames() {
        return roles.findAllByOrderByNameAsc().stream().map(Role::getName).toList();
    }

    public Profile current(Identity identity) {
        if (identity.login().plusSeconds(43200).isBefore(Instant.now())) return null;
        // One consistent read on every request. Role and epoch changes take effect immediately.
        return sql.query("""
                SELECT u.id,u.email,u.display_name,ARRAY(
                    SELECT r.name FROM user_roles g JOIN roles r ON r.id=g.role_id
                    WHERE g.user_id=u.id ORDER BY r.name)
                FROM users u WHERE u.id=? AND u.session_epoch=?
                """, (rs,i) -> new Profile(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),
                List.of((String[])rs.getArray(4).getArray())),identity.id(),identity.epoch())
                .stream().findFirst().orElse(null);
    }

    private Profile profile(User user) {
        return new Profile(user.getId(), user.getEmail(), user.getDisplayName(),
                grants.findByUserId(user.getId()).stream().map(r -> r.getRole().getName()).toList());
    }

    @Transactional
    public Profile rename(UUID id, String displayName) {
        var user = users.findById(id).orElseThrow(AccountProblem::invalidLink);
        user.rename(displayName.strip());
        return profile(user);
    }

    public Identity login(String email, String password) {
        var user = users.findByEmail(email).orElseGet(() -> new User(email, "", null));
        if (!user.matches(passwords, password, dummyHash)) {
            throw new AccountProblem(HttpStatus.UNAUTHORIZED, "Email or password is incorrect.");
        }
        return Identity.of(user);
    }

    @Transactional
    public Identity google(String subject, String email, Boolean verified, String name) {
        if (!Boolean.TRUE.equals(verified) || subject == null || subject.isBlank() || email == null
                || email.length() > 320 || !email.contains("@")) throw AccountProblem.unavailable();
        var address = email.toLowerCase(Locale.ROOT);
        var existing = users.findByGoogleSubject(subject);
        if (existing.isPresent()) {
            if (!existing.get().getEmail().equalsIgnoreCase(address)) throw AccountProblem.unavailable();
            return Identity.of(existing.get());
        }
        String display = name == null || name.isBlank() || name.length() > 100 ? "Reader" : name.strip();
        return Identity.of(create(address, display, null, subject));
    }

    private User create(String email, String name, String hash, String subject) {
        if (users.findByEmail(email).isPresent()) throw AccountProblem.unavailable();
        var user = users.save(User.verified(email, name, hash, subject));
        grants.save(new UserRole(user, roles.findByName("USER").orElseThrow()));
        return user;
    }

    @Transactional
    public void request(Purpose purpose, String email, UUID requester) {
        var user = users.findByEmail(email).orElse(null);
        boolean eligible = switch (purpose) {
            case REGISTER -> user == null;
            case RESET -> user != null && user.hasPassword();
            case DELETE -> user != null && user.getId().equals(requester);
        };
        if (!eligible) return;
        var bytes = new byte[32];
        random.nextBytes(bytes);
        sql.update("DELETE FROM account_tokens WHERE expires_at <= now()");
        sql.update("""
                INSERT INTO account_tokens (digest, purpose, email, user_id, expires_at)
                VALUES (?, ?, ?, ?, now() + interval '15 minutes')
                ON CONFLICT (email, purpose) DO UPDATE
                SET digest=excluded.digest, user_id=excluded.user_id,
                    created_at=excluded.created_at, expires_at=excluded.expires_at
                """, digest(bytes), purpose.name(), email, user == null ? null : user.getId());
        events.publishEvent(new AccountMail.Link(email, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), purpose));
    }

    @Transactional
    public void register(String token, String name, String password) {
        var link = consume(token, Purpose.REGISTER);
        create(link.email(), name.strip(), passwords.encode(password), null);
    }

    @Transactional
    public void reset(String token, String password) {
        var link = consume(token, Purpose.RESET);
        var user = users.findById(link.owner()).orElseThrow(AccountProblem::invalidLink);
        user.resetPassword(passwords.encode(password));
        sql.update("DELETE FROM account_tokens WHERE user_id=?", user.getId());
    }

    @Transactional
    public void delete(UUID id, String token) {
        var link = consume(token, Purpose.DELETE);
        if (!id.equals(link.owner())) throw AccountProblem.invalidLink();
        users.delete(users.findById(id).orElseThrow(AccountProblem::invalidLink));
    }

    private record Claim(String email, UUID owner) {}

    private Claim consume(String raw, Purpose purpose) {
        var bytes = Base64.getUrlDecoder().decode(raw);
        if (!Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(raw)) {
            throw AccountProblem.invalidLink();
        }
        return sql.query("""
                DELETE FROM account_tokens WHERE digest=? AND purpose=? AND expires_at>now()
                RETURNING email, user_id
                """, (rs, i) -> new Claim(rs.getString(1), rs.getObject(2, UUID.class)),
                digest(bytes), purpose.name()).stream().findFirst().orElseThrow(AccountProblem::invalidLink);
    }

    private byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
