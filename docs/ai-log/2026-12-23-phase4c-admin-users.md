# Phase 4c, part B: admin user list (2026-12-23)

Branch: `feat/phase4c-admin-users`

## What changed

- **Shared paging rules:** the page and size checks moved from `TransactionHistoryServiceImpl` into a package-private `service/impl/Paging` class. `TransactionHistoryService.MAX_PAGE_SIZE` is gone. Messages and limits are unchanged.
- **List and search users:** `GET /api/admin/users?query=&page=&size=`.
- **New DTOs:** `AdminUserItem` and `AdminUserPage` in `dto/admin`.
- **API spec:** `docs/openapi.json` is regenerated.

## API changes for clients

- Each item has `id`, `username`, `email`, `displayName`, `role`, `active`, `createdAt`, `walletId` and `walletStatus`. `displayName`, `walletId` and `walletStatus` can be null.
- `id` is what `/api/admin/users/{id}/lock` and `/unlock` take, and `walletId` is what `/api/admin/wallets/{walletId}/lock` and `/unlock` take.
- `query` is optional and trimmed. It matches part of the username or of the email, ignoring case. If it is empty, every account is listed. More than 254 characters, or any control character, is `VALIDATION_ERROR`.
- `page` and `size` follow the same rules as `GET /api/transactions`: page from 0, size 1 to 50, default 20.
- Results are ordered by highest id first. There is no sort parameter.
- Admin accounts are included in the list, but they cannot be locked.

## Decisions

- **No balance shown.** Neither is the password hash or the numeric wallet id. An admin needs only the ids and the status to lock an account.
- **Reads are not audited.** This follows part A.
- **`locate` instead of `LIKE`.** With `LIKE`, `%` and `_` in the search text would act as wildcards. With `locate`, they match only themselves.
- The list is built by one JPQL constructor query plus a count query. No entities are loaded, so there is no N+1.
- The wallet is left-joined, so an account without a wallet is still listed.
- The search text is never logged, because it can be an email address. Error logs record only the path, not the query string.

## Verification

- `TransactionHistoryIntegrationTest` (7 tests) passed unchanged after the paging refactor.
- `AdminUserListIntegrationTest` (8 tests) covers:
  - 401 and 403
  - the exact set of fields in an item
  - search by part of a username and of an email, in another letter case, with spaces around it
  - `%` and `_` matching only themselves, and an empty page when nothing matches
  - paging, order and defaults, and a page past the end
  - invalid page, size and query, including 255 characters, NUL and a newline
  - a user and a wallet locked with ids taken from this list
  - an account without a wallet
- `./mvnw verify`: 194 tests passed.
- The regenerated spec differs only by the new endpoint and the two new schemas.
- The application was not started outside the tests in this phase.

## Open issues

- **Part C:**
  - transaction lookup for admins
  - audit log view for admins
  - removing the `GET /api/admin/dashboard` placeholder
- The search scans the whole `users` table. That is fine at this size, but a large table would need a trigram index.
- The search text is in the URL. A proxy that logs URLs would log it.
- In the spec, `walletStatus` allows null by type, but its `enum` does not list null, so a strict validator could reject a null value.
- The frontend has no admin screens, and its copy of the spec has to be updated.
