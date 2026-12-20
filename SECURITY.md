# Security policy

## Report privately

Report security issues to the repository maintainer in private. Use **Security → Report a vulnerability** on [GitHub](https://github.com/aditya1236kumar/Luma--a-living-library/security) if that option is available. Otherwise request a private contact from the maintainer without describing the issue publicly. The repository specifies no response deadline or supported release window.

Include the affected revision, component, prerequisites, expected boundary, observed behavior and a minimal reproduction using accounts and files you control. Redact cookies, CSRF tokens, verification links, passwords, provider keys, private excerpts and personal identifiers. Keep sensitive details out of public issues, pull requests and CI logs.

## Scope and controls

This document covers the React and Spring application. The original Java server and Netlify function have separate implementations. Keep prototype routes isolated from production sessions and private storage.

| Boundary | What to review |
| --- | --- |
| Browser and session | [Spring Security configuration](backend/src/main/java/com/luma/auth/SecurityConfig.java) and [account flows](docs/authentication.md). Production uses an HttpOnly, Secure, SameSite=Lax host cookie. Writes need a CSRF token. The production browser origin is explicit. |
| Private records | Derive identity from the server session. Scope reads, writes, source selection and conversation access to the owner. An administrative role does not grant general access to other readers’ files. |
| File ingestion | [Ingestion](docs/ingestion.md) explains size and content checks, generated object names, isolated PDF extraction, retry and deletion. Keep storage private. File validation alone cannot establish that a file is harmless. |
| Model access | [Research](docs/research.md) describes how selected text, questions and recent context reach configured providers. Treat uploaded text as untrusted. Review provider retention and consent before enabling AI. Check the underlying passage before relying on a claim. |
| Deployment | [Operations](DEPLOYMENT.md) covers TLS, trusted forwarding, mounted credentials, restricted health and metrics access, backups, quotas and recovery. Only expose the intended proxy. Sessions and several rate limits are local to an API process. |

## Handling an incident

- Disable the affected integration or restrict access while investigating. Rotate exposed credentials at their issuer and update runtime secrets. For a session incident, account for all active API processes.
- Preserve the affected revision, time window and sanitized trace IDs. Determine which accounts, objects, logs, backups and external providers may be involved. Avoid copying document bodies into reports.
- Add a regression test covering the broken boundary. Test the correction against disposable data, verify restores where relevant and coordinate disclosure privately with the maintainer.
- Keep `.env`, provider settings and storage credentials out of Git and browser bundles. Treat an accidentally published credential as exposed even if the file is later removed.
