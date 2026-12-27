# fiQ · فيق

fiQ ("wake up" in Darija) helps people in Morocco recognise a scam before they lose money. Someone pastes a message, link, number, account, screenshot or voice note. fiQ explains the risk in plain Darija, Arabic, French or English, says what to do, and, with consent, lets the report protect the next person. Organisations use the same shared knowledge through the Trust Check API before they release a payment. After a result they can ask what worries them ("but he knows my name"). The same scam is recognised when it is rewritten or translated.

Banks use the same knowledge through one API call before a transfer leaves. fiQ also sees what no single bank can: strangers at several banks suddenly paying the same new account. The next customer is asked to check, even before anyone reports it, and the banks whose customers already paid are told. **Each bank sees one payment. fiQ sees the scam.**

> Everything this repository shows is **demonstration data**. Messages, people, organisations, numbers and account details are invented. Payments are simulated and no card is ever requested.

## Start

Every way to start, stop, or erase and rebuild fiQ, with all addresses and accounts, is in [RUN.md](RUN.md). The short version:

You need Docker with Compose, about 5 GB of free memory and 8 GB of disk.

```bash
./scripts/setup.sh
```

```bash
docker compose up --build -d
```

The first command writes `.env` with random secrets and never overwrites an existing file. The first build downloads its dependencies and takes several minutes. On an empty database, three years of simulated history (about 135,000 reports and 385,000 payment checks) are written; the radar shows them one or two minutes after the app opens. Then open:

| What | Address |
|---|---|
| fiQ | http://localhost:8088 |
| Mail caught locally (confirmation and reset links) | http://localhost:8025 |
| API description | http://localhost:8088/api/docs/{service} |

### Demo accounts

All use the password in `FIQ_DEMO_PASSWORD` (see `.env`). The sign-in page fills in the address for you when demo mode is on.

| Address | Shows |
|---|---|
| `salma@demo.fiq.test` | Family plan, history, family owner |
| `fatima@demo.fiq.test`, `karim@demo.fiq.test` | Family members with different sharing choices |
| `yassir@demo.fiq.test` | Developer in one organisation, owner of another |
| `nadia@demo.fiq.test` | Owner of the four demo banks: the **live demonstration** |
| `imane@demo.fiq.test` | Moderator |
| `admin@demo.fiq.test` | Administrator |

A ten-minute tour is in the [demo guide](docs/demo-guide.md).

## Let people open it on their phones

Free, with an account at [ngrok](https://dashboard.ngrok.com/signup). Put `NGROK_AUTHTOKEN` and `NGROK_DOMAIN` in `.env` (both are shown in its dashboard), then, while fiQ is running:

```bash
./scripts/share.sh
```

It prints an https address. Open it on this computer and press *Open on your phone* to show a code to scan. Visitors press *Try without an account* on the sign-in page. Close it with `./scripts/share.sh stop`. [Details](docs/operations.md#open-it-on-phones)

## Everyday commands

| Task | Command |
|---|---|
| Is it ready to be shown? | `./scripts/check.sh` |
| Stop, keep data | `docker compose stop` |
| Logs of one service | `docker compose logs -f submission` |
| Erase **all** data and start again with fresh demo data | `docker compose down -v && docker compose up -d` |
| Monitoring (Grafana, Prometheus, Jaeger) | `docker compose --profile monitoring up -d` |
| Tests | `./scripts/test.sh` · see [testing](docs/testing.md) |
| Frontend with hot reload | `./scripts/dev.sh`, then `npm run dev` in `frontend/` |

## Optional connections

Edit `.env`, then run `docker compose up -d`. fiQ works without any of them.

- **AI**: set `GROQ_API_KEY`, `OPENROUTER_API_KEY`, or both. fiQ asks a model only when it hesitates, and answers most questions itself. Without a key, fiQ uses its rules, its own model, its library of known scams and shared reports, and the result says so. [Details](docs/ai.md)
- **Google or another OIDC provider**: set `FIQ_OIDC_CLIENT_ID` and `FIQ_OIDC_CLIENT_SECRET`, and register `http://localhost:8088/api/v1/auth/oidc/callback`. Leave `FIQ_OIDC_ISSUER` empty for Google.
- **Real email**: set the `MAIL_*` values. By default nothing leaves your machine.

Every variable is explained in [`.env.example`](.env.example).

## Documentation

| | |
|---|---|
| [Architecture](docs/architecture.md) | Services, responsibilities, main flows |
| [System design](docs/diagrams/system-design.html) and [class diagram](docs/diagrams/class-diagram.html) | Every container and tool; every class |
| [Decisions](docs/decisions.md) | Why it is built this way |
| [Database](docs/database.md) | Schemas and diagrams |
| [API and errors](docs/api.md) | Conventions, error contract, Trust Check API |
| [Events](docs/events.md) | Event contracts and delivery rules |
| [Security](docs/security.md) | Sign-in, permissions, privacy, threats |
| [AI](docs/ai.md) and [evaluation](docs/ai-evaluation.md) | Providers, prompt, scoring, measured quality |
| [Interface](docs/interface.md) | Design system, languages, forms |
| [Operations](docs/operations.md) | Docker, monitoring, Jenkins |
| [Testing](docs/testing.md) | What is tested and how to run it |
| [Test the app by hand](docs/test-the-app.html) | Checklist to open in a browser: messages to copy, steps, and what should happen |
| [Presentation v3](docs/presentation/fiq-presentation-v3.html) | The one to present, in French, 12 pages: the project, business, technique, live demonstration, conclusion. N shows the speaker notes |
| [Speaking script](docs/presentation/script.md) | What to say on each page of version 3, in French, with the demonstration steps. About 12 minutes |
| [Technical questions](docs/presentation/technical-questions.md) | Revision sheet for the questions after the presentation |
| [Presentation v2](docs/presentation/fiq-presentation-v2.html) | Longer version, with the detailed pages for questions |
| [Presentation v1](docs/presentation/fiq-presentation.html) | Slides in French, opens without internet. N shows the speaker notes |
| [Known limitations](docs/limitations.md) | Read this before relying on it |
