# Phase 4 (4.6, part): security scans in CI (2026-12-24)

Branch: `claude/project-thread-03tnon`

## What changed

- **`ci.yml`:** two new jobs next to the tests. `secrets` runs Gitleaks over every commit. `dependencies` runs OSV-Scanner over `pom.xml`, including transitive dependencies.
- **`pom.xml`:** Spring Boot 3.5.14 to 3.5.16, and newer Tomcat, Jackson, PostgreSQL driver, Log4j API and Commons Lang than it manages. The first scan found known vulnerabilities in the old versions.
- **`osv-scanner.toml`:** 12 accepted findings, each with the reason why the application is not affected.

The frontend has the same `secrets` job. Its production dependencies were already checked with `npm audit`.

## Decisions

- Both tools are downloaded at a fixed version and checked against a SHA-256, instead of adding third-party actions.
- Any known vulnerability fails the job, whatever its severity. OSV-Scanner has no severity threshold.
- The accepted findings expire on 2027-06-30. CI then fails until each reason is checked again.

OWASP: A03:2025 Software Supply Chain Failures, A02:2025 Security Misconfiguration.

## Open issues

- Spring Boot 3.5 gets no more open source fixes. 9 of the 12 accepted findings are fixed only in Spring Boot 4, which is a separate piece of work.
- A failed job does not block a merge until `main` has branch protection.
- The Docker image and its operating system packages are not scanned.
