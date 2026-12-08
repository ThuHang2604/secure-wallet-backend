# Phase 3: transaction history and audit log (2026-12-08)

Branch: `feat/phase3-history-audit`

## What changed

- **History:** `GET /api/transactions` lists the caller's top-ups, sent and received transfers, newest first. `GET /api/transactions/{id}` returns one.
- **Audit log:** new append-only `audit_events` table (V6) recording register, login, top-up and transfer, with actor, action, outcome, request ID, time and, for a successful money action, the transaction reference.
- **API spec:** `docs/openapi.json` is regenerated.
- **Housekeeping:** JVM crash logs (`hs_err_pid*.log`) are ignored by git.
- **Tests:** ownership, both sides of a transfer, paging, filtering and bad parameters; audit records, atomicity and append-only enforcement.

## API changes for clients

- `GET /api/transactions` takes `type` (`TOP_UP` or `TRANSFER`, optional), `page` (from 0) and `size` (default 20, at most 50). It returns `items`, `page`, `size`, `totalItems` and `totalPages`.
- Each item has `id`, `reference`, `type`, `direction` (`IN` or `OUT`), `amount`, `counterpartyUsername`, `note`, `status`, `createdAt` and `balanceAfter`. `counterpartyUsername` and `note` can be `null`.
- A transaction the caller is not part of returns 404, like a missing one.

## Decisions

- History is read from the caller's own ledger entries, so ownership is part of the query.
- A `size` over 50 is refused, not reduced.
- The recipient of a transfer sees the sender's note.
- The audit actor is the user id, never the typed email. It is empty for a login with an unknown email and for a failed registration.
- A success record is written in the same database transaction as the change, so neither exists without the other.
- A failed money action is recorded after its rollback. If that write fails, it is logged and the caller still gets the original error.
- Idempotent retries are not recorded again. Requests refused by input validation or authentication are not recorded.
- No dependencies were added.

## Verification

- `./mvnw verify`: 112 tests passed.
- The development machine ran short of memory, so the final runs used a smaller JVM heap, set through environment variables only.

## Open issues

- A local database that applied V6 before `transaction_reference` was added fails Flyway's checksum check. Drop `audit_events` and `reject_audit_change()` and delete the version 6 row from `flyway_schema_history`; the next start applies V6 again.
- For Phase 4: connect as a least-privilege database role, so the append-only triggers cannot be bypassed.
- Nothing reads the audit log through the API, and it has no retention rule.
- The request ID can be chosen by the client, so it is not proof of which request was which.
- Failed logins add a row each and are not rate limited.
- History pages use offsets: a new transaction shifts items between pages.
- The frontend's copy of the spec still has to be updated.
