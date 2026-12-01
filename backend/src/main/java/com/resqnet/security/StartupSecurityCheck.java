package com.resqnet.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

/**
 * With REQUIRE_SECURE_CONFIG=true (set for the live deployment in render.yaml), the backend refuses to start
 * unless the secrets are really configured, so a missing setting can never leave the live site with a known
 * JWT signing key, the well-known default admin password, or an unprotected AI service.
 */
@Component
public class StartupSecurityCheck {
    static final String DEFAULT_ADMIN_PASSWORD = "admin@123";

    private final boolean required;
    private final String jwtSecret, adminPassword, aiToken, corsOrigins;

    public StartupSecurityCheck(@Value("${app.require-secure-config:false}") boolean required,
                                @Value("${app.jwt.secret:}") String jwtSecret,
                                @Value("${app.initial-admin.password}") String adminPassword,
                                @Value("${app.ai.token:}") String aiToken,
                                @Value("${app.cors.origins}") String corsOrigins) {
        this.required = required;
        this.jwtSecret = jwtSecret;
        this.adminPassword = adminPassword;
        this.aiToken = aiToken;
        this.corsOrigins = corsOrigins;
    }

    /** Runs as soon as this bean is created; DataSeeding depends on it, so nothing is written before it passes. */
    @PostConstruct
    public void check() {
        if (!required) return;
        List<String> problems = new ArrayList<>();
        if (jwtSecret == null || jwtSecret.length() < 32) problems.add("JWT_SECRET must be set (at least 32 characters)");
        if (adminPassword == null || adminPassword.length() < 8 || DEFAULT_ADMIN_PASSWORD.equals(adminPassword))
            problems.add("ADMIN_PASSWORD must be set to your own value (at least 8 characters), not the default");
        if (aiToken == null || aiToken.length() < 16) problems.add("AI_SERVICE_TOKEN must be set (at least 16 characters)");
        if (corsOrigins == null || corsOrigins.contains("localhost")) problems.add("CORS_ORIGINS must be your site's address");
        if (!problems.isEmpty())
            throw new IllegalStateException("Insecure configuration (REQUIRE_SECURE_CONFIG=true): " + String.join("; ", problems));
    }
}
