package com.resqnet.security;

import com.resqnet.domain.Repositories.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stateless JWT security with role-based access control.
 * Field workers can report and view incidents; administrators can also manage stock, allocate, resolve,
 * manage users and change the recommendation settings.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtService jwt, UserRepository users) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(c -> {})
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // API responses are JSON only: forbid every kind of content and framing; send no referrer
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/auth/login", "/api/health", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/resources", "/api/resources/types", "/api/allocations").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/resources/*/rate", "/api/settings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/incidents/*/resolve").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/incidents/*/priority").hasRole("ADMIN")
                        .requestMatchers("/api/model", "/api/model/**").hasRole("ADMIN")
                        .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> json(res, 401, "Please sign in again."))
                        .accessDeniedHandler((req, res, ex) -> json(res, 403, "Only administrators can do this.")))
                .addFilterBefore(new JwtFilter(jwt, users), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * Spring Security's delegating encoder: new hashes are BCrypt and stored as "{bcrypt}..."; the prefix lets a
     * stronger algorithm be adopted later without breaking existing passwords. Hashes saved before the prefix was
     * used are still checked as BCrypt.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        var delegating = (org.springframework.security.crypto.password.DelegatingPasswordEncoder)
                org.springframework.security.crypto.factory.PasswordEncoderFactories.createDelegatingPasswordEncoder();
        delegating.setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());
        return delegating;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.origins}") List<String> origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private static void json(HttpServletResponse res, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        JSON.writeValue(res.getWriter(), java.util.Map.of("message", message)); // proper JSON escaping
    }

    /**
     * Reads "Authorization: Bearer <token>", checks it, and checks that the account still exists and is active,
     * so disabling a user or changing their role takes effect at once.
     */
    static class JwtFilter extends OncePerRequestFilter {
        private final JwtService jwt;
        private final UserRepository users;

        private static final java.util.Set<String> ALLOWED_BEFORE_PASSWORD_CHANGE =
                java.util.Set.of("/api/auth/me", "/api/auth/change-password");

        JwtFilter(JwtService jwt, UserRepository users) {
            this.jwt = jwt;
            this.users = users;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws ServletException, IOException {
            String header = req.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                try {
                    Claims c = jwt.verify(header.substring(7));
                    Integer ver = c.get(JwtService.VERSION_CLAIM, Integer.class);
                    var user = users.findByUsername(c.getSubject())
                            .filter(u -> u.active && ver != null && ver == u.tokenVersion); // revoked tokens are ignored
                    if (user.isPresent()) {
                        var u = user.get();
                        // until a temporary password is replaced, only "who am I" and "change password" are allowed
                        if (u.mustChangePassword && !ALLOWED_BEFORE_PASSWORD_CHANGE.contains(req.getRequestURI())) {
                            json(res, 403, "Please change your password before continuing.");
                            return;
                        }
                        var auth = new UsernamePasswordAuthenticationToken(u.username, null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + u.role.name())));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                } catch (Exception e) {
                    SecurityContextHolder.clearContext(); // invalid or expired token: treated as signed out
                }
            }
            chain.doFilter(req, res);
        }
    }
}
