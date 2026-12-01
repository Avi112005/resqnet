# ResQNet security review

This review covers the REST controllers, the database access, the frontend, authentication, and the dependencies of all three parts.
Every fix below has an automated test.

## 1. Summary

| # | Finding | Severity | Status |
|---|---|---|---|
| 1 | Spring Boot 3.4.5 pulled in 16 libraries with published vulnerabilities, including **critical** ones in Tomcat and Spring Security and **high** ones in Jackson and the PostgreSQL driver | Critical | **Fixed:** Spring Boot 3.5.16 plus pinned patch versions |
| 2 | The JWT signing key had a publicly known default value. A deployment without `JWT_SECRET` would let anyone forge an admin token | Critical (if misconfigured) | **Fixed:** there is no default; a random key is used if it is missing; the live site refuses to start without one |
| 3 | The AI service had no authentication. On a public host anyone could call `/retrain` (poisoning the model) or switch model versions | High | **Fixed:** a shared `X-Service-Token` is required, compared in constant time |
| 4 | Default admin password on a live site: someone else could sign in first with `admin@123` | High (if misconfigured) | **Fixed:** the live site refuses to start with the default; the first sign-in still forces a new password |
| 5 | React Router 6.28.0 has advisories for XSS via open redirect | High (npm audit) | **Fixed:** React Router 7.18.7 |
| 6 | Flask 3.0.3 has advisory PYSEC-2026-2151 | Moderate | **Fixed:** Flask 3.1.3 |
| 7 | Tokens stayed valid after a password change, password reset or account disable (up to 8 hours) | Medium | **Fixed:** each token carries a token version; those events increase it and old tokens are rejected at once |
| 8 | No protection against password guessing | Medium | **Fixed:** 5 failures lock that username for 15 minutes (HTTP 429) |
| 9 | CSV export: a cell starting with `=`, `+`, `-` or `@` is run as a formula by Excel (CSV injection) | Medium | **Fixed:** such cells start with `'` and are always quoted |
| 10 | Usernames could be found by timing: unknown usernames answered faster | Low | **Fixed:** a hash is always compared, so both cases take the same time |
| 11 | Passwords over 72 bytes caused a server error (BCrypt limit) | Low | **Fixed:** a clear 400 response |
| 12 | Invisible and control characters (zero-width characters, right-to-left overrides) could be stored in names and notes | Low | **Fixed:** removed on input (`TextSanitizer`) |
| 13 | No browser security headers (Content-Security-Policy and others) | Low | **Fixed:** set on the API, the AI service and the Vercel site |
| 14 | Vite / esbuild dev-server advisory | Moderate (development only) | **Fixed:** Vite 6.4.6 |
| 15 | Found while testing the fixes: a start with insecure settings wrote the default admin account to the database **before** the security check stopped it, so the next correct start kept `admin@123` | High (if misconfigured) | **Fixed:** the check runs before any data is written. The AI container now exits on such errors (`gunicorn --preload`) instead of restarting workers forever |
| — | SQL injection | — | **None found**; see section 2 |
| — | Stored or reflected XSS in the app | — | **None found**; see section 3 |

## 2. SQL injection

**Method:** I searched the whole backend for every way SQL can be built: `@Query`, `nativeQuery`, `createQuery`, `createNativeQuery`, `EntityManager`, `JdbcTemplate`, `Statement`, and strings joined into SQL. I also reviewed every repository method and every controller parameter.

**Result: no injectable code path.**
- **Repositories:** all database access goes through Spring Data JPA repository methods such as `findByUsername` and `findByIncidentIdOrderByAllocatedAtDescIdDesc`. Hibernate turns these into `PreparedStatement`s with bound parameters, so user input is never placed into SQL text.
- **Raw SQL:** there is none: no native queries and no string-built queries anywhere.
- **Path and query parameters:** these are typed (`long id`, `int version`), so `/api/incidents/1;DROP` is rejected with a 400. The `district` filter is compared in Java, not in SQL.
- **Request bodies:** they bind to immutable DTO records with Bean Validation, never directly to entities, so mass assignment is not possible.
- **The AI service** has no database. Its model files are loaded only from folders it wrote itself; the version number in the address is an integer, so path traversal is not possible.

