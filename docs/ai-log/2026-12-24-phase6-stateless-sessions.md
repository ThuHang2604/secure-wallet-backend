# Phase 6 (part): refused requests no longer start a session (2026-12-24)

Branch: `claude/project-thread-4jmv5w`

## What changed

- **`SecurityConfig`:** the session policy is now `STATELESS`.

## Why

Every request without a valid token got a 401 and also a new server-side session with a `JSESSIONID` cookie. The cookie never gave access to anything, but each session stayed in memory for 30 minutes, and anyone can send such requests.

## Decisions

- Login, refresh and logout are unchanged. They use the access token and the `refresh_token` cookie, not a server-side session.
- No new dependency, setting or migration. `docs/openapi.json` is unchanged.

OWASP: A02:2025 Security Misconfiguration, API4:2023 Unrestricted Resource Consumption.

## Verification

- The new test in `SecurityHeadersIntegrationTest` failed before the fix (a `JSESSIONID` was set) and passes after it.
- All 40 test classes were run: 231 tests passed.
- The packaged jar was run against a temporary database with the frontend in a browser: login, reload (refresh), top-up and transfer worked, and a request without a token set no cookie.

## Open issues

- To be checked on the live demo after the deploy.
