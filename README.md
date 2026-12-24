# Secure Wallet Backend

[![CI](https://github.com/ThuHang2604/secure-wallet-backend/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/ThuHang2604/secure-wallet-backend/actions/workflows/ci.yml)

REST API of a **simulated** e-wallet, built with Spring Boot and PostgreSQL. A portfolio project: it moves no real money and connects to no bank or payment gateway.

- **Live demo:** https://secure-wallet-frontend-sigma.vercel.app. The first request can take about a minute, because the free host puts the API to sleep when idle. Use an invented email and a password you use nowhere else.
- **Frontend and screenshots:** [secure-wallet-frontend](https://github.com/ThuHang2604/secure-wallet-frontend)

![Dashboard](https://raw.githubusercontent.com/ThuHang2604/secure-wallet-frontend/main/docs/screenshots/dashboard.png)

## Features

- **Account:** register, log in, stay logged in, log out, change the display name and password.
- **Wallet:** one VND wallet per user, opened at registration, with simulated top-ups.
- **Transfer:** send money to another user by username, with an optional note.
- **History:** the user's own transactions, paged and filtered by type.
- **Admin:** search users, lock and unlock accounts and wallets with a reason, look up transactions, read the audit log. An admin cannot change a balance.

## Architecture

```mermaid
flowchart TB
    browser["Browser<br/>React single-page app"]

    subgraph vercel["Vercel"]
        static["Static files"]
        proxy["/api proxy<br/>adds X-Proxy-Secret"]
    end

    subgraph render["Render: Spring Boot API"]
        filters["Security filter chain<br/>proxy secret, CORS, JWT, rate limit, roles"]
        controllers["Controllers<br/>validated DTOs"]
        services["Services<br/>business rules, ownership, transactions"]
        repositories["Repositories<br/>Spring Data JPA"]
        flyway["Flyway migrations<br/>at startup"]
    end

    subgraph neon["Neon"]
        db[("PostgreSQL")]
    end

    browser -->|HTTPS| static
    browser -->|HTTPS| proxy
    proxy -->|HTTPS| filters
    filters --> controllers --> services --> repositories
    repositories -->|"limited role ewallet_app"| db
    flyway -->|schema owner| db
```

In local development the browser calls the API on port 8080 directly, and PostgreSQL runs in Docker.

### How a transfer works

```mermaid
sequenceDiagram
    actor U as Sender
    participant A as API
    participant D as PostgreSQL

    U->>A: POST /api/transfers with an Idempotency-Key
    A->>D: Begin transaction
    A->>D: Find the sender's own wallet and the recipient's
    A->>D: Lock both wallets, lower id first
    A->>D: Look for an earlier transfer with this key
    alt Same key, same request
        A-->>U: The first result, no money moves
    else Same key, different request
        A-->>U: 409 IDEMPOTENCY_CONFLICT
    else New key, but a rule is broken
        A->>D: Roll back
        A-->>U: 422 with an error code
    else New key, allowed
        A->>D: Debit, credit, transaction, 2 ledger entries, audit event
        A->>D: Commit
        A-->>U: Transaction and new balance
    end
```

## Design decisions

### Money

- **All or nothing:** the debit, the credit, the ledger entries and the audit event commit together or not at all.
- **No overdraft or deadlock:** wallet rows are locked before balances are read, always in the same order. A database constraint also refuses a negative balance.
- **Safe retries:** a unique constraint on user and `Idempotency-Key` means that a repeated request cannot move money twice.
- **Whole dong:** amounts are `BigDecimal`, and fractions are refused.
- **Append-only history:** database triggers refuse changes to the ledger and the audit log. The application's database role has no permission to change them either.

### Access

- **Short access tokens:** a JWT lasts 15 minutes and is checked for signature, algorithm, issuer, audience and expiry. Its session is checked on every request, so logging out or locking an account takes effect at once.
- **Rotating refresh tokens:** they are stored as hashes and sent in an `HttpOnly`, `SameSite=Strict` cookie, which is `Secure` in production. Using an old one again ends the session, except within 10 seconds, when it counts as a retry after a page reload.
- **Ownership:** the user comes from the token, never from the request. Another user's wallet or transaction gives 404.
- **Rate limits:** login, registration, refresh, transfer and password change.
- **Consistent errors:** every error has a stable `code` and a `requestId`, and no stack trace.

### OWASP review

The [OWASP matrix](docs/owasp-matrix.md) compares this project with the OWASP Top 10:2025 and the API Security Top 10:2023, with links to the code and tests, and names the gaps. It is a self-review, not an audit.

### Supply chain

CI scans every commit for secrets with Gitleaks and the Maven dependencies with OSV-Scanner. Accepted findings, each with a reason and an expiry date, are in [`osv-scanner.toml`](osv-scanner.toml).

## Tech stack

Java 21, Spring Boot 3.5, Spring Security, Spring Data JPA, PostgreSQL 16, Flyway, JJWT, springdoc-openapi, JUnit 5, Testcontainers, Docker, GitHub Actions.

## Run everything with Docker

You need Docker only, not Java or Node.js.

1. Clone this repository and [secure-wallet-frontend](https://github.com/ThuHang2604/secure-wallet-frontend) into the same folder.
2. In this repository, copy `.env.example` to `.env` and fill in `DB_PASSWORD`, `DB_APP_PASSWORD` and `JWT_SECRET`. The file explains each setting.
3. For demo data, also set `DEMO_PASSWORD`. It creates the users `demo.an`, `demo.binh` and `demo.chi` with some transactions. Log in with the email, such as `demo.an@example.com`.
4. Start the stack, then open http://localhost:3000:

   ```bash
   docker compose --profile app up --build
   ```

## Run it for development

You need JDK 21 and Docker. On Windows, use `.\mvnw.cmd` instead of `./mvnw`.

1. Copy `.env.example` to `.env` and fill in `DB_PASSWORD`, `DB_APP_PASSWORD` and `JWT_SECRET`.
2. Start PostgreSQL and create the application's database role:

   ```bash
   docker compose up -d
   ```

3. Start the API. Flyway creates the tables:

   ```bash
   ./mvnw spring-boot:run
   ```

4. Open http://localhost:8080/swagger-ui.html, or start the [frontend](https://github.com/ThuHang2604/secure-wallet-frontend).

## Admin account

Set `ADMIN_USERNAME`, `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env` before starting the API. They are used only while no admin exists.

## Tests

```bash
./mvnw verify
```

The integration tests start their own PostgreSQL with Testcontainers, so Docker must be running. Good places to start reading:

| Test | What it shows |
|---|---|
| [`TransferConcurrencyIntegrationTest`](src/test/java/com/ewallet/TransferConcurrencyIntegrationTest.java) | Parallel transfers cannot overdraw a wallet, deadlock, or use one key twice |
| [`TransferRollbackIntegrationTest`](src/test/java/com/ewallet/TransferRollbackIntegrationTest.java) | A failure halfway or at commit undoes everything |
| [`DatabaseRoleIntegrationTest`](src/test/java/com/ewallet/DatabaseRoleIntegrationTest.java) | The application's role cannot rewrite history or switch off its protections |
| [`RefreshTokenIntegrationTest`](src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) | Rotation, reuse detection and logout |

Browser tests of the whole stack are in the [frontend repository](https://github.com/ThuHang2604/secure-wallet-frontend#end-to-end-tests).

## API

The full contract is in [`docs/openapi.json`](docs/openapi.json). Swagger UI is available in development only.

| Path | Purpose |
|---|---|
| `/api/auth` | Register, log in, refresh, log out, current user |
| `/api/users/me` | Profile and password |
| `/api/wallets` | The user's wallets, top-ups |
| `/api/transfers` | Send money |
| `/api/transactions` | The user's history |
| `/api/admin` | Admin functions (`ADMIN` role only) |

## Limitations

- There is no password reset, multi-factor authentication or notification.
- Email addresses are not verified.
- A transaction is only ever stored as `COMPLETED`; a refused transfer leaves an audit event. Reversals are not implemented.
- Rate limits are counted in memory, so they are correct for a single instance only.
- CI does not scan the Docker images.
- Spring Boot 3.5 no longer gets open source fixes. Moving to Spring Boot 4 is still to be done.
