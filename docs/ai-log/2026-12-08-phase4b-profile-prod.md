# Phase 4b: production profile and user profile (2026-12-08)

Branch: `feat/phase4b-profile-prod`

## What changed

- **Production profile:** `application-prod.properties` turns off Swagger, OpenAPI and static resources, and exposes only Actuator `health`. `ProductionChecks` stops the start on a bad setting.
- **Security headers:** `SecurityHeaders` sets them on every response that reaches the application. HSTS is sent in prod only.
- **Profile:** new `GET` and `PATCH /api/users/me`.
- **Password change:** new `PATCH /api/users/me/password`.
- **Database (V9):** `users.display_name`, `refresh_token_families.public_id`, the `PASSWORD_CHANGE` audit action, and `UPDATE` on three `users` columns for the application role.
- **API spec:** `docs/openapi.json` is regenerated.

## Dependency added

`spring-boot-starter-actuator`, version managed by Spring Boot. The application already had Actuator settings, but without the library there was no health endpoint.

## API changes for clients

- `GET /api/users/me` returns `username`, `email`, `role` and `displayName` (null until set). `GET /api/auth/me` is unchanged.
- `PATCH /api/users/me` takes `displayName`. Other fields are ignored.
- `PATCH /api/users/me/password` takes `currentPassword` and `newPassword` and returns 204.
- A wrong current password is 401 `INVALID_CREDENTIALS`. It must not be treated as the end of the session.
- CORS now allows `PATCH`.
- `GET /actuator/health` is public and returns only the status.

## Running in production

- Set `SPRING_PROFILES_ACTIVE=prod`.
- `DB_URL`, `DB_PASSWORD`, `DB_APP_PASSWORD` and `JWT_SECRET` are required. `DB_URL` must include `logServerErrorDetail=false`.
- The refresh cookie is always `Secure`. Overriding it to false stops the start.

## Decisions

### Headers

- `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, and a CSP that allows nothing.
- Swagger UI has its own looser CSP, and only where Swagger UI is enabled.
- HSTS is one year with `includeSubDomains`, sent on plain HTTP too, so it works behind a proxy that ends TLS.
- Requests refused by Spring Security's firewall get the headers through a separate handler.

### Profile

- Display names are trimmed and normalized to NFC. The limit is 100 code points.
- Control and invisible characters are rejected, so names cannot disguise themselves.

### Password change

- Access tokens carry a `sid` claim, a random ID of the login. The refresh cookie is not sent to this path, so the claim is how the current session is recognised.
- A token without `sid` (issued before this change) ends all sessions.
- Login and password change lock the user row, so a login with the old password cannot leave a session behind.
- The limit is 5 attempts per 15 minutes per user.
- Successes and failures are audited. Display name changes are not.

## Verification

- `./mvnw verify`: 174 tests passed.
- The packaged jar was run against a temporary database for the production profile step: prod refused to start without `JWT_SECRET` or with a non-Secure cookie, and Swagger UI rendered in headless Edge outside prod. This was before the profile endpoints were added.
- With the password-hash recheck removed from login, the login race test failed. With the row lock removed from password change, the simultaneous-change test failed.
- The application was not started against the local database in this phase.

## Open issues

- **After a password change, access tokens already issued to other sessions keep working until they expire (15 minutes by default).** They can no longer refresh.
- Requests rejected by Tomcat itself, before they reach the application, do not get the security headers.
- Behind a reverse proxy, `server.forward-headers-strategy` must still be set, or all users share one IP limit.
- The database user names (`postgres` for migrations, `ewallet_app`) are still fixed in `application.properties`.
- Display names reject the zero-width joiner, so compound emoji such as family emoji are refused. Some scripts also use invisible joiners.
- The frontend does not use the profile endpoints yet, and its copy of the spec has to be updated.
