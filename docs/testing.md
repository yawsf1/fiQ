# Testing

```bash
./scripts/test.sh
```

| Command | What it runs | Needs |
|---|---|---|
| `./scripts/test.sh unit` | Rules, scoring, parsing, AI routing against a local HTTP server | Docker |
| `./scripts/test.sh integration` | Each service against real PostgreSQL, Redis and RabbitMQ | Docker |
| `./scripts/test.sh frontend` | Formatting, lint, component tests, types, production build | Node 22+ |
| `./scripts/test.sh static` | Backend formatting, compiler warnings as errors | Docker |
| `./scripts/test.sh contracts` | Generated types match the running services | Running stack |
| `./scripts/test.sh security` | Vulnerabilities, committed secrets, container settings | Docker, images built |
| `./scripts/test.sh ai` | AI evaluation report | Docker |
| `./scripts/test.sh train` | Teaches fiQ's own model again, after a change in its library of messages | Docker |
| `./scripts/test.sh library` | How close ordinary messages come to the library of known scams | Docker |
| `./scripts/test.sh e2e` | Browser journeys and accessibility | Running stack |
| `./scripts/test.sh all` | All of the above | All of the above |

`MODULE=trust` limits backend tests to one service, `TEST=TrustIT` to one class. Arguments after `e2e` go to Playwright, for example `./scripts/test.sh e2e account`.

Integration tests use their own throwaway containers ([`docker-compose.test.yml`](../docker-compose.test.yml)) and a copy of the sources in `.test-work/`, so the running application is not touched.

Browser tests do use the running application. They create accounts, reports and campaigns in it, through a second entrance on port 8089 with higher rate limits. Erase the data afterwards if you want a clean demo.

## First browser run

```bash
cd frontend && npm ci && npx playwright install chromium
```

Or set `PW_CHROMIUM` to an installed Chromium.

## What is covered

| Risk | Where |
|---|---|
| Payments: double click, duplicate event, refusal, refund window, renewal, cancellation | `AccountIT` |
| Same scam in other words, limits of that link | `ScamKindsTest`, `RiskEngineTest`, `IntelligenceIT` |
| Questions: free answers first, masking, daily allowance, no reassurance from a model | `TopicsTest`, `QuestionIT`, `questions.spec.ts` |
| Consent: nothing shared before it, nothing shared backwards, withdrawal | `AccountIT`, `community.spec.ts` |
| Roles, last owner, two owners leaving at once | `AccountIT` |
| Passwords, lockout, single-use links, OIDC account takeover, suspension | `IdentityIT` |
| Sessions, fixation, revocation, forged identity, CSRF, rate limits by address, person and key | `GatewayIT` |
| Campaigns need three people, and a moderator; pseudonyms; repeated and broken events | `IntelligenceIT` |
| Keys, scopes, rotation, parallel quota, transfer decisions | `TrustIT` |
| Idempotent submissions, other services down, fake files, daily limit (also in parallel and after deleting) | `SubmissionIT` |
| Emails: every template in four languages, logo inside, safe names | `EmailTest` |
| Every page opened as guest, member, moderator, administrator and each organisation role | `app.test.tsx` |
| AI: fallback, timeout, 429, circuit breaker, invalid output, injected links | `AiRouterTest`, `AiOutputParserTest` |
| Disguised spellings, and ordinary writing left alone | `TextNormalizerTest`, `RiskEngineTest` |
| Google link list: match, privacy of the link, refusal, timeout, no key | `DangerousLinksTest` |
| SSRF ranges | `SafeUrlInspectorTest`, `security.spec.ts` |
| First aid in four languages, safe HTML summary | `ProtectionIT` |
| Routing, sign-in form, error handling, themes, RTL, missing translations | `src/**/*.test.*` |
| Sharing, guests, the code to scan, sources of the published figures | `visitors.test.tsx` |
| Own model and library: no reserved number or domain leaves them, known scams named, ordinary messages left alone | `PatternModelTest`, `ScamLibraryTest`, `IntelligenceIT` |
| Long texts judged by passage, when the AI may be skipped, text read from pictures | `RiskEngineTest`, `ImageTextTest`, `phone.spec.ts` |
| Phone header, section menu, spacing of Arabic and Darija, steps to install | `phone.spec.ts` |
| Complete journeys | `frontend/e2e` |

The browser journeys cover registration, confirmation, sign-in, reset, expired sessions, text, link, number, account, screenshot and voice, history, duplicates, campaigns, moderation, disputes, family, first aid, organisations, keys, the simulator, payments, roles, offline use, languages, themes and phone size.
