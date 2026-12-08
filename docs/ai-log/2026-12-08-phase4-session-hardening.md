# Phase 4: session hardening (2026-12-08)

Branch: `feat/phase4-session-hardening`

## What changed

- **Refresh tokens (V7):** login also sets a `refresh_token` cookie. New `POST /api/auth/refresh` and `POST /api/auth/logout`.
- **Rate limiting:** login, register, refresh and transfer return 429 `RATE_LIMITED` with `Retry-After`.
- **Database role (V8):** the application connects as `ewallet_app`, which owns nothing. Flyway still migrates as `postgres`.
- **API spec:** `docs/openapi.json` is regenerated.
- **Tests:** rotation, reuse, expiry, logout, cross-origin refusal, each rate limit, and the exact database grants.

## API changes for clients

- On `UNAUTHENTICATED`, call `POST /api/auth/refresh` once, and send the user to login if it fails. It returns the same body as login.
- Never run two refreshes at the same time, including from two tabs: the second one looks like reuse and ends the session.
- A browser on another origin must send login, refresh and logout with `credentials: 'include'`.
- `POST /api/auth/logout` returns 204 and clears the cookie.
- On 429, wait the number of seconds in `Retry-After`.

## Local setup

- Add `DB_APP_PASSWORD` and `REFRESH_COOKIE_SECURE=false` to `.env` (see `.env.example`).
- Run `docker compose up -d`. It creates the role, on an existing volume too. Then start the application.

## Decisions

### Refresh tokens

- The token is 32 random bytes. Only its SHA-256 hash is stored.
- A token lasts 7 days and a login can be refreshed for at most 30 days.
- Each login is a token family. Rotation, reuse and logout lock the family row, so a revocation and a rotation cannot overlap.
- The cookie is `HttpOnly`, `SameSite=Strict`, `Path=/api/auth`, and `Secure` unless configured off.
- No CSRF token: only refresh and logout act on the cookie, `SameSite=Strict` stops other sites, and the CORS filter refuses origins that are not allowed.
- CORS credentials are allowed on login, refresh and logout only.
- The JWT filter skips refresh and logout, so an expired access token cannot block them.
- Logout and reuse detection are audited. Routine refreshes are not.

### Rate limiting

- Own in-memory token bucket, so no dependency was added.
- Defaults: login 5 a minute per IP and email and 20 a minute per IP, register 5 an hour per IP, refresh 30 a minute per IP, transfer 10 a minute per user.
- The IP is the connection's address. `X-Forwarded-For` is not trusted. IPv6 clients are counted by /64.
- Refused requests are not audited.
- `APP_RATE_LIMIT_REGISTER_PER_IP_REQUESTS` raises the registration limit for local development.

### Database role

- `docker/db/create-app-role.sh` creates the role. Docker Compose and the tests run the same script.
- The role can `SELECT` and `INSERT`, and `UPDATE` only the columns the code changes. It cannot `DELETE` anything.
- A new table needs its own grant in a migration.
- `logServerErrorDetail=false` moved into the JDBC URL, because Flyway now has its own connection.

No dependencies were added.

## Verification

- `./mvnw verify`: 145 tests passed.
- With the family lock removed, the simultaneous-refresh test failed.
- In a separate Compose project, the application refused to start without the role. After the role was created it applied V8, and register, login, top-up, transfer, history, refresh and logout succeeded as `ewallet_app`.
- During development, one test run with faulty test configuration tried to connect to the local database. The login was refused.
- The application was not started against the local database in this phase.

## Open issues

- Replaying an old token while the current one is being rotated is covered by the family lock design, not by a reliable test: the test for it still passed with the lock removed.
- Migrations still run with the owner password, which the application process holds. The limited role protects against SQL injection, not against someone who takes over the process. Running migrations as a separate step would fix this.
- The owner is the `postgres` superuser.
- Rate limit counts are per instance and reset on restart.
- The limiter keeps at most 100,000 buckets and drops the least recently used, so a very large flood could reset some counts.
- Guessing one password from many IPs is not stopped.
- Behind a reverse proxy, `server.forward-headers-strategy` must be set, or all users share one IP limit.
- An access token keeps working after logout or reuse detection until it expires (15 minutes by default).
- Used and expired refresh tokens are never deleted.
- In production the frontend and the API must be on the same site, or the browser will not send the cookie.
- The frontend does not refresh or log out through the API yet, and its copy of the spec has to be updated.
