# Phase 4c, part C: admin transaction lookup (2026-12-23)

Branch: `feat/phase4c-admin-transactions`

## What changed

- **Look up transactions:** `GET /api/admin/transactions?reference=&userId=&page=&size=`. Read only.
- **New query:** `TransactionRepository.findForAdmin` builds `repository/AdminTransactionRow` rows.
- **New DTOs:** `AdminTransactionItem` and `AdminTransactionPage` in `dto/admin`.
- **API spec:** `docs/openapi.json` is regenerated.

## API changes for clients

- Each item has `id`, `reference`, `type`, `status`, `amount`, `senderId`, `senderUsername`, `recipientId`, `recipientUsername` and `createdAt`. The two sender fields are null for a top-up, and for a top-up the recipient is the wallet owner.
- `senderId` and `recipientId` are the user ids from `GET /api/admin/users`.
- `reference` is optional. It is trimmed and upper-cased, so letter case does not matter, but it must be the whole reference. If it is blank, there is no filter. More than 32 characters, or any control character, is `VALIDATION_ERROR`.
- `userId` is optional. It matches transactions where that user is the sender or the recipient, top-ups included. An unknown id gives an empty page, not 404. A non-numeric id is `BAD_REQUEST`.
- If both filters are given, both must match. With neither, every transaction is listed.
- `page` and `size` follow the same rules as `GET /api/admin/users`.
- Results are ordered newest first, by transaction id. There is no sort parameter.

## Decisions

- **The note is not shown.** It is a private message between two users, and an admin does not need it to answer a support question. Balances, the idempotency key, the request hash and the numeric transaction and wallet ids are not shown either.
- **Exact reference only.** A reference is a random code that users read out to support in full, so a partial match has no use. An exact match also uses the unique index on `reference`.
- **Reads are not audited.** This follows parts A and B.
- The list is built by one JPQL constructor query plus a count query, with left joins from the transaction to its debit and credit entries. No entities are loaded. The unique `(transaction_id, wallet_id, direction)` constraint keeps the result to one row per transaction.
- The control-character pattern from the user search is reused.
- `GET /api/transactions/{id}` is unchanged: an admin who is not part of a transaction still gets 404 there.

## Verification

- `AdminTransactionListIntegrationTest` (9 tests) covers:
  - 401 and 403
  - the exact set of fields in an item, and that a transfer's note appears nowhere in the response
  - the sender, recipient and amount of a transfer, and the null sender of a top-up
  - filtering by user: money sent, received and topped up, newest first, each once, and no other users' transactions
  - filtering by reference: lower case and spaces around it still match, part of a reference does not, and with a user filter both must match
  - an unknown reference or user id gives an empty page
  - paging, defaults, and a page past the end
  - invalid page, size and reference, and a non-numeric user id
  - an admin still gets 404 from `GET /api/transactions/{id}` for someone else's transaction
- `OpenApiDocsIntegrationTest` checks the status codes of the new endpoint.
- `./mvnw verify`: 205 tests passed.
- The regenerated spec differs only by the new endpoint and the two new schemas.
- The application was not started outside the tests in this phase.

## Open issues

- **Part D:**
  - an audit log view for admins
  - removing the `GET /api/admin/dashboard` placeholder
- There is no filter by date, type or status.
- With no filter, or only a user filter, the query reads through the ledger. That is fine at this size, but a large ledger would need an index review.
- `recipientId` and `recipientUsername` are required in the spec because every transaction has a credit entry. A transaction without one would break that promise.
- The frontend has no admin screens, and its copy of the spec has to be updated.
