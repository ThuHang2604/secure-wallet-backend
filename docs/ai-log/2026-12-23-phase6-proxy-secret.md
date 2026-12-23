# Phase 6 (part): refuse requests that go around the proxy (2026-12-23)

Branch: `claude/project-thread-fnaq89`

## What changed

- **`ProxySecretFilter`:** in the prod profile every request must carry the header `X-Proxy-Secret` with the value of `PROXY_SECRET`. Otherwise it gets 403 `ACCESS_DENIED`. Only `GET /actuator/health` is exempt, because the host calls it directly.
- **`ProductionChecks`:** the prod profile does not start without `PROXY_SECRET`.
- The earlier container log said that the login limit per account does not depend on the address. That was wrong and is corrected.

## Why

The deployed backend trusts `X-Forwarded-For`, and Render keeps a value that the client sends. On the live demo, 45 refresh requests with one invented address got 15 answers of 429, and changing the address gave a fresh limit. The login limits were open to the same trick, so passwords could be guessed without a limit.

OWASP: API2:2023 Broken Authentication, API4:2023 Unrestricted Resource Consumption, A07:2025 Authentication Failures.

## Decisions

- Vercel adds the secret header to each request it forwards, and states in its documentation that it sends the visitor's address in `X-Forwarded-For`. With direct calls refused, that address can be trusted.
- The filter runs before CORS, authentication and the rate limits, so a refused request costs almost nothing.
- The comparison takes constant time. The secret is never logged.
- Outside prod the check is off unless `PROXY_SECRET` is set, so local development does not change.
- No new dependency and no migration.

## Rollout

Set `PROXY_SECRET` in Vercel and deploy the frontend first, then set the same value in Render and deploy the backend. In this order the demo keeps working throughout.

## Verification

- `mvn verify`: 196 tests passed.
- The new test fails without the filter: a direct request with a valid token is answered instead of refused.

## Open issues

- To be checked on the live demo after the rollout: a direct call is refused, and an invented `X-Forwarded-For` sent through Vercel does not give a fresh limit.
