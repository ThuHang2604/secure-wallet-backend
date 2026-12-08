# Phase 2: wallet (2026-12-08)

Branch: `feat/phase2-wallet`

## What changed

- **Wallets:** new `wallets` table (V4). Every user has one VND wallet with a public UUID, a balance, a status (`ACTIVE` or `LOCKED`) and a version for optimistic locking.
- **Registration:** the user and the wallet are inserted in one transaction. V4 creates wallets for existing users.
- **API:** `GET /api/wallets` and `GET /api/wallets/{publicId}` return `id`, `currency`, `balance` and `status`.
- **Current user:** `GET /api/auth/me` no longer returns the internal database id.
- **API docs:** OpenAPI covers both wallet endpoints and the changed current-user response.
- **API spec:** `docs/openapi.json` is a committed copy of the API document, and a test fails when it is out of date.
- **Tests:** wallet creation and rollback, backfill, database constraints, ownership, authentication, invalid ids, balance format and the API document.

## API changes for clients

- `GET /api/auth/me` returns only `username`, `email` and `role`. A client that reads `id` must stop.
- `balance` is a string holding a whole number of dong, such as `"150000"`.

## Decisions

- One VND wallet per user, created automatically with balance 0. Disabled and admin accounts have one too.
- Another user's wallet returns the same 404 as a missing one. The owner is part of the database lookup.
- VND has no minor unit. The response never rounds: a stored fraction makes the request fail.
- The database enforces one wallet per user, a non-negative balance, and the allowed currencies and statuses.
- Registration uses a programmatic transaction so that the duplicate check after a failed insert runs after the rollback.
- `Wallet` has no setters. Later changes to balance or status should go through methods that enforce the rules.
- The committed spec has no `servers` entry, which would hold a random test port. After an API change, regenerate it with `./mvnw test -Dtest=OpenApiSpecFileTest -Dopenapi.update=true` (quote the `-D` arguments in PowerShell).
- No dependencies were added.

## Verification

- `./mvnw clean verify`: 47 tests passed.
- The application was not started against the local database in this phase.

## Open issues

- For Phase 3: amounts must be whole numbers. Validate them on input and add a migration with `CHECK (balance = trunc(balance))`; the column is `NUMERIC(19,2)` and still accepts fractions.
- Nothing changes a balance or locks a wallet yet.
- The frontend keeps its own copy of the spec, which no check compares with this one.
