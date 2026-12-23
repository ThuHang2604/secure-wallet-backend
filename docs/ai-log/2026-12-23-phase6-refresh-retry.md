# Phase 6 (part): a quick reload no longer ends the session (2026-12-23)

Branch: `claude/project-thread-fnaq89`

## What changed

- **`RefreshTokens`:** a refresh token that was used less than 10 seconds ago is taken for a retry and traded again, instead of ending the session as reuse.
- **`RefreshTokenRepository`:** each refresh marks every unused token of the session as used, so exactly one token stays usable. This replaces `RefreshToken.markUsed`.

## Why

Reloading the page twice quickly logged the user out. The first reload's refresh was done on the server, but the browser had cancelled it and never stored the new cookie. The second reload sent the old token, which looked like theft. This was seen on the live demo, where a slow start makes a second reload likely.

## Decisions

- The owner chose this over a wait in the frontend, which does not help while the server is starting.
- **The cost:** a stolen token can be used again within 10 seconds of its last use without being noticed at that moment. Whoever then holds the replaced token is detected at their next refresh after the 10 seconds, and the session ends. If they never refresh again, nothing is detected.
- The 10 seconds count from the first use. Retrying does not extend them.
- A closed session, an expired token and a disabled account are still refused within the 10 seconds.
- No migration and no new setting: the time is a constant in `RefreshTokens`.

OWASP: A07:2025 Authentication Failures, API2:2023 Broken Authentication.

## Verification

- Three new tests failed before the fix: a retry keeps the session, a token replaced by a retry counts as used, and simultaneous refreshes leave one usable token.
- The tests for theft detection still pass. They now move the time of use back 11 seconds first.
- `mvn verify`: 199 tests passed.

## Open issues

- The API description of `POST /api/auth/refresh` still says that an old token ends the session. That is safe advice for clients, and `docs/openapi.json` is being changed in another branch, so it is left for later.
- Accepted retries are not audited.
- To be checked on the live demo after the deploy: two quick reloads keep the session.