**Test:** `injectionAttemptsAreStoredAsPlainTextAndNeverExecuted` sends `Bhuj'; DROP TABLE incidents; --` and `x' OR '1'='1`. It checks that the first is stored as plain text, the second matches nothing, and all incidents are still there.

## 3. XSS

**Method:** I searched the frontend for `dangerouslySetInnerHTML`, `innerHTML`, `insertAdjacentHTML`, `document.write`, `eval`, `new Function` and `javascript:` links, and checked every place where data is displayed.

**Result: no XSS path.** React escapes every value it renders, and the app never sets raw HTML. The test above stores `<img src=x onerror=alert(1)>` and `<script>alert(1)</script>`; both are shown as text and nothing runs (also checked in the browser).

**Approach:** values are stored as plain text and escaped when they are shown. HTML-escaping before storing was deliberately **not** done: it corrupts data (for example `&amp;` in names) and does not protect other places the data goes. Instead there are these layers:
- **`TextSanitizer`** (backend):
  - Unicode is normalised (NFC).
  - Control characters, zero-width and other invisible characters, right-to-left overrides and private-use characters are removed.
  - Single-line fields become one line.
  - This applies to areas, notes, reasons and resource names. Usernames are restricted to `[a-z0-9._-]`.
- **Content-Security-Policy:**
  - **Vercel site (`frontend/vercel.json`):** `script-src 'self'`, `object-src 'none'`, `frame-ancestors 'none'`, and connections only to itself and `*.onrender.com`. Even if an XSS bug appeared later, injected scripts could not run or send data elsewhere.
  - **API:** `default-src 'none'; frame-ancestors 'none'`.
  - **Both:** `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, and HSTS on Vercel.
- **CSV export** (`Allocations.jsx`): cells starting with `= + - @`, tab or carriage return are prefixed with `'`, and quotes are doubled.
- **Error messages** are written as JSON with a JSON library, and Spring never sends stack traces or exception text (`server.error.*`).

## 4. Authentication review

### What is a library and what was custom

| Part | Implementation | Custom? |
|---|---|---|
| Password hashing | Spring Security `DelegatingPasswordEncoder` with **BCrypt** (cost 10, random salt). Hashes are stored as `{bcrypt}…`, so a stronger algorithm can be adopted later without breaking old passwords | **No**: a standard library |
| Token signing and verification | **jjwt 0.12.7**, HMAC-SHA256, expiry 8 hours | **No**: a standard library; no hand-written cryptography |
| Session lifecycle | Login endpoint, token version (revocation), forced password change, login throttling, role checks per request | **Yes**: application code built on Spring Security |
| User store | `users` table (username, BCrypt hash, role, district, active, token version) | **Yes** |

No cryptography is hand-written. The custom part is the **session and user management around it**. It has now been hardened:
- **Revocation:** password change, reset or disabling an account ends all earlier tokens at once. The change-password response carries a new token.
- **Account state checked on every request:** a disabled or changed account loses access immediately.
- **Guessing and timing:** login throttling, the same response time for unknown users, and a clear error for passwords over 72 bytes.
- **No CSRF exposure:** the token travels in the `Authorization` header, never in a cookie.
- **CORS:** only the configured site may call the API.

### Known limits of the current design

- **Where the token is kept:** in `sessionStorage`, so it is readable by script on the page. Mitigations: there is no XSS path, a strict CSP is in place, and the token expires after 8 hours.

  An `httpOnly` cookie isn't practical here. The frontend (Vercel) and the API (Render) are different sites, and browsers increasingly block third-party cookies.
