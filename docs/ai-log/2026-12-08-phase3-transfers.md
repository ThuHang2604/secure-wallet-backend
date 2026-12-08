# Phase 3: transfers (2026-12-08)

Branch: `feat/phase3-transfers`

## What changed

- **Ledger:** new `transactions` and `ledger_entries` tables (V5). The ledger is append-only, and wallets and amounts must be whole numbers.
- **Top-up:** `POST /api/wallets/{publicId}/top-ups` adds simulated money, up to 10,000,000 VND each and 50,000,000 VND per user per day.
- **Transfer:** `POST /api/transfers` sends money to a username, up to 20,000,000 VND each.
- **Idempotency:** both endpoints require `Idempotency-Key`. A retry returns the first result; the same key with a different request is refused.
- **Tests:** unit tests for each rule; integration tests for failures, retries, concurrency and rollback.
- **API spec:** `docs/openapi.json` is regenerated and copied to the frontend.

## API changes for clients

- Both new endpoints return `transactionId`, `reference`, `status`, `amount` and `balanceAfter`.
- Amounts are whole dong. Requests take a string or a JSON integer; responses use strings.
- `Idempotency-Key` is 1-100 characters of `A-Z a-z 0-9 . _ : -`. Use a new one for each operation and the same one when retrying it.
- New error codes: `IDEMPOTENCY_CONFLICT` (409), and `INSUFFICIENT_FUNDS`, `WALLET_LOCKED`, `LIMIT_EXCEEDED`, `DAILY_LIMIT_EXCEEDED`, `RECIPIENT_NOT_FOUND`, `SAME_WALLET`, `CURRENCY_MISMATCH` (all 422).

## Decisions

- Wallets are locked with `SELECT ... FOR UPDATE`, lower id first. The query is native because Hibernate's pessimistic lock is `FOR NO KEY UPDATE` on PostgreSQL.
- A refused request writes nothing, so there are no `FAILED` rows and the key can be used again.
- A retry returns the first result even if the request would be refused now.
- `transactions` stores a hash of the request to compare retries, and the optional transfer note.
- A database trigger rejects `UPDATE`, `DELETE` and `TRUNCATE` on the ledger.
- The daily top-up limit resets at midnight in Vietnam. The limits and the zone are `app.limits.*` properties.
- A locked wallet can neither be topped up, send nor receive.
- A disabled account cannot receive money and looks the same as an unknown username.
- `Idempotency-Key` is an allowed CORS header.
- No dependencies were added.

## Verification

- `./mvnw verify`: 98 tests passed.
- The concurrency and rollback tests were checked by breaking the transfer code on purpose (no lock order, no row lock, no database transaction). Each break made them fail.
- The application was not started against the local database in this phase.

## Open issues

- For Phase 4: the app should connect to the database as a least-privilege role, not as a superuser, so the append-only trigger on `ledger_entries` cannot be bypassed.
- For Phase 4: rate limit transfers. `RECIPIENT_NOT_FOUND` and `WALLET_LOCKED` let a logged-in user test which usernames exist and which wallets are locked.
- The amount columns are `NUMERIC(19,2)`, which rounds to two decimals before the whole-number check. A direct SQL write of `100.001` is stored as `100.00`. The API refuses fractions.
- Retries are serialised by the lock on the user's only wallet. Before users can have several wallets, handle two requests with one key on different wallets.
- No endpoint lists transactions or returns the note.
- `PENDING`, `FAILED` and `REVERSED` are not used yet, and only SQL can lock a wallet.
- There is no daily limit on transfers.
- The frontend keeps its own copy of the spec, which no check compares with this one.
