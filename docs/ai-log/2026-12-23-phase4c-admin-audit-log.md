# Phase 4c, part D: admin audit log view (2026-12-23)

Branch: `feat/phase4c-admin-audit-log`

This is the last part of Phase 4c. It completes the admin backend: list users, lock and unlock accounts and wallets, look up transactions, and read the audit log.

## What changed

- **Read the audit log:** `GET /api/admin/audit-logs?userId=&action=&page=&size=`. Read only.
- **New query:** `AuditEventRepository.findForAdmin` builds `repository/AdminAuditRow` rows.
- **New DTOs:** `AdminAuditItem` and `AdminAuditPage` in `dto/admin`.
- **Removed:** the `GET /api/admin/dashboard` placeholder. The tests that used it to prove the 401 and 403 rules now use `GET /api/admin/users`.
- **API spec:** `docs/openapi.json` is regenerated.

## API changes for clients

- Each item has `id`, `action`, `outcome`, `actorId`, `actorUsername`, `targetId`, `targetUsername`, `reason`, `transactionReference`, `requestId` and `createdAt`.
- The actor fields are null when no account matched, such as a login with an unknown email or a refused registration. The target fields and `reason` are set for admin actions only, and the target is also null when an admin action failed because the target was not found. `transactionReference` is set for a successful top-up or transfer.
- `actorId` and `targetId` are the user ids from `GET /api/admin/users`.
- `userId` is optional. It matches events where that user is the actor or the target. An unknown id gives an empty page, not 404. A non-numeric id is `BAD_REQUEST`.
- `action` is optional and must be one of the `AuditAction` values. An unknown value is `BAD_REQUEST`, as for `type` in `GET /api/transactions`.
- If both filters are given, both must match. With neither, every event is listed.
- `page` and `size` follow the same rules as the other admin lists.
- Results are ordered newest first, by event id. There is no sort parameter.
- `GET /api/admin/dashboard` no longer exists.

## Decisions

- **No emails.** Users are named by id and username, which is enough to follow what happened.
- **Reads are not audited.** This follows parts A to C.
- The list is built by one JPQL constructor query plus a count query. No entities are loaded. `AuditEvent` holds plain user ids, not associations, so the query left joins `User` twice on those ids. Both joins are on a primary key, so there is one row per event.
- `AuditEventRepository` stays a plain `Repository` with no update or delete methods. Its comment now says the log can be added to and read. `ewallet_app` already had `SELECT` on `audit_events`, so no migration or grant was needed.

## Verification

- `AdminAuditLogIntegrationTest` (9 tests) covers:
  - 401 and 403
  - the exact set of fields in an item, and that no email appears in the response
  - a user lock shows the admin as actor, the user as target, the reason and `SUCCESS`; a refused second lock shows `FAILURE`
  - filtering by user: register, login, top-up with its reference, and the lock done to them, newest first, each once, and no other users' events
  - filtering by action alone, with a user, and an action the user never did
  - a failed login with an unknown email has null actor and target fields, found by its own `X-Request-Id`
  - paging, defaults, and a page past the end
  - invalid page and size, an unknown action, a non-numeric user id, and an unknown user id
  - reading the log adds no event to it
- `OpenApiDocsIntegrationTest` checks the status codes of the new endpoint, and no longer checks the dashboard.
- `AuthIntegrationTest`, `ProfileIntegrationTest`, `ErrorContractIntegrationTest` and `RoleAndDisabledAccountIntegrationTest` keep their 403 checks, now against `GET /api/admin/users`.
- `./mvnw verify`: 214 tests passed.
- The regenerated spec differs only by the new endpoint, its two schemas and the removed dashboard path.
- The application was not started outside the tests in this phase.

## Open issues

- There is no filter by date or outcome.
- Filtering by user scans the table, because `target_user_id` has no index. That is fine at this size.
- Reads are not audited, so there is no record of which admin looked at what.
- The frontend has no admin screens, and its copy of the spec is out of date.
