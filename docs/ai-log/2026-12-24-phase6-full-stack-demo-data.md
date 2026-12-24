# Phase 6 (6.1 to 6.3): full stack in Docker, demo data, E2E tests (2026-12-24)

Branch: `claude/project-thread-aumaa0` in both repositories

## What changed

- **`docker-compose.yml`:** `docker compose --profile app up --build` runs the database, backend and frontend on http://localhost:3000. Plain `docker compose up -d` still starts only the database.
- **`docker/demo/create-demo-data.sh`:** creates 3 demo accounts and 8 transactions when `DEMO_PASSWORD` is set.
- **`.env.example`:** describes `DEMO_PASSWORD` and `FRONTEND_PATH`.
- **Frontend repository:** a Dockerfile with nginx, 7 Playwright tests, and a CI job `e2e` that runs them against this stack.

## Decisions

- **Demo data goes through the public API**, not SQL or application code. Every balance therefore has its ledger and audit entries, and nothing demo-related ships in the application.
- Each demo request has a fixed idempotency key, so running the script again moves no money.
- The demo password comes from `.env`, and the frontend port is open on the local computer only.
- The backend container is limited to 512 MB, like the online demo.
- The E2E job uses throwaway random settings and the `main` branch of this repository.

## Verification

- From an empty volume, with the commands of the CI job: all 7 E2E tests passed.
- Demo balances equal the sum of their ledger entries. After a second run the balances were the same.
- No Java code changed, so the backend test suite was not run again locally.

OWASP: A01:2025 Broken Access Control (the E2E tests cover login, the admin pages and locked accounts).

## Open issues

- A backend change is checked against the E2E tests only on the next frontend run, not in this repository's CI.
- The images are not scanned for vulnerabilities (A03:2025 Software Supply Chain Failures).
