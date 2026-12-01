package com.resqnet.security;

import com.resqnet.domain.AppUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies the signed JSON Web Tokens (HMAC-SHA256, via the jjwt library) used for every API request
 * after login. Each token carries the user's token version ("ver"); changing the password, resetting it or
 * disabling the account increases the version, which makes every earlier token invalid at once.
 */
@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    public static final String VERSION_CLAIM = "ver";

    private final SecretKey key;
    private final Duration expiry;

    public JwtService(@Value("${app.jwt.secret:}") String secret, @Value("${app.jwt.expiry-hours}") long hours) {
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            // No secret configured: use a random one, so tokens can never be forged with a known value.
            // Sign-ins then last until the next restart. Production must set JWT_SECRET (see StartupSecurityCheck).
            bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            log.warn("JWT_SECRET is not set: using a random signing key; everyone must sign in again after a restart.");
        } else {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET must be at least 32 characters");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expiry = Duration.ofHours(hours);
    }

    public String issue(AppUser user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.username)
                .claim("role", user.role.name())
                .claim("district", user.district)
                .claim(VERSION_CLAIM, user.tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiry)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** Returns the claims of a valid token; throws if the signature is wrong, the token expired or was altered. */
    public Claims verify(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}