- **Lockout state is in memory:** this is correct for one backend instance. Several instances would need a shared store.
- **Missing features:** no email verification, no "forgot password" email, no MFA and no refresh tokens. An admin resets passwords instead.

These are the gaps a managed identity service closes, hence the plan below.

## 5. Migration plan: Supabase Auth

**Recommendation:**
- **For the 2-day demo:** keep the current, hardened implementation.
- **If the system is used beyond the demo:** move identity to **Supabase Auth**. Supabase already hosts the database, and it adds:
  - email verification and "forgot password" emails;
  - MFA;
  - refresh tokens with rotation;
  - built-in rate limiting.

**Effort:** about 2–3 days.

**Phase 1: set up Supabase Auth**
1. In the dashboard, **Authentication → Providers → Email:** enable it, require email confirmation, and **turn off public sign-ups**. Only administrators create accounts.
2. **Authentication → Signing keys:** use an **asymmetric key (ES256/RS256)**. The backend then checks tokens with the public JWKS and never holds a secret.
3. Keep roles in a `profiles` table: `id uuid references auth.users`, `role`, `district`, `active`, and `must_change_password` if still wanted.
4. Add a **Custom Access Token Hook** that copies `role` and `district` from `profiles` into the token's claims.

**Phase 2: backend (Spring Boot) becomes a "resource server"**
1. Add `spring-boot-starter-oauth2-resource-server`.
2. Configure it with `spring.security.oauth2.resourceserver.jwt.issuer-uri=https://<project-ref>.supabase.co/auth/v1`, so Spring fetches the public keys and checks the signature, expiry and issuer itself.
3. Add a `JwtAuthenticationConverter` that maps the `role` claim to `ROLE_ADMIN` or `ROLE_FIELD_WORKER`. The `authorizeHttpRequests` rules stay as they are.
4. **Delete** `JwtService`, `LoginThrottle`, the `/api/auth/login` and `/api/auth/change-password` endpoints, the `password_hash` and `token_version` columns, and the `PasswordEncoder` bean.
5. Replace `reported_by`, `allocated_by` and similar fields with the Supabase user id plus a display name, or keep usernames as display names.
6. Keep the per-request check for `profiles.active` (or rely on Supabase "ban") so disabled users lose access at once.
7. **User administration:**
   - The Admin page calls new backend endpoints. They use the Supabase **Admin API** to invite users, disable them (`ban_duration`) and send password-reset emails.
   - The backend uses the **service-role key** for this. It stays only on the server, as a Render secret, and never goes to the browser.

**Phase 3: frontend**
1. Add `@supabase/supabase-js` and create the client with the project URL and the **anon (publishable) key**, which is safe to expose.
2. **Sign-in and sessions:**
   - Login uses `supabase.auth.signInWithPassword`.
   - Sign-out uses `supabase.auth.signOut`.
   - The library refreshes sessions and stores tokens itself.
3. **Passwords:** "Change password" uses `supabase.auth.updateUser({ password })`. Add a "Forgot password" link using `resetPasswordForEmail`.
4. The API client sends `Authorization: Bearer <session.access_token>` from `supabase.auth.getSession()`.

**Phase 4: move existing users**
1. **Create the accounts:** for each row of `users`, create a Supabase user through the Admin API, with email required. Supabase can import existing **BCrypt** hashes: remove the `{bcrypt}` prefix first. People then keep their passwords. Otherwise, send each user a password-reset email.
2. Create matching `profiles` rows with role, district and active.
3. Map the old usernames to the new user ids in the records that refer to users.

**Phase 5: switch over and check**
1. Deploy the new backend and frontend together. Old tokens become invalid automatically, so everyone signs in once.
2. **Tests:**
   - Replace the login tests with tests that use tokens signed by a test key: `spring-security-test`'s `jwt()` request post-processor.
   - Keep all role and authorization tests.
3. **Rollback plan:** keep the old tables until the new sign-in has run for a while.

