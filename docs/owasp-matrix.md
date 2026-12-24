# OWASP matrix

How this application handles each risk in the [OWASP Top 10:2025](https://owasp.org/Top10/2025/) and the [OWASP API Security Top 10:2023](https://owasp.org/API-Security/editions/2023/en/0x11-t10/), and what proves it. It covers this repository and [secure-wallet-frontend](https://github.com/ThuHang2604/secure-wallet-frontend). It is a self-review, not an audit or a certification.

First checked on 2026-12-24 against backend `d9f0519` and frontend `c0bdeed`. Later pull requests update the rows they change.

| Status | Meaning |
|---|---|
| Tested | The required measures are in the code, and automated tests or a recorded check prove them |
| Implemented | The required measures are in the code, but not all of them have a test |
| Partially implemented | At least one required measure is missing. The gap is named |
| Not implemented | Nothing is in place yet |

## Summary

| Risk | Status | Main gap |
|---|---|---|
| A01 Broken Access Control | Tested | None known |
| A02 Security Misconfiguration | Partially implemented | The web app's pages lack two of the headers |
| A03 Software Supply Chain Failures | Partially implemented | No image scan, SBOM or update bot |
| A04 Cryptographic Failures | Partially implemented | No key rotation plan; database TLS is not enforced at startup |
| A05 Injection | Implemented | No test sends SQL injection text |
| A06 Insecure Design | Partially implemented | Registration reveals which emails are taken |
| A07 Authentication Failures | Partially implemented | Leaked passwords are accepted, and there is no MFA |
| A08 Software or Data Integrity Failures | Tested | One developer, so no second reviewer |
| A09 Security Logging and Alerting Failures | Partially implemented | Events are recorded, but nobody is alerted |
| A10 Mishandling of Exceptional Conditions | Partially implemented | No time limit on database queries |

## OWASP Top 10:2025

### A01 Broken Access Control: Tested

| Measure | Code | Evidence |
|---|---|---|
| Everything needs a login unless listed as public; `/api/admin/**` needs the ADMIN role | [SecurityConfig](../src/main/java/com/ewallet/config/SecurityConfig.java) | [RoleAndDisabledAccountIntegrationTest](../src/test/java/com/ewallet/RoleAndDisabledAccountIntegrationTest.java) `userRoleIsForbiddenFromAdminPaths`, [AuthIntegrationTest](../src/test/java/com/ewallet/AuthIntegrationTest.java) `unhandledErrorsKeepTheirStatus` |
| Every admin endpoint refuses users and guests | [AdminController](../src/main/java/com/ewallet/controller/AdminController.java) | [AdminUserListIntegrationTest](../src/test/java/com/ewallet/AdminUserListIntegrationTest.java) `onlyAnAuthenticatedAdminCanList`, [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `onlyAnAuthenticatedAdminCanLockOrUnlock`, [AdminTransactionListIntegrationTest](../src/test/java/com/ewallet/AdminTransactionListIntegrationTest.java) `onlyAnAuthenticatedAdminCanList`, [AdminAuditLogIntegrationTest](../src/test/java/com/ewallet/AdminAuditLogIntegrationTest.java) `onlyAnAuthenticatedAdminCanRead` |
| User A cannot read or use user B's wallet or transactions. The answer is the same as for an ID that does not exist | [WalletRepository](../src/main/java/com/ewallet/repository/WalletRepository.java), [LedgerEntryRepository](../src/main/java/com/ewallet/repository/LedgerEntryRepository.java) | [WalletApiIntegrationTest](../src/test/java/com/ewallet/WalletApiIntegrationTest.java) `anotherUsersWalletLooksExactlyLikeAMissingOne`, [TransactionHistoryIntegrationTest](../src/test/java/com/ewallet/TransactionHistoryIntegrationTest.java) `aUserCannotSeeAnotherUsersTransactions`, [TransferIntegrationTest](../src/test/java/com/ewallet/TransferIntegrationTest.java) `anotherUsersWalletCannotBeTheSource`, [TopUpIntegrationTest](../src/test/java/com/ewallet/TopUpIntegrationTest.java) `anotherUsersWalletIsNotFound` |
| A profile has no ID in its path, so there is no other profile to ask for | [UserController](../src/main/java/com/ewallet/controller/UserController.java) | [ProfileIntegrationTest](../src/test/java/com/ewallet/ProfileIntegrationTest.java) `theProfileNeedsAToken` |
| Extra fields such as `role` or `balance` in a request change nothing | Request DTOs in [dto](../src/main/java/com/ewallet/dto) | [ProfileIntegrationTest](../src/test/java/com/ewallet/ProfileIntegrationTest.java) `nothingButTheDisplayNameCanBeAssigned`, [AdminAccountSetupIntegrationTest](../src/test/java/com/ewallet/AdminAccountSetupIntegrationTest.java) `registrationCannotChooseTheRole`, [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `extraFieldsInTheBodyChangeNothing` |

SSRF does not apply: the backend never requests a URL.

### A02 Security Misconfiguration: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| Production serves no Swagger, and only `/actuator/health`, which says UP or DOWN | [application-prod.properties](../src/main/resources/application-prod.properties) | [ProductionProfileIntegrationTest](../src/test/java/com/ewallet/ProductionProfileIntegrationTest.java) `apiDocumentationIsNotServed`, [ProductionProfileIntegrationTest](../src/test/java/com/ewallet/ProductionProfileIntegrationTest.java) `healthIsTheOnlyActuatorEndpoint` |
| Production does not start if a secret is missing | [ProductionChecks](../src/main/java/com/ewallet/config/ProductionChecks.java) | [ProductionChecksTest](../src/test/java/com/ewallet/config/ProductionChecksTest.java) `startupFailsWithoutEachRequiredSetting` |
| Only listed origins may call the API; `*` stops the start | [ApiCors](../src/main/java/com/ewallet/security/ApiCors.java) | [CorsIntegrationTest](../src/test/java/com/ewallet/CorsIntegrationTest.java) `otherOriginIsRejected`, [CorsIntegrationTest](../src/test/java/com/ewallet/CorsIntegrationTest.java) `wildcardsAndMalformedOriginsStopStartup` |
| Security headers on every API response | [SecurityHeaders](../src/main/java/com/ewallet/security/SecurityHeaders.java) | [SecurityHeadersIntegrationTest](../src/test/java/com/ewallet/SecurityHeadersIntegrationTest.java) `everyKindOfResponseHasTheHeaders`, [online check](#online-check) |
| The application's database role owns nothing | [V8__grant_app_role.sql](../src/main/resources/db/migration/V8__grant_app_role.sql) | [DatabaseRoleIntegrationTest](../src/test/java/com/ewallet/DatabaseRoleIntegrationTest.java) `theApplicationConnectsAsAnUnprivilegedRoleThatOwnsNothing`, [DatabaseRoleIntegrationTest](../src/test/java/com/ewallet/DatabaseRoleIntegrationTest.java) `theGrantsAreExactlyTheseAndNoMore` |
| The container does not run as root | [Dockerfile](../Dockerfile) | No test |

Gaps:

- The web app's pages have a CSP, `X-Frame-Options` and HSTS, but no `X-Content-Type-Options` or `Referrer-Policy` ([vercel.json](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/vercel.json)).
- [docker-compose.yml](../docker-compose.yml) publishes the database port on every network interface of the developer's computer. It is used for development only.

### A03 Software Supply Chain Failures: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| CI fails on a known vulnerability in the backend, transitive ones included | Job `dependencies` in [ci.yml](../.github/workflows/ci.yml) | [CI run](https://github.com/ThuHang2604/secure-wallet-backend/actions/runs/51499015487) |
| CI fails on a high or critical vulnerability in what the web app ships | [ci.yml](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/.github/workflows/ci.yml), [package-lock.json](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/package-lock.json) | [CI run](https://github.com/ThuHang2604/secure-wallet-frontend/actions/runs/51498987562) |
| CI looks for leaked secrets in every commit of both repositories | Jobs `secrets` | The same two runs |
| Actions are pinned by commit, scanners by SHA-256 and base images by digest. The CI token can only read | Both workflows, [Dockerfile](../Dockerfile) | Read in the code |

Gaps:

- No scan of the container image, no SBOM, and no Dependabot or Renovate.
- 12 findings are accepted, each with a reason, in [osv-scanner.toml](../osv-scanner.toml). They expire on 2027-06-30. Spring Boot 3.5 gets no more open source fixes, so 9 of them need Spring Boot 4.
- The web app's development tools are left out of the audit. `npm audit` reports 5 vulnerabilities there, 2 of them critical. They are not part of the built app.

### A04 Cryptographic Failures: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| Passwords are stored as BCrypt hashes | [SecurityConfig](../src/main/java/com/ewallet/config/SecurityConfig.java) | [AdminAccountSetupIntegrationTest](../src/test/java/com/ewallet/AdminAccountSetupIntegrationTest.java) `thePasswordIsStoredAsABcryptHash` |
| Refresh tokens are 256 bits from `SecureRandom`, and only their hash is stored | [RefreshTokens](../src/main/java/com/ewallet/service/RefreshTokens.java) | [RefreshTokenIntegrationTest](../src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) `onlyAHashOfTheTokenIsStored` |
| The JWT key comes from the environment; one shorter than 32 bytes stops the start | [JwtService](../src/main/java/com/ewallet/service/JwtService.java) | [JwtServiceStartupTest](../src/test/java/com/ewallet/service/JwtServiceStartupTest.java) `startupFailsWhenTheSecretIsShorterThan32Bytes` |
| No key in Git or in the web app's bundle | [.env.example](../.env.example) | Gitleaks in CI; a search of the built bundle found no secret name or private key |
| HTTPS only, with HSTS | [SecurityHeaders](../src/main/java/com/ewallet/security/SecurityHeaders.java) | [ProductionProfileIntegrationTest](../src/test/java/com/ewallet/ProductionProfileIntegrationTest.java) `responsesRequireHttpsFromThenOn`, [online check](#online-check) |

Gaps:

- No written plan for rotating the JWT key. A new key ends every access token at once; browsers then get a new one with their refresh token.
- [ProductionChecks](../src/main/java/com/ewallet/config/ProductionChecks.java) does not require TLS in `DB_URL`, so it depends on the setting being right.
- Backups are left to the database host. Their encryption and restore have not been checked.

### A05 Injection: Implemented

| Measure | Code | Evidence |
|---|---|---|
| Every query takes its input as parameters, the two native ones included. No SQL is built from strings | [repository](../src/main/java/com/ewallet/repository) | Read in the code. [AdminUserListIntegrationTest](../src/test/java/com/ewallet/AdminUserListIntegrationTest.java) `underscoreAndPercentMatchOnlyThemselves` covers wildcards |
| Clients cannot choose a sort field, and a page holds at most 50 items | [Paging](../src/main/java/com/ewallet/service/impl/Paging.java) | [AdminUserListIntegrationTest](../src/test/java/com/ewallet/AdminUserListIntegrationTest.java) `invalidParametersAreRejected`, [TransactionHistoryIntegrationTest](../src/test/java/com/ewallet/TransactionHistoryIntegrationTest.java) `refusesBadParameters` |
| The server validates input | Request DTOs in [dto](../src/main/java/com/ewallet/dto) | [ValidationIntegrationTest](../src/test/java/com/ewallet/ValidationIntegrationTest.java) `invalidRegisterInputIsAValidationError`, [TransferIntegrationTest](../src/test/java/com/ewallet/TransferIntegrationTest.java) `invalidRequestsAreRefused` |
| React shows user text as text. `dangerouslySetInnerHTML` is not used | [Frontend source](https://github.com/ThuHang2604/secure-wallet-frontend/tree/main/src) | [AdminAuditLogsPage.test.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/admin/AdminAuditLogsPage.test.tsx) `renders an audit reason literally as text` |
| The browser runs only scripts that are files of the web app itself | [vercel.json](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/vercel.json) | [access.spec.ts](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/e2e/access.spec.ts) `the browser refuses scripts that are not files of this site` |
| A request ID from a client cannot add lines to the log | [RequestIdFilter](../src/main/java/com/ewallet/web/RequestIdFilter.java) | [ErrorContractIntegrationTest](../src/test/java/com/ewallet/ErrorContractIntegrationTest.java) `requestIdIsEchoedWhenSafeAndReplacedOtherwise` |

Gap:

- No test sends SQL injection text to the search fields, or script text through the transfer note or display name.

### A06 Insecure Design: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| Simultaneous transfers cannot overdraw a wallet or deadlock | [TransferServiceImpl](../src/main/java/com/ewallet/service/impl/TransferServiceImpl.java) | [TransferConcurrencyIntegrationTest](../src/test/java/com/ewallet/TransferConcurrencyIntegrationTest.java) `concurrentTransfersCannotOverdrawAWallet`, [TransferConcurrencyIntegrationTest](../src/test/java/com/ewallet/TransferConcurrencyIntegrationTest.java) `oppositeTransfersDoNotDeadlock` |
| A repeated request moves money once | [Idempotency](../src/main/java/com/ewallet/service/Idempotency.java) | [TransferConcurrencyIntegrationTest](../src/test/java/com/ewallet/TransferConcurrencyIntegrationTest.java) `twoParallelRequestsWithOneKeyMakeOneTransfer`, [TransferIntegrationTest](../src/test/java/com/ewallet/TransferIntegrationTest.java) `aRetryReturnsTheFirstResultWithoutSendingAgain` |
| Limits per transfer, per top-up, and per day for each | [MoneyLimits](../src/main/java/com/ewallet/config/MoneyLimits.java) | [TransferIntegrationTest](../src/test/java/com/ewallet/TransferIntegrationTest.java) `oneTransferHasAMaximum`, [TopUpIntegrationTest](../src/test/java/com/ewallet/TopUpIntegrationTest.java) `concurrentTopUpsCannotPassTheDailyMaximum`, [TransferConcurrencyIntegrationTest](../src/test/java/com/ewallet/TransferConcurrencyIntegrationTest.java) `concurrentTransfersCannotPassTheDailyMaximum` |
| A locked wallet can neither send nor receive | [Wallet](../src/main/java/com/ewallet/entity/Wallet.java) | [TransferIntegrationTest](../src/test/java/com/ewallet/TransferIntegrationTest.java) `aLockedWalletCanNeitherSendNorReceive` |
| Admins can lock accounts and wallets, with a reason, but no endpoint changes a balance | [AdminController](../src/main/java/com/ewallet/controller/AdminController.java) | [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `successesAreAuditedWithActorTargetAndReason` |
| The user confirms the details before money moves, and a double click sends once | [TransactionConfirmation.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/components/TransactionConfirmation.tsx) | [TransferPage.test.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/transfer/TransferPage.test.tsx) |

Gap:

- Registration says when a username or email is taken, so it can be used to look for accounts. It is limited to 5 requests an hour per address.

### A07 Authentication Failures: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| A forged, expired, unsigned or otherwise wrong token gets 401. 18 cases are tried, among them other algorithms, issuers and audiences | [JwtService](../src/main/java/com/ewallet/service/JwtService.java), [JwtAuthenticationFilter](../src/main/java/com/ewallet/security/JwtAuthenticationFilter.java) | [AuthStatusIntegrationTest](../src/test/java/com/ewallet/AuthStatusIntegrationTest.java) `onlyAValidHs256TokenIsAccepted` |
| Login gives the same answer, after the same time, for an unknown email and a wrong password | [AuthServiceImpl](../src/main/java/com/ewallet/service/impl/AuthServiceImpl.java) | [AuthServiceImplTest](../src/test/java/com/ewallet/service/impl/AuthServiceImplTest.java) `anUnknownEmailCostsAPasswordCheckToo` |
| Limits on login, registration, refresh, transfer and password change, answered with 429 | [RateLimitFilter](../src/main/java/com/ewallet/security/RateLimitFilter.java) | [RateLimitIntegrationTest](../src/test/java/com/ewallet/RateLimitIntegrationTest.java) `loginIsLimitedPerAccountWithoutLockingOutOthers`, [RateLimitIntegrationTest](../src/test/java/com/ewallet/RateLimitIntegrationTest.java) `loginIsLimitedPerAddressAcrossAccounts` |
| Nobody can get around those limits by skipping the proxy | [ProxySecretFilter](../src/main/java/com/ewallet/security/ProxySecretFilter.java) | [ProductionProfileIntegrationTest](../src/test/java/com/ewallet/ProductionProfileIntegrationTest.java) `aRequestThatWentAroundTheProxyIsRefused` |
| Access tokens last 15 minutes. Refresh tokens work once, and using an old one again ends the session | [RefreshTokens](../src/main/java/com/ewallet/service/RefreshTokens.java) | [AuthStatusIntegrationTest](../src/test/java/com/ewallet/AuthStatusIntegrationTest.java) `loginIssuesAShortLivedHs256Token`, [RefreshTokenIntegrationTest](../src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) `reusingAnOldTokenEndsThatSessionAndNoOther` |
| Logout, a lock and a password change end sessions at once | [RefreshTokens](../src/main/java/com/ewallet/service/RefreshTokens.java) | [RefreshTokenIntegrationTest](../src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) `logoutEndsTheSessionAndClearsTheCookie`, [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `lockingEndsEverySessionAndUnlockingRestoresNone`, [PasswordChangeIntegrationTest](../src/test/java/com/ewallet/PasswordChangeIntegrationTest.java) `otherSessionsCanNoLongerRefreshButThisOneCan` |
| Scripts cannot read the refresh cookie. The access token stays in memory | [RefreshCookie](../src/main/java/com/ewallet/security/RefreshCookie.java), [tokenStore.ts](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/auth/tokenStore.ts) | [RefreshTokenIntegrationTest](../src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) `loginSetsACookieThatScriptsAndOtherSitesCannotUse`, [LoginPage.test.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/auth/LoginPage.test.tsx) |

Gaps:

- Passwords need 8 characters and are not compared with lists of leaked passwords.
- No notice of an unusual login and no MFA. There is no password reset.
- A used refresh token still works for 10 seconds, on purpose, so that reloading a page twice does not log the user out.
- Rate limits are counted in memory, so they are right for one instance only and a restart clears them.

### A08 Software or Data Integrity Failures: Tested

| Measure | Code | Evidence |
|---|---|---|
| The ledger and the audit log can only be added to. The database refuses UPDATE and DELETE, and refuses to let the application switch that off | [V5__create_ledger.sql](../src/main/resources/db/migration/V5__create_ledger.sql), [V6__create_audit_log.sql](../src/main/resources/db/migration/V6__create_audit_log.sql), [V8__grant_app_role.sql](../src/main/resources/db/migration/V8__grant_app_role.sql) | [DatabaseRoleIntegrationTest](../src/test/java/com/ewallet/DatabaseRoleIntegrationTest.java) `historyCannotBeRewritten`, [DatabaseRoleIntegrationTest](../src/test/java/com/ewallet/DatabaseRoleIntegrationTest.java) `theProtectionsCannotBeSwitchedOff` |
| Balance, role and status sent by a client are ignored | Request DTOs in [dto](../src/main/java/com/ewallet/dto) | [ProfileIntegrationTest](../src/test/java/com/ewallet/ProfileIntegrationTest.java) `nothingButTheDisplayNameCanBeAssigned` |
| JSON cannot choose which class is created: Jackson's default typing is off | Not enabled anywhere | Read in the code |
| `main` takes changes only through pull requests with passing CI, and nobody can bypass that | Ruleset `protect-main` in both repositories | Read through the GitHub API on 2026-12-24 |

There is one developer, so pull requests need no approval from a second person. The web app loads no script from another site.

### A09 Security Logging and Alerting Failures: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| Registration, login, top-up and transfer are recorded, whether they work or not | [AuditLog](../src/main/java/com/ewallet/service/AuditLog.java) | [AuditLogIntegrationTest](../src/test/java/com/ewallet/AuditLogIntegrationTest.java) `registrationAndLoginAreRecordedUnderTheRequestId`, [AuditLogIntegrationTest](../src/test/java/com/ewallet/AuditLogIntegrationTest.java) `moneyActionsAreRecordedWhetherTheyWorkOrNot` |
| Reuse of a refresh token is recorded | [AuthServiceImpl](../src/main/java/com/ewallet/service/impl/AuthServiceImpl.java) | [RefreshTokenIntegrationTest](../src/test/java/com/ewallet/RefreshTokenIntegrationTest.java) `reusingAnOldTokenEndsThatSessionAndNoOther` |
| Admin actions are recorded with who, whom and why | [AdminServiceImpl](../src/main/java/com/ewallet/service/impl/AdminServiceImpl.java) | [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `successesAreAuditedWithActorTargetAndReason`, [AdminLockIntegrationTest](../src/test/java/com/ewallet/AdminLockIntegrationTest.java) `refusalsAreErrorsAndAudited` |
| Money does not move if it cannot be recorded | [AuditLog](../src/main/java/com/ewallet/service/AuditLog.java) | [AuditLogIntegrationTest](../src/test/java/com/ewallet/AuditLogIntegrationTest.java) `noMoneyMovesIfTheAuditRecordCannotBeWritten` |
| The audit log has no column for emails, passwords or tokens | [V6__create_audit_log.sql](../src/main/resources/db/migration/V6__create_audit_log.sql) | [AuditLogIntegrationTest](../src/test/java/com/ewallet/AuditLogIntegrationTest.java) `theLogHoldsNoEmailsPasswordsOrTokens` |
| Admins can read the log on a screen | [AdminAuditLogsPage.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/pages/AdminAuditLogsPage.tsx) | [AdminAuditLogIntegrationTest](../src/test/java/com/ewallet/AdminAuditLogIntegrationTest.java) `userIdFindsWhatTheUserDidAndWhatWasDoneToThemNewestFirst` |

Gaps:

- No alerts: no thresholds, and nobody is told about a series of failed logins.
- Requests refused with 401, 403 or 429 are not recorded, so someone trying other people's IDs leaves no trace in the audit log.
- Nothing compares wallet balances with the ledger on a schedule.

### A10 Mishandling of Exceptional Conditions: Partially implemented

| Measure | Code | Evidence |
|---|---|---|
| An error half way through a transfer undoes all of it | [TransferServiceImpl](../src/main/java/com/ewallet/service/impl/TransferServiceImpl.java) | [TransferRollbackIntegrationTest](../src/test/java/com/ewallet/TransferRollbackIntegrationTest.java) `aFailureWritingTheCreditUndoesTheDebit`, [TransferRollbackIntegrationTest](../src/test/java/com/ewallet/TransferRollbackIntegrationTest.java) `aFailureAtCommitUndoesBothWalletsAndTheLedger` |
| An error in a filter or controller ends the request with a 500 that gives no details | [GlobalExceptionHandler](../src/main/java/com/ewallet/exception/GlobalExceptionHandler.java), [RequestIdFilter](../src/main/java/com/ewallet/web/RequestIdFilter.java) | [ErrorContractIntegrationTest](../src/test/java/com/ewallet/ErrorContractIntegrationTest.java) `frameworkAndServerErrorsUseTheErrorContract` |
| A malformed token gets 401 and malformed JSON gets 400 | [JwtAuthenticationFilter](../src/main/java/com/ewallet/security/JwtAuthenticationFilter.java) | [AuthStatusIntegrationTest](../src/test/java/com/ewallet/AuthStatusIntegrationTest.java) `onlyAValidHs256TokenIsAccepted`, [SecurityHeadersIntegrationTest](../src/test/java/com/ewallet/SecurityHeadersIntegrationTest.java) `everyKindOfResponseHasTheHeaders` |
| A request body over 16 KB gets 413 and is not read into memory, whether or not it declares its length | [RequestSizeFilter](../src/main/java/com/ewallet/security/RequestSizeFilter.java) | [RequestSizeIntegrationTest](../src/test/java/com/ewallet/RequestSizeIntegrationTest.java) `aLargerBodyIsRefusedWhetherItSaysItsLengthOrNot` |
| Two requests that clash get 409, not 500 | [AuthServiceImpl](../src/main/java/com/ewallet/service/impl/AuthServiceImpl.java) | [WalletRegistrationIntegrationTest](../src/test/java/com/ewallet/WalletRegistrationIntegrationTest.java) `duplicateThatSlipsPastTheFirstCheckIsStillAConflict` |
| The web app never repeats a transfer by itself after a network error, and a retry by the user keeps the same key | [useIdempotencyKey.ts](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/wallet/useIdempotencyKey.ts) | [TransferPage.test.tsx](https://github.com/ThuHang2604/secure-wallet-frontend/blob/main/src/features/transfer/TransferPage.test.tsx) |

Gaps:

- No time limit on database queries.
- No test covers a database that is down.

## OWASP API Security Top 10:2023

The evidence is in the section named in the last column.

| Risk | Status | See |
|---|---|---|
| API1 Broken Object Level Authorization | Tested | A01 |
| API2 Broken Authentication | Partially implemented | A07 |
| API3 Broken Object Property Level Authorization | Tested | A01 for requests. For responses: [OpenApiDocsIntegrationTest](../src/test/java/com/ewallet/OpenApiDocsIntegrationTest.java) `walletResponseExposesOnlyItsOwnFields`, [AdminUserListIntegrationTest](../src/test/java/com/ewallet/AdminUserListIntegrationTest.java) `anItemHasExactlyTheFieldsAnAdminNeeds` |
| API4 Unrestricted Resource Consumption | Partially implemented | A05 for page size, A07 for rate limits, A10 for body size and the missing time limit. Top-ups have a daily maximum but no rate limit |
| API5 Broken Function Level Authorization | Tested | A01 |
| API6 Unrestricted Access to Sensitive Business Flows | Partially implemented | A06 and A09 |
| API7 Server Side Request Forgery | Not applicable | The backend never requests a URL |
| API8 Security Misconfiguration | Partially implemented | A02 |
| API9 Improper Inventory Management | Tested | [OpenApiSpecFileTest](../src/test/java/com/ewallet/OpenApiSpecFileTest.java) `committedSpecMatchesTheApplication` keeps [openapi.json](openapi.json) equal to the code |
| API10 Unsafe Consumption of APIs | Not applicable | The backend calls no other service |

## How it was checked

On 2026-12-24, at the commits named above:

- Backend: `./mvnw -B verify`, 231 tests passed, with PostgreSQL in Testcontainers.
- Frontend: `npm test`, 89 tests passed; `npm run build` succeeded; `npm audit --omit=dev` found 0 vulnerabilities.
- "Read in the code" means that no test would notice if the measure were removed.

### Online check

With `curl` against the live demo, without logging in and without changing any data:

| Request | Result |
|---|---|
| `http://` address of either host | Redirect to `https://` |
| API through the web app, no token or a malformed one | 401, with HSTS, CSP, `nosniff`, `X-Frame-Options` and `Referrer-Policy` |
| API through the web app, broken JSON | 400 in the usual error format |
| `/swagger-ui/index.html`, `/v3/api-docs`, `/actuator/env` and `/api/wallets` directly on the backend host | 403, because the request did not come through the proxy |
| `/actuator/health` directly on the backend host | 200 |

There was no penetration test, and no SAST or DAST tool was run.

## Keeping it up to date

A pull request that closes a gap or changes a measure updates its row here. A status goes up only with a link to the code and to the test or scan that proves it.
