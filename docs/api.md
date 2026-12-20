# API and errors

Each service publishes OpenAPI 3.1 at `/api/docs/{identity|account|submission|intelligence|trust|protection}`. The frontend's types and form limits are generated from it (`npm run contracts`), and `./scripts/test.sh contracts` fails when they differ.

## Conventions

- Browser routes live under `/api/v1`, public ones under `/api/v1/public`, and the machine API under `/api/trust/v1`.
- Requests that change something need the `X-XSRF-TOKEN` header, copied from the `XSRF-TOKEN` cookie.
- `GET /api/v1/submissions/usage` returns the checks used in the last 24 hours, the limit, and when the next one comes back.
- Creating a submission needs an `Idempotency-Key` header. Payments carry `idempotencyKey` in the body.
- Lists return `{items, total, page, size}`.
- `Accept-Language` selects `fr`, `ar` or `en`.

## One error shape

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "messageKey": "error.validation",
    "message": "Please check the highlighted fields.",
    "status": 422,
    "params": {},
    "fieldErrors": [{"field": "email", "code": "Email", "messageKey": "validation.email", "params": {}}],
    "traceId": "4f0c…"
  }
}
```

Clients should branch on `code`, never on `message`. `traceId` matches the server logs.

| Status | Codes |
|---|---|
| 400 | `MALFORMED_REQUEST`, `INVALID_TOKEN` |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS`, `INVALID_API_KEY` |
| 402 | `PLAN_LIMIT` |
| 403 | `ACCESS_DENIED`, `CSRF_REJECTED`, `EMAIL_NOT_VERIFIED`, `ACCOUNT_SUSPENDED`, `MISSING_SCOPE` |
| 404, 405 | `NOT_FOUND` (also for things that belong to someone else), `METHOD_NOT_ALLOWED` |
| 409 | `CONFLICT`, `EMAIL_TAKEN`, `ALREADY_MEMBER`, `LAST_OWNER`, `INVALID_STATE` |
| 413, 415 | `PAYLOAD_TOO_LARGE`, `UNSUPPORTED_FILE` |
| 422 | `VALIDATION_ERROR` |
| 423 | `ACCOUNT_LOCKED` |
| 429 | `RATE_LIMITED` (with `Retry-After`), `QUOTA_EXCEEDED` |
| 500, 503 | `INTERNAL_ERROR`, `SERVICE_UNAVAILABLE` |

In the browser, `lib/api.ts` turns this into one `ApiError`. Forms place field errors on their fields, pages show `ErrorState`, and actions show a toast. The server never sends stack traces, SQL or class names.

## Trust Check API

Create a key under *Organisation → API keys*. It is shown once. Send it as `X-API-Key`.

| Call | Scope | Purpose |
|---|---|---|
| `POST /api/trust/v1/checks` | `CHECKS` | Look up one PHONE, URL, DOMAIN or RIB |
| `POST /api/trust/v1/transactions/assess` | `TRANSACTIONS` | Advice before releasing a transfer |
| `GET /api/trust/v1/alerts` | `TRANSACTIONS` | Accounts your customers already paid that became dangerous |
| `GET /api/trust/v1/usage` | `USAGE` | Calls used this month |

```bash
curl -s http://localhost:8088/api/trust/v1/transactions/assess -H "X-API-Key: $FIQ_KEY" -H "Content-Type: application/json" -d '{"beneficiaryRib":"999780000000000000001754","amountMad":2500}'
```

| Decision | When |
|---|---|
| `ALLOW` | Nothing reported, nothing unusual |
| `WARN` | Some reports (`CAUTION`) and less than 10,000 MAD, or the unusual-payments pattern, whatever the amount |
| `HOLD` | `HIGH_RISK`, `CONFIRMED_CAMPAIGN`, or `CAUTION` from 10,000 MAD |

### Unusual payments

When at least 3 *other* payers at 3 different banks paid, or tried to pay, an account within 2 hours, and fiQ first saw that account less than 48 hours ago, the answer carries the reason `UNUSUAL_PAYMENTS` with `payers` and `banks`. Alone it gives `WARN`, never `HOLD`. Together with one report it becomes `HIGH_RISK`. If a moderator cleared the account, the pattern is ignored. Calls from free sandbox organisations do not count, so nobody can fake the pattern for free.

Send `payerRef`, any stable reference of your customer, so that someone paying twice counts once. fiQ keeps only a keyed hash that differs per bank. Without it, each bank counts as one payer.

When an account becomes `HIGH_RISK` or `CONFIRMED_CAMPAIGN`, every organisation whose customers paid it in the last 30 days is notified once and finds it under `/alerts`, with the number of payments and the total amount.

The answer is advice based on reports from the public and on payment patterns. It is not proof of fraud, and the decision stays with the organisation. Answers may be cached for a short time; moderation decisions clear the cache.

Replacing a key leaves the old one valid for 24 hours. Revoking is immediate.
