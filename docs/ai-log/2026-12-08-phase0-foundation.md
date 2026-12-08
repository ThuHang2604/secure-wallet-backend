# Phase 0: foundation (2026-12-08)

Branch: `chore/phase0-foundation`

## What changed

- **Flyway:** `V1__create_users.sql` creates the schema. Hibernate `ddl-auto` is now `validate`.
- **Integration tests:** Testcontainers (`postgres:16`). `AuthIntegrationTest` covers register, login, `/api/auth/me`, 401, 403 and error statuses over a real HTTP port.
- **CI:** GitHub Actions runs `./mvnw -B verify` on push and pull request. `mvnw` is now executable.
- **Error statuses:** unhandled errors keep their own status (for example 415 or 404) instead of becoming 401. Error bodies carry no stack trace or exception message.

## Decisions

- Existing databases are baselined at version 1 (`baseline-on-migrate`), so V1 runs only on empty ones.
- V1 keeps the constraint names Hibernate had generated, so new and baselined databases match.
- The local database was backed up outside the repository before it was baselined. Both existing rows were unchanged.
- Tests use a real HTTP port because MockMvc does not perform the `/error` dispatch.
- The Java version in CI is read from `pom.xml`. Actions are pinned to commit SHAs.

## Using it

- `./mvnw verify` needs Docker, but no local database and no `.env`.
- Change the schema by adding `V2__...sql` and later files. Do not edit an applied migration.

## Verification

- App start: empty database (V1 applied), copy of the existing database and the existing database itself (baselined).
- `./mvnw verify`: 3 tests passed with the local database stopped and without `.env`.

## Open issues

- Baselining does not compare an existing schema with V1, and `validate` does not check unique or check constraints.
- Unhandled errors use Spring's default body, not `ApiErrorResponse`.
- No automated tests for validation, disabled accounts or the `ADMIN` path.
- 401/403 messages are in Vietnamese, other errors in English.
- Login timing and registration can reveal registered emails.
- No rate limiting on login.
