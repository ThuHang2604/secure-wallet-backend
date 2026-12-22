# Phase 4c, part A: admin lock and unlock (2026-12-22)

Branch: `feat/phase4c-admin`

## What changed

- **Audit groundwork (V10):** `audit_events.target_user_id` and `reason`, four admin actions, and checks that every admin action has a reason and every successful one a target. The application role may now update `users.is_active`.
- **Login race fixed:** login now also checks `isActive` on the locked user row, so an account locked between the first check and the row lock gets no session.
- **Lock and unlock a user:** `POST /api/admin/users/{id}/lock` and `/unlock`.
- **Lock and unlock a wallet:** `POST /api/admin/wallets/{walletId}/lock` and `/unlock`. `Wallet` has new `lock()` and `unlock()` methods.
- **New error codes:** `ADMIN_TARGET` (422) and `STATE_UNCHANGED` (409).
- **API spec:** `docs/openapi.json` is regenerated.

## API changes for clients

- All four endpoints take `{"reason": "..."}` and return 204. The reason is required, trimmed, single-line and at most 200 characters.
- `{id}` is the numeric user ID. `{walletId}` is the wallet's public UUID.
- Only accounts with role `USER`, and their wallets, can be locked or unlocked. Anything else is `ADMIN_TARGET`, including the admin's own account.
- Locking something already locked, or unlocking something not locked, is `STATE_UNCHANGED`.
- A locked user cannot log in, and their access tokens are refused. A locked wallet refuses top-ups, sending and receiving with `WALLET_LOCKED`. Its owner can still log in and read it.

## Decisions

- Locking a user revokes all their refresh token families in the same transaction. Unlocking restores none: the user logs in again.
- The target row is locked before any check. Wallets use the same row lock as transfers and top-ups, so a lock cannot interleave with moving money.
- A repeated lock is an error, not a silent success, so the audit log never records a change that did not happen.
- A success and its audit record commit together. If the record cannot be written, nothing changes.
- A refusal is recorded after the rollback, with the target if one was found. For an unknown ID the target is null, because the column has a foreign key.
- For a wallet, the audit target is its owner.
- Requests refused by validation or by the role check are not recorded as admin actions. Reads are not audited.
- The acting admin comes from the access token, never from the request body. Extra body fields are ignored.

## Verification

- `./mvnw verify`: 186 tests passed.
- The new login race unit test failed before the fix, because a session was started for the locked user, and passed after it.
- `AdminLockIntegrationTest` (10 tests) covers:
  - 401 and 403
  - sessions after a lock and after an unlock
  - other users' sessions
  - each refusal and its audit record
  - reason validation
  - extra body fields
  - two simultaneous locks
  - a failed audit write
  - money movement while a wallet is locked
- The regenerated spec differs from the previous one only by the four endpoints, the request schema and the two error codes.
- The application was not started outside the tests in this phase.

## Open issues

- **Part B:** user list and transaction lookup for admins.
- **Part C:** audit log view for admins.
- `GET /api/admin/dashboard` is still a placeholder.
- **An access token issued before a lock works again after an unlock, until it expires (15 minutes by default).** The access token filter checks only that the account is active, not whether the session was revoked. Refresh tokens stay revoked.
- There is still no API to create or demote admins. Roles are set in the database.
- The frontend has no admin screens, and its copy of the spec has to be updated.
