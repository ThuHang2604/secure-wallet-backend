# Phase 6 (part): container image for the demo deployment (2026-12-23)

Branch: `claude/project-thread-fnaq89`

## What changed

- **`Dockerfile`:** builds the jar, extracts it, stores a class data archive and runs as a user without root rights.
- **`.dockerignore`:** an allowlist, so `.env` and other local files are never sent to the build.

## Decisions

- **Hosting:** Render free for the backend, Neon free for PostgreSQL, Vercel free for the frontend. The owner chose Render free knowing that it sleeps after 15 idle minutes.
- **Start time:** Render free gives 0.1 CPU, so the image is tuned for starting: C1 compiler, serial collector and class data archive. Peak throughput is lower, which does not matter for a demo.
- **Class archive:** made during the image build by starting the application without a database. That step uses placeholder values, not secrets.
- **Tests** are not run in the image build. They need Docker and run in CI.
- No application code, dependency or migration changed.

## Settings the host needs

- `SPRING_PROFILES_ACTIVE=prod`, `DB_URL`, `DB_PASSWORD`, `DB_APP_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`
- `SPRING_FLYWAY_USER`: the hosted database's owner, which is not called `postgres`.
- `SERVER_PORT`: the port the host expects.
- `SERVER_FORWARD_HEADERS_STRATEGY=framework`: without it all users share one IP rate limit.
- `docker/db/create-app-role.sh` needs a superuser, which hosted databases do not give. There, create the role with `CREATE ROLE ewallet_app LOGIN PASSWORD '...'` before the first start.

## Verification

- The image was built and run against PostgreSQL 16 whose database owner is not a superuser. On an empty database all 10 migrations were applied.
- Start time with 0.1 CPU and 512 MB, migrations already applied: 65 seconds. The plain jar with default options took 203 seconds under the same limits.
- In the container: health is UP, and register, login and listing the own wallets work. A request without a token gets 401.
- The test suite was not run again: no application code changed since CI passed on `96a24e2`.

## Open issues

- OWASP A03:2025 (Software Supply Chain Failures): the base images are pinned by digest but have not been scanned for vulnerabilities.
- OWASP API4:2023 (Unrestricted Resource Consumption): with forwarded headers trusted, a client that calls the backend directly may be able to choose its own address and avoid the per-IP limits. The login limit per account is affected too, because it counts per email and address. Confirmed on Render on the same day; see `2026-12-23-phase6-proxy-secret.md`.
- Not yet deployed.
