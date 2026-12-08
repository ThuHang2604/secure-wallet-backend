# Phase 1: auth hardening (2026-12-08)

Branch: `feat/phase1-auth-hardening`

## What changed

- **Errors:** every error has `{timestamp, status, code, message, path, requestId}`, including 404, 405, 415 and 500. Codes are defined in `ErrorCode`.
- **Request IDs:** `X-Request-Id` is accepted when safe, otherwise generated, returned in the response and added to log lines.
- **Statuses:** failed login is 401 `INVALID_CREDENTIALS`. Duplicate username or email is 409 `CONFLICT`.
- **Accounts:** emails are trimmed and lowercased (V2). Usernames are unique ignoring case (V3), trimmed and limited to `A-Z a-z 0-9 . _ -`, 3 to 50 characters.
- **JWT:** HS256 only. `iss`, `aud` and an expiry are required. Lifetime defaults to 15 minutes (`JWT_ACCESS_TOKEN_TTL`). Startup fails if `JWT_SECRET` is under 32 bytes.
- **CORS:** only origins in `CORS_ALLOWED_ORIGINS` may call the API from a browser, with `GET` and `POST` and the `Authorization`, `Content-Type` and `X-Request-Id` headers. `X-Request-Id` is exposed.
- **API docs:** OpenAPI lists the error schema, all codes and each endpoint's status codes. Endpoints declare errors with `@ApiErrors`.
- **Tests:** token attacks, validation, roles, disabled accounts, migrations, CORS and the API document.

## API changes for clients

- Handle errors by `code`. `message` is English and may change.
- Everyone has to log in again: older tokens lack `iss` and `aud`.
- Do not send a token to register or login: an invalid or expired one gets 401 there too.

## Decisions

- 500 logs hold exception types and stack frames but no messages, which can contain user data. `logServerErrorDetail=false` keeps row values out of database errors.
- `INVALID_CREDENTIALS` is separate from `UNAUTHENTICATED`, so a client can tell a wrong password from an expired session. A disabled account looks like a wrong password at login.
- Framework statuses without their own code map to `BAD_REQUEST` (4xx) or `INTERNAL_ERROR` (5xx), so the set of codes stays closed.
- V2 and V3 stop without changing data if two accounts differ only by case (V2 also ignores surrounding spaces).
- Existing usernames that break the new character rule are kept.
- Production should keep 15-minute tokens until refresh tokens arrive in Phase 4. Local development may use longer ones.
- Maven runs tests from `target/`, so a developer's `.env` cannot change test results.
- With no origins configured, cross-origin requests are refused. `*` or a malformed origin stops startup. Cookies are not allowed.
- A refused origin gets 403 `ACCESS_DENIED` in the usual error format.
- No dependencies were added.

## Verification

- `./mvnw clean verify`: 34 tests passed.
- The application was not started against the local database in this phase. V2 and V3 run at its next start. Read-only checks found no rows that would stop them.

## Open issues

- No refresh token: users log in again when the access token expires (Phase 4).
- No rate limiting on login.
- Registration (409) and login timing can reveal registered emails.
- Requests that Tomcat rejects before they reach the application may not use the error format (not tested).
- Tests started from an IDE with the project root as working directory still read `.env`.
- Baselining does not compare an existing schema with V1.
