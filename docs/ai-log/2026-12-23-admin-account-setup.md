# Admin account setup at startup (2026-12-23)

Branch: `feat/admin-account-setup`

## What changed

- **`service/AdminAccountSetup`:** an `ApplicationRunner` that creates the first admin account from `ADMIN_USERNAME`, `ADMIN_EMAIL` and `ADMIN_PASSWORD`. There is still no endpoint that creates an admin, and no way to promote an existing user.
- **Settings:** `app.admin.username`, `app.admin.email` and `app.admin.password` in `application.properties`, empty by default. The test configuration sets all three to empty, so that a developer's `.env` cannot create an admin in every test database. `.env.example` lists the three names, commented out.
- **`UserRepository.existsByRole`:** used to tell whether an admin exists.
- **`ProductionChecks`:** the prod profile does not start with an admin password shorter than 16 characters. No password is fine.

## Why

Until now an admin could only be made by editing the database.

OWASP: A01:2025 Broken Access Control, A02:2025 Security Misconfiguration, A07:2025 Authentication Failures, API5:2023 Broken Function Level Authorization, API8:2023 Security Misconfiguration.

## Rules, in order

1. All three settings blank: nothing happens.
2. Some blank: the start stops and names the missing variables.
3. An admin exists, locked or not: nothing changes, and one log line says the settings were not used.
4. The values are checked with the registration rules, through `RegisterRequest` and the bean validator. If they break one, the start stops with the rule messages.
5. The username (ignoring case) or the email belongs to an existing account: the start stops. That account is never promoted or changed.
6. One transaction saves the user with role `ADMIN` and a BCrypt hash, opens its wallet as registration does, and records `REGISTER` `SUCCESS` with the new admin as actor and request id `startup`.
7. One log line gives the new id.

## Decisions

- A runner, not `@PostConstruct`. The container image build starts the context without a database and with `spring.context.exit=onRefresh`, and runners do not run there.
- Log lines and exception messages name variables and rules. They never contain the username, email or password. The settings are plain constructor parameters, not a record, so no `toString` can print the password.
- `AuthServiceImpl.register` is unchanged. A `role` field in a registration request is ignored, and the account is a `USER`.
- Changing `ADMIN_PASSWORD` later does not reset the password, because an admin already exists. The admin changes it through `PATCH /api/users/me/password`.
- `ProductionChecks` reads the property `app.admin.password`, not `ADMIN_PASSWORD`, so the test configuration can blank it.
- No new dependency and no migration. `docs/openapi.json` is unchanged.

## Verification

- `AdminAccountSetupTest` (6 unit tests): rules 1 to 5 each save nothing, and the messages name the variable or rule without quoting any value.
- `AdminAccountSetupIntegrationTest` (5 tests, own database): the admin logs in and gets 200 from `GET /api/admin/users`, and has one wallet; the stored password is a BCrypt hash; there is one `REGISTER SUCCESS` event with request id `startup`; running the setup again adds no user or event and keeps the hash; registration with `"role":"ADMIN"` still makes a `USER`.
- `ProductionChecksTest`: a 15-character admin password stops the start and is not quoted; 16 characters or none start.
- `./mvnw verify`: 230 tests passed.
- The application was not started outside the tests in this phase.

## Open issues

- Two instances starting at the same time on an empty database could both try to create the admin. The unique constraints on username and email would stop the second one, and its start would fail.
- The password length rule counts UTF-16 characters, as Java's `String.length` does.
