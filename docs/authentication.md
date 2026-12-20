# Authentication and account operations

Luma is a first-party web app. Serve React and the Spring API on one origin. Route all `/api/**` requests to Spring before the SPA fallback, including Google redirects. Vite does this in development. Keep the guest library local to the browser. Signed-in progress lives in PostgreSQL. There is no automatic guest import.

## Local sign-in

1. Follow the [quick start](../README.md#start-luma-20-locally). Run `docker compose up -d --wait db mailpit`. Start the API and frontend. Use the same hostname throughout.
2. Open [Register](http://localhost:5173/register) and enter a test address such as `reader@example.invalid`. Open [the local inbox](http://localhost:8025), follow the verification link and choose a name and a 15–128 character password. Sign in.
3. Save a book, reload and edit the display name in [Profile](http://localhost:5173/profile). Sign out. The guest library should be unchanged. Sign back in to see the account library.
4. Use [Forgot password](http://localhost:5173/forgot-password) and open the latest reset link. Try the previous password after the reset. Existing sessions must lose access on their next request.
5. To remove a disposable test account, request deletion from Profile and follow the email link in a browser signed in to that account. Confirm the final action. This cascades to the reader's private database rows.

Mailpit collects mail locally without forwarding it. Its inbox exposes account links to anyone with access to that port. Keep the Compose bindings on loopback, use only test addresses and stop it with `docker compose stop mailpit` when done. The standard dev settings are in [the environment example](../.env.example). See [Mailpit's deployment guide](https://mailpit.axllent.org/docs/install/docker/).

## Configure real mail

Use `SPRING_PROFILES_ACTIVE=prod` with [the production database settings](setup.md#production-profile-and-artifacts). Supply secrets through the runtime's secret manager. The production profile does not import local dotenv files.

| Setting | Required value |
| --- | --- |
| `APP_ORIGIN` | Public HTTPS origin, e.g. `https://library.example.org`, without path or trailing slash |
| `MAIL_FROM` | Verified transactional sender address |
| `SMTP_HOST`, `SMTP_PORT` | Provider's authenticated STARTTLS host and submission port, default 587 in production |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | Dedicated SMTP credentials with sending permission |
| `CORS_ALLOWED_ORIGINS` | The production profile uses APP_ORIGIN as its sole trusted origin. Development permits explicit origins. |

Production requires SMTP authentication, STARTTLS and server identity checks. Verify the sender domain with the provider and follow its SPF, DKIM and DMARC setup. Turn off click tracking for account mail. Exercise verification, reset and deletion with a controlled staging mailbox before release. The server constructs links from `APP_ORIGIN`, never from request headers.

Mail is submitted to a bounded in-process executor after commit. A `202` means the request was accepted. It does not confirm an address exists or a message was delivered. Monitor delivery and queue errors. Requesting a replacement link supersedes the previous one. A crash or SMTP outage can lose a queued message. A durable outbox and retries are future operational improvements.

## Google sign-in

1. In Google Cloud configure the OAuth consent screen, support contact, audience and test users. Create a **Web application** OAuth client. Use separate clients for local development and production.
2. Register the exact redirect URI `http://localhost:5173/api/login/oauth2/code/google` locally. For production use `https://library.example.org/api/login/oauth2/code/google` with the actual public origin. The callback goes through the web proxy.
3. Set `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` on the backend and restart it. Both empty disables the Google button. Supplying one alone fails startup. Never prefix these settings with `VITE_`.
4. Check `GET /api/v1/auth/session` for `google: true`. Choose **Continue with Google**. Verify the callback reaches Profile. Test denied consent and an existing password account separately.

Spring Security handles the OpenID Connect authorization code exchange. The requested scopes are `openid`, `email` and `profile`. Luma requires verified email and identifies the Google account by its provider subject. Matching email alone cannot attach a Google identity to a password account. A changed provider email requires manual reconciliation. Password reset is limited to accounts with passwords. Sign-out ends the Luma session. Google may retain its own browser session. See [Google's OpenID Connect guide](https://developers.google.com/identity/openid-connect/openid-connect).

## HTTP contract

Paths below are relative to `/api/v1`. Send JSON, cookies and `X-CSRF-TOKEN` on every unsafe request. Fetch the token from `GET /auth/csrf` first and again after a session change. Avoid automated retries of state-changing requests. All endpoints use the configured API origin.

| Request | Result |
| --- | --- |
| `GET /auth/session` | Current user or null and Google availability |
| `POST /auth/register`, `POST /auth/forgot` | Submit `email`, receive 202 for any valid address within limits |
| `POST /auth/verify` | Submit `token`, `displayName` and `password`, receive 201 |
| `POST /auth/login`, `POST /auth/logout` | Login accepts `email` and `password`. Both return 204 |
| `POST /auth/reset` | New `password` and `token`, 204 and session revocation |
| `GET /me`, `PATCH /me` | Read profile or change `displayName` only |
| `POST /me/deletion-link`, `DELETE /me` | Request confirmation, then supply `token` while signed in |
| `GET /me/library?page=0` | Up to 100 saved works ordered by progress record ID |
| `PUT /me/library/{key}`, `DELETE /me/library/{key}?version=N` | Use a local ISBN or Open Library work ID as the key. Send the [full reading details](library.md), including `status` and `percent`. Include the observed `version` for changes and deletion. A conflict requires reloading |
| `GET /me/{kind}/{id}` | Owned summary for `bookshelves`, `documents`, `conversations`, `notes` or `history`. Missing and unowned records both return 404 |
| `GET /admin/roles` | Current role names, restricted to ADMIN |

Authentication and application errors use problem JSON with a code, safe detail and trace ID. Expect 400 for invalid input or links, 401 for credentials or missing sessions, 403 for CSRF or authorization failures, 409 for conflicts and 429 for throttling. Browser CORS rejection may occur before the application can return JSON.

## Security decisions and limits

- A fresh server session replaces the pre-login session. The production `__Host-LUMA_SESSION` cookie uses Secure, HttpOnly, SameSite=Lax, path `/` and no Domain. Local HTTP uses `LUMA_SESSION`. Sessions expire after 30 idle minutes or 12 hours total. Each private request rechecks the account, password-reset epoch and role grants. Logout invalidates the server session. The browser keeps the CSRF token in memory and refreshes session state on focus and cross-tab changes. See [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).
- Passwords use Spring's versioned PBKDF2-HMAC-SHA256 encoder with 600,000 iterations and a random 16-byte salt. Unknown accounts also run a password comparison. Tune the cost on production hardware. See [OWASP password storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).
- Links expire in 15 minutes. The service generates 32 random bytes and persists only the SHA-256 digest. An atomic delete checks purpose and expiry inside the transaction. A browser fragment keeps the token out of normal HTTP request URLs. React removes it before routing and submits it in the JSON body after user confirmation. Disable request body logging. See [OWASP recovery guidance](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html).
- New accounts get USER. No API allows self-promotion. A trusted database operator can add ADMIN to a verified account using the SQL below in `psql` after confirming the UUID. Keep USER. ADMIN cannot bypass ownership.
- Limits use ten-minute windows. There are 60 counted attempts per remote address, 10 login attempts per email and 5 per email for each link request type. CSRF bootstrap and Google authorization starts count toward the address limit. Only trust a reverse proxy configured to strip spoofed forwarding headers. Ensure the application sees the correct client address. A shared proxy address can throttle many readers together.
- Session storage, counters and mail work queues are local to one JVM. Restarting signs users out. Use shared sessions and rate limiting before scaling beyond one instance. Terminate HTTPS at a trusted ingress, restrict direct JVM access and configure secure upstream forwarding. Keep development mail and HTTP settings out of production.

```sql
\prompt 'Verified account UUID: ' account_id
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u CROSS JOIN roles r
WHERE u.id = :'account_id'::uuid AND u.email_verified_at IS NOT NULL AND r.name = 'ADMIN'
ON CONFLICT (user_id, role_id) DO NOTHING;
```

## Automated checks

Run `.\mvnw.cmd clean verify` from `backend` with Docker, or follow the [isolated PostgreSQL alternative](../DATABASE.md#integration-tests). [AccountTest](../backend/src/test/java/com/luma/AccountTest.java) uses real HTTP requests, independent cookie jars and a test mail sender. It checks the Google redirect and verified identity mapping without exchanging a real Google code. From the root, run `npm --prefix frontend test`, `npm --prefix frontend run lint`, `npm --prefix frontend run format:check` and `npm --prefix frontend run build`.