## 6. Dependencies

Checked with `npm audit`, `pip-audit`, and the **OSV database** (`api.osv.dev`) for the full Maven dependency tree (75 packages).

### Backend (`backend/pom.xml`)
| Library | Before | After | Notes |
|---|---|---|---|
| Spring Boot | 3.4.5 | **3.5.16** | Moves Spring Framework to 6.2.19, Spring Security to 6.5.11 and Spring Data to 3.5.13 |
| Tomcat (embedded) | 10.1.40 | **10.1.62** (pinned) | Fixes the critical authorization and request-smuggling CVEs |
| Jackson | 2.18.3 | **2.21.9** (pinned) | Fixes deserialization and denial-of-service CVEs |
| PostgreSQL JDBC | 42.7.5 | **42.7.15** (pinned) | Fixes the authentication-downgrade and SCRAM denial-of-service CVEs |
| Log4j API | 2.24.3 | **2.25.6** (pinned) | |
| Logback | 1.5.18 | 1.5.34 (from Spring Boot) | |
| jjwt | 0.12.6 | **0.12.7** | Maintained; no known issues |

**Result: 74 of 75 packages have no known vulnerabilities.**

The remaining one is **spring-webmvc 6.2.19**. It has two advisories fixed only in Spring Framework 7: CVE-2026-47890 (Server-Sent Event fragment rendering) and CVE-2026-47884 (`XsltView`).
- **Neither feature is used:** searching the code for `SseEmitter`, `ServerSentEvent`, `XsltView` and `FragmentsRendering` finds nothing.
- **The real fix** is moving to **Spring Boot 4.x**, a major upgrade that also moves to Jackson 3 and Spring Security 7. It's recommended after the demo.

**Redundant in production:** the **H2** database is only for local runs and tests (the `h2` profile), but it ships in the production jar. It can move to a separate Maven profile or to the `test` scope if local H2 runs aren't needed.

### Frontend (`frontend/package.json`)
| Library | Before | After | Notes |
|---|---|---|---|
| react-router-dom | 6.28.0 | **7.18.7** | Fixes the open-redirect XSS advisories (GHSA-2w69-qvjg-hvjx, GHSA-2j2x-hqr9-3h42, GHSA-wrjc-x8rr-h8h6). The API used here is unchanged in v7 |
| vite | 5.4.11 | **6.4.6** | Fixes the esbuild dev-server advisory (GHSA-67mh-4wv8-2f99) |
| @vitejs/plugin-react | 4.3.4 | **4.7.0** | Supports Vite 6 |
| chart.js | 4.4.7 | **4.6.2** | |
| react / react-dom | 18.3.1 | 18.3.1 | Maintained, no advisories. React 19 is optional |

**Result: `npm audit` reports 0 vulnerabilities.**

### AI service (`ai-service/requirements.txt`)
| Library | Before | After | Notes |
|---|---|---|---|
| flask | 3.0.3 | **3.1.3** | Fixes PYSEC-2026-2151 |
| scikit-learn, pandas, numpy, scipy, joblib | unchanged | | Pinned to the versions the model was trained with. A saved model needs the same scikit-learn version. numpy 1.26 is an older line: moving to numpy 2.x means retraining and saving v1 again |
| gunicorn | 23.0.0 | 23.0.0 | No known issues; the current release is 27.x |

**Result: `pip-audit` reports no known vulnerabilities.**

### Re-running the checks
```powershell
cd frontend; npm audit
```
```powershell
pip-audit -r ai-service\requirements.txt
```
```powershell
cd backend; .\mvnw.cmd -q dependency:list -DincludeScope=runtime -DoutputFile=deps.txt
```
Then check the listed packages at https://osv.dev, or with the `osv-scanner` tool.

**Docker base images:** `eclipse-temurin:17-jre` and `python:3.11-slim` get OS security patches upstream, so rebuild and redeploy now and then to pick them up.
