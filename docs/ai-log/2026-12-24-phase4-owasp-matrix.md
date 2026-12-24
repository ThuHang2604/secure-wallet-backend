# Phase 4 (part): OWASP matrix (2026-12-24)

Branch: `claude/project-thread-qsivh0`

## What changed

- **`docs/owasp-matrix.md`:** new. For each risk in the OWASP Top 10:2025 and the API Security Top 10:2023: the status, the code, the test or check that proves it, and the gaps. It fills in section 5.12 of the blueprint, for both repositories.

No code, dependency or setting changed.

## Decisions

- It lives in this repository because most of the measures and tests are here, and a change to a measure can update its row in the same pull request.
- A risk is "Tested" only if no required measure of the blueprint is missing. Two of the ten are: A01 and A08. The other eight are "Partially implemented", with the gaps named.
- Unit tests, scans and the online check are told apart from what was only read in the code.

## Verification

- `./mvnw -B verify`: 231 tests passed. Frontend: 89 tests passed, the build succeeded, and `npm audit --omit=dev` found nothing.
- The live demo was checked with `curl`, without logging in.
- A script checked that every file and backend test method named in the matrix exists.

## Open issues

The gaps in the matrix. The ones worth closing first:

- No daily transfer limit (A06).
- Login answers faster for an unknown email (A07).
- No `script-src` in the web app's CSP (A02, A05).
- No request body size limit (A10).
