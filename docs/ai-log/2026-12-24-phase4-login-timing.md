# Phase 4 (part): login takes as long for an unknown email (2026-12-24)

Branch: `claude/project-thread-qsivh0-login-timing`

## What changed

- **`AuthServiceImpl`:** a login with an unknown email now checks the password against a hash that belongs to no account, and then fails as before.

## Why

The message was already the same as for a wrong password, but the BCrypt check was skipped, so the answer came sooner and told which emails have an account. Median of 30 local requests:

| | Known email | Unknown email |
|---|---|---|
| Before | 105 ms | 13 ms |
| After | 104 ms | 104 ms |

## Decisions

- The hash is made at startup by the same encoder, so it keeps the right cost if the cost is ever raised.
- The test checks that the comparison runs against a real BCrypt hash. It does not measure time, which would fail at random in CI.

OWASP: A07:2025 Authentication Failures, API2:2023 Broken Authentication.

## Open issues

- Registration still says when an email is taken. It is limited to 5 requests an hour per address.
