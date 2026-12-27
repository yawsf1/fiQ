# Architecture

Every container, port, queue, outside service and tool is on one sheet: [system design](diagrams/system-design.html) ([SVG](diagrams/system-design.svg)). Every class of the backend is in the [class diagram](diagrams/class-diagram.html), one sheet per module. Both are drawn by scripts: `python3 scripts/system-diagram.py`, and `python3 scripts/class-diagrams.py` after a Maven build (needs Graphviz and a JDK).

```mermaid
flowchart LR
  B[Browser] --> N[web<br/>nginx + React]
  M[Bank or shop system] -->|API key| N
  N --> G[gateway<br/>sessions, CSRF, rate limits]
  G --> ID[identity] & AC[account] & SU[submission] & IN[intelligence] & TR[trust] & PR[protection]
  SU -->|assess| IN
  TR -->|assess| IN
  SU & TR -->|entitlements| AC
  SU --> AI[(Groq → OpenRouter)]
  ID & AC & SU & IN & TR & PR <--> MQ{{RabbitMQ}}
  ID & AC & SU & IN & TR & PR --> PG[(PostgreSQL + pgvector<br/>one schema and role each)]
  G & SU & TR --> RE[(Redis)]
  PR --> MA[Mail server]
```

Only `web` publishes the application port. The services sit on a network without a route to the outside, except those that need one: `gateway` (OIDC), `submission` (AI, reported links), `intelligence` (optional embeddings) and `protection` (mail).

## Who does what

| Service | Owns | Does not |
|---|---|---|
| **gateway** | Browser sessions, CSRF, rate limits, routing. Turns a session into a 60-second signed token for the services. | Business rules |
| **identity** | Accounts, passwords, confirmation and reset links, OIDC links, security events | Sessions, profiles |
| **account** | Profiles, families and consent, organisations and roles, plans, simulated payments | API keys |
| **submission** | Received messages, screenshots, voice notes, analysis, AI providers | Decide what is a campaign |
| **intelligence** | Pseudonymous reports, indicators, reputation, campaigns, moderation, radar | Know who reported |
| **trust** | API keys, Trust Checks, quotas, organisation audit | Own reputation data |
| **protection** | First aid plans, incidents, notifications, email | Decide when to notify |
| **common** (library) | Error contract, security, outbox and inbox, text normalisation | |

## Inside a service: MVC

fiQ follows MVC across the network. The **view** is the React application, which receives JSON. Each service holds the **controller** and the **model**, in the same folders:

| Folder | Holds | May use |
|---|---|---|
| `controller` | One class per subject. Reads the request, checks its form, calls a service | `service`, `model` |
| `listener` | The same for messages from RabbitMQ | `service`, `model` |
| `service` | The rules: who may do what, and what follows | `repository`, `model` |
| `repository` | Every SQL query, and nothing else | `model` |
| `model` | Requests, answers and entities shared by the layers | nothing above it |
| `config` | Wiring, queues and settings | everything |

```mermaid
flowchart LR
  V[View<br/>React] -->|JSON| C[controller] --> S[service] --> R[repository] --> DB[(PostgreSQL)]
  Q{{RabbitMQ}} --> L[listener] --> S
```

- `submission/service` has three more folders: `analysis` (rules and scoring), `ai` (language models) and `questions`.
- `gateway` has no database, so it has no repositories. Its `security` folder holds sessions, sign-in and rate limits.
- Three bulk loaders of demonstration data live in `repository`, because they are SQL and little else.
- `LayersTest` fails the build when a query appears outside `repository`, or when a layer uses the one above it.

## Checking a message

```mermaid
sequenceDiagram
  actor P as Person
  participant G as gateway
  participant S as submission
  participant Q as RabbitMQ
  participant I as intelligence
  participant A as AI provider
  P->>G: POST /submissions/text + Idempotency-Key
  G->>S: same, with signed identity
  S->>S: save message and event in one transaction
  S-->>P: 202, RECEIVED
  S->>Q: submission.received
  Q->>S: analyse
  S->>I: known numbers, links, similar campaigns?
  S->>A: text without personal data (when configured)
  S->>S: rules + reputation + campaign + model → risk
  S->>Q: submission.analyzed
  Q->>I: only if the person contributes: report, maybe a campaign
  Q->>G: family alerts and notifications follow the same way
  P->>G: the page polls until COMPLETED
```

If `intelligence` or the AI provider is down, the analysis still finishes with what is left. If the analysis itself keeps failing, the submission is marked FAILED after a time limit, so nobody waits forever.

## From report to campaign

1. A report is stored under a pseudonym, only with consent, and only when the risk is at least ELEVATED.
2. When three **different people** report similar messages, or messages that share a link or number, a **candidate** opens.
3. Only a moderator can mark it **verified**. Until then every screen and API says "possible campaign".
4. On verification, people who reported it are told, and the next matching message reads "confirmed campaign".

## Reliability

- **Outbox**: an event is written in the same transaction as the change it describes, then published with broker confirmation.
- **Inbox**: each consumer records the event id in the transaction that applies it, so a repeated delivery changes nothing.
- **Retries**: three attempts with growing delays, then the message moves to `<queue>.dlq`.
- **Circuit breakers** guard every call between services and to AI providers. Calls that change something are never retried blindly.
- **Idempotency keys** protect submissions and payments against double clicks and lost answers.
