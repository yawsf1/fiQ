# Security and privacy

## Signing in

1. `POST /api/v1/auth/login` reaches the gateway, which asks `identity` to check the password (Argon2id).
2. The gateway drops any previous session and creates a new one in Redis. The browser receives the opaque `FIQ_SESSION` cookie: `HttpOnly`, `SameSite=Lax`, and `Secure` when `FIQ_SECURE_COOKIES=true`. Nothing is kept in `localStorage` except language and theme.
3. For each request, the gateway removes identity headers sent by the client and adds a 60-second token it signs itself. Services accept only that token.

Changing the password, resetting it or suspending an account ends every session at once. People can see and end their own sessions in Settings.

Repeated wrong passwords lock the account for a while. Registration, reset and resend answer the same way whether or not an address exists. Links in emails are single use and stored as hashes.

OIDC sign-in requires a verified address. If an unconfirmed registration exists for that address, its password is discarded, so nobody can prepare an account for someone else.

- **Longest session**: 24 hours after signing in, however busy it is. The person signs in again.

## Who can do what

Platform roles:

| | Visitor | USER | MODERATOR | ADMIN |
|---|---|---|---|---|
| Radar, plans, first aid, quick check | ✓ | ✓ | ✓ | ✓ |
| Own submissions, incidents, notifications | | own | own | own |
| Verify or reject campaigns, reports, indicators, disputes; read the moderation history | | | ✓ | ✓ |
| Read one reported submission without its owner | | | ✓ | ✓ |
| People, suspensions, organisations, AI and system state | | | | ✓ |

Pages follow the same table. [`App.tsx`](../frontend/src/app/App.tsx) puts every route under one rule from [`guards.tsx`](../frontend/src/app/guards.tsx): guests only (sign in, register, forgotten password), email link with its token, signed in, staff role, or organisation section by role ([`access.ts`](../frontend/src/lib/access.ts), also used by the menu). A test opens every route as every kind of visitor and fails when a new route has no rule. The gateway refuses registration and password requests from a signed-in session too.

Organisation roles, checked again by the service on every call:

| | OWNER | ADMIN | DEVELOPER | ANALYST | VIEWER |
|---|---|---|---|---|---|
| Overview, usage | ✓ | ✓ | ✓ | ✓ | ✓ |
| Members list | ✓ | ✓ | ✓ | ✓ | ✓ |
| Check history | ✓ | ✓ | ✓ | ✓ | |
| API keys, simulator | ✓ | ✓ | ✓ | | |
| Invite, change roles, remove members, settings, activity log | ✓ | ✓ (not owners) | | | |
| See the subscription | ✓ | ✓ | | | |
| Change the subscription | ✓ | | | | |

An organisation always keeps at least one owner. Something that belongs to someone else answers 404, so ids cannot be probed. The interface hides what a role cannot use, but the server decides.

## Privacy

- **Consent to contribute.** Reports enter shared knowledge only if the person agrees. They can change their mind in Settings.
- **Removal before sharing.** Email addresses, codes, card numbers and account numbers are removed before text leaves `submission`, towards other services or AI providers. Names and phone numbers inside the text are not.
- **Pseudonyms.** Shared reports carry an HMAC, not a user id.
- **Account numbers** are stored as HMAC with a masked form for display.
- **Screenshots and voice notes** are deleted as soon as they are read.
- **Small groups.** The radar hides regions with fewer than three people.
- **Families.** Members join only by accepting an invitation, and sharing starts at nothing. Each person chooses their own level, sees what is shared, and can withdraw. The choice in force when the message was sent applies. There is no hidden mode.

## Threats considered

| Threat | Answer |
|---|---|
| Reported links used to reach internal systems (SSRF) | Only http(s) on standard ports; private, loopback, link-local and cloud metadata ranges are refused after DNS resolution; every redirect is checked again; only headers are read |
| Instructions hidden in a message (prompt injection) | Random per-message fence, fixed JSON contract, values checked against closed lists, links stripped from explanations, model score capped |
| One person inventing a campaign | Independent people are counted, not messages; verification is human |
| Reporting an innocent number | Disputes, moderator clearing, decay over time, wording that never states guilt |
| Cross-site requests | CSRF token, `SameSite`, strict content security policy, no framing |
| Uploaded files | Type decided from content, size and dimension limits, SVG refused, decoded in a container without privileges |
| API key theft | Shown once, stored as HMAC, scopes, expiry, immediate revocation, audit |
| A stranger opening guest accounts | 10 per address in 10 minutes; a guest has the rights of any member, no password and an address that cannot receive mail. Guests skip the email check, so keep `FIQ_GUESTS` off once `MAIL_HOST` sends real mail |
| Guessing and flooding | [Rate limits](#rate-limits) by address, person and API key; account lock; daily and monthly quotas |
| Replayed or forged payment result | State machine with row versions, settlement only from the internal event |

## Keys of a bank

- Only a peppered HMAC is stored. The secret is shown once.
- A key can be limited to up to ten addresses or ranges, so a stolen key is useless outside the bank. The gateway writes the caller's address itself and replaces any that was sent. A replacement keeps the limits. Names are refused, because whoever controls a name would control the key.
- nginx closes slow connections, accepts large bodies only for screenshots and voice notes, and keeps other sites from loading our files or holding our windows. The public https entrance adds HSTS.

## Rate limits

Counted in Redis by the gateway before the work is done. A refusal is `429` with `Retry-After` and `retryAfter` in seconds, and the page counts it down.

| What | Per | Limit |
|---|---|---|
| Sign in | address | 12 a minute |
| Google or other external sign-in | address | 20 a minute |
| Register, confirm, resend, reset | address | 10 in 5 minutes |
| Guest account | address | 10 in 10 minutes |
| Check without an account | address | 10 a minute, 60 an hour |
| Send a check | address / person | 20 / 15 a minute |
| Change password | person | 5 in 5 minutes |
| Report or dispute | person | 20 in 10 minutes |
| Invitations and family alerts (they send email) | person | 20 in 10 minutes |
| Payments and new organisations | person | 30 in 10 minutes |
| API keys | person | 20 in 10 minutes |
| Any other change / reading | person | 60 / 300 a minute |
| Trust API | key | 600 a minute |
| Trust API | address, with / without a key | 1,500 / 30 a minute |
| Everything else | address | 400 a minute |

When Redis is down, guessing, email, checks and payments are refused; the rest continues. The daily number of checks is counted when a check is made, so deleting one does not give it back.

Containers run without root, with a read-only file system, dropped capabilities and memory limits.

## Secrets

`scripts/setup.sh` generates them into `.env`, which is ignored by Git. `INTERNAL_JWT_SECRET` and the passwords can be changed at any time followed by a restart (database passwords must also be changed in PostgreSQL). Changing `FIQ_PEPPER` invalidates API keys and disconnects known account numbers and past reporters.

## Before a real launch

Serve over HTTPS with `FIQ_SECURE_COOKIES=true`, set `FIQ_DEMO=false`, remove Mailpit, use a secret manager, separate the database server and its backups, obtain a legal review (Moroccan law 09-08 and the CNDP), and have an independent security test.
