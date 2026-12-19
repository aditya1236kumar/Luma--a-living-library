package com.luma.users;

import com.luma.common.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;

@Entity
@Table(name = "users")
public class User extends AuditedEntity {
    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    private Instant emailVerifiedAt;
    private String googleSubject;
    private long sessionEpoch;

    public static User verified(String email, String name, String hash, String subject) {
        var user = new User(email, name, hash);
        user.emailVerifiedAt = Instant.now();
        user.googleSubject = subject;
        return user;
    }

    public boolean hasPassword() { return passwordHash != null && emailVerifiedAt != null; }
    public long getSessionEpoch() { return sessionEpoch; }

    public boolean matches(PasswordEncoder encoder, String password, String dummyHash) {
        return encoder.matches(password, hasPassword() ? passwordHash : dummyHash) && hasPassword();
    }

    public void resetPassword(String encoded) {
        passwordHash = encoded;
        sessionEpoch++;
    }

    protected User() {}

    public User(String email, String displayName, String passwordHash) {
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void rename(String displayName) {
        this.displayName = displayName;
    }
}
