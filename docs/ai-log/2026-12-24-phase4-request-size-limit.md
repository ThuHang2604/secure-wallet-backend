# Phase 4 (part): request size limit (2026-12-24)

Branch: `claude/project-thread-qsivh0-body-limit`

## What changed

- **`RequestSizeFilter`:** new. A request body over 16 KB is refused with 413 and the new error code `PAYLOAD_TOO_LARGE`. The size is `app.max-request-body`.
- **`SecurityConfig`:** the filter runs after the rate limits, so oversized requests are counted too.
- **`SwaggerConfig`:** every endpoint that takes a body documents the 413. `docs/openapi.json` is regenerated.
- **`docs/owasp-matrix.md`:** also covers the script policy (CSP) that the web app gets in its own pull request.

## Why

Tomcat limits form posts only. A JSON body of any size was read into memory, also on login and registration, which anyone can call.

## Decisions

- 16 KB: the largest real request, a transfer with a long note, is under 3 KB.
- A body that does not declare its length is read up to the limit first. Trusting the header alone would let such a body through.
- No new dependency or migration.

OWASP: A10:2025 Mishandling of Exceptional Conditions, API4:2023 Unrestricted Resource Consumption.

## Verification

- `./mvnw -B test`: 238 tests passed.
- This version ran with the web app and its new CSP in a browser: the 8 E2E tests passed.

## Open issues

- Database queries have no time limit, and no test covers a database that is down.
