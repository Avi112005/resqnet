package com.resqnet.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** A system user: an administrator or a field worker (table "users", report Appendix A). */
@Entity
@Table(name = "users")
public class AppUser {
    public enum Role { ADMIN, FIELD_WORKER }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 50)
    public String username;

    @Column(name = "password_hash", nullable = false)
    public String passwordHash;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    public Role role;

    @Column(nullable = false, length = 60)
    public String district;

    /** Disabled users cannot sign in; their past reports and allocations stay in the records. */
    @Column(nullable = false)
    public boolean active = true;

    /** Set for new accounts and after an administrator resets the password: the user must choose their own. */
    @Column(name = "must_change_password", nullable = false, columnDefinition = "boolean default false")
    public boolean mustChangePassword = false;

    /** Part of every sign-in token; increased on password change/reset or disabling, which invalidates old tokens. */
    @Column(name = "token_version", nullable = false, columnDefinition = "integer default 0")
    public int tokenVersion = 0;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, Role role, String district) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.district = district;
    }
}
