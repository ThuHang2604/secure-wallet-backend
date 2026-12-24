# Phase 4 (part): daily transfer limit (2026-12-24)

Branch: `claude/project-thread-qsivh0-daily-limit`

## What changed

- **`TransferServiceImpl`:** a user can send at most 10,000,000 VND a day in total. Above that the transfer is refused with `DAILY_LIMIT_EXCEEDED`, a code that already existed for top-ups.
- **`application.properties`:** the amount is `app.limits.transfer-daily-max`.
- **`MoneyLimits`:** works out when the day began, for both transfers and top-ups. `TopUpServiceImpl` had that code before.

## Decisions

- 10,000,000 VND was chosen by the project owner.
- The day starts at midnight in Vietnam, as for top-ups. Received money does not count.
- The total is read while the sender's wallet is locked, so simultaneous transfers cannot pass the limit together.
- A retry with the same key still returns the first result, even when the limit has been reached since.

OWASP: A06:2025 Insecure Design, API6:2023 Unrestricted Access to Sensitive Business Flows.

## Open issues

- The limit for one transfer is still 20,000,000 VND, which the daily limit now makes unreachable. An amount between the two is refused with `DAILY_LIMIT_EXCEEDED`.
- The web app shows its existing message for this code, but does not show how much is left for the day.
