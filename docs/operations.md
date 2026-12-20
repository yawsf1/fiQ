# Operations

## Containers

| Compose file | Use |
|---|---|
| `docker-compose.yml` | The application. Profile `monitoring` adds Prometheus, Grafana and Jaeger |
| `docker-compose.dev.yml` | Services run jars built on the host, gateway also on 127.0.0.1:8081. Used by `scripts/dev.sh` |
| `docker-compose.test.yml` | Throwaway infrastructure for integration tests |
| `docker-compose.e2e.yml` | Second entrance for browser tests |
| `docker-compose.jenkins.yml` | Local Jenkins |

One multi-stage build produces all seven service images, which share one layer of libraries. Data lives in the named volumes `postgres`, `redis`, `rabbitmq` and `prometheus`. Ports listen on 127.0.0.1 only.

**Readiness**: each service answers `/actuator/health/readiness`, and Compose starts things in order. A first start takes one to three minutes depending on the machine.

## Monitoring

```bash
docker compose --profile monitoring up -d
```

- **Grafana** http://localhost:3000, user `admin`, password `GRAFANA_PASSWORD` in `.env`. The *fiQ* dashboard shows latency, errors, AI calls and tokens, analysis and campaign time, queues, dead letters, consumer failures, circuit breakers, cache and database connections.
- **Prometheus** alert rules are in `infra/prometheus/alerts.yml`. No notification channel is configured.
- **Traces**: set `TRACING_SAMPLING=1` in `.env`, restart, and open Jaeger at http://localhost:16686.
- **Logs**: `docker compose logs -f <service>`. Set `LOG_FORMAT=ecs` for JSON. Each line carries the trace id shown to people as a reference.

## When something is wrong

| Sign | Look at |
|---|---|
| A service is `unhealthy` | `docker compose logs --tail 100 <service>` |
| Results stay on "analysing" | `submission.analysis` queue on the dashboard, then the `submission` logs. After a few minutes the submission is marked failed and can be sent again |
| Dead letters above zero | The consumer's log has the cause. Fix it, then move the messages back with the RabbitMQ shovel or drop them |
| "Rules only" although a key is set | *Administration → System* shows the provider's last outcome |
| No emails | http://localhost:8025, then the `protection` logs |
| Everything is slow | Free memory. The stack needs about 4 GB |

## Jenkins

The [`Jenkinsfile`](../Jenkinsfile) runs: checkout, environment, dependencies, formatting and static checks, backend unit and integration tests, frontend tests and build, AI evaluation, images, security scan, then the full stack with contract and browser tests. Reports and logs are archived. It uses its own Compose project (`fiq-ci`) and ports, so it does not touch a running fiQ. It does rebuild the `fiq/*` image tags.

**Start it.** In `.env`, set `JENKINS_PASSWORD` (letters and numbers) and `DOCKER_GID` (the answer of `stat -c %g /var/run/docker.sock`), then:

```bash
mkdir -p /var/tmp/fiq-jenkins
```

```bash
docker compose -f docker-compose.jenkins.yml up --build -d
```

Open http://localhost:8090 and sign in as `admin`. This Jenkins controls the Docker of your machine, which amounts to administrator rights: keep it local and never give it a public address.

**Build on every push.** Jenkins asks the repository every 5 minutes whether `main` has changed, and builds if it has. It asks rather than being called by GitHub, because a webhook would need this Jenkins to be open to the internet. For a private GitHub repository, set in `.env`:

| Variable | Value |
|---|---|
| `FIQ_REPO` | `https://github.com/<you>/<repository>.git` |
| `GITHUB_TOKEN` | A fine-grained token for this repository only, with *Contents: Read-only* |

Without them it watches the commits on this computer. Builds only happen while Jenkins is running; pushes made meanwhile are picked up at the next start, as one build of the latest commit.

**What a push does not check.** The browser tests (`E2E`) and the security scan (`SECURITY`) are off by default, because the full stack needs about 4 GB of free memory. Before a release, use *Build with Parameters* and tick both.

On an existing Jenkins, create a pipeline from this repository. The agent needs Docker with Compose and about 6 GB of memory.

## Environment variables

[`.env.example`](../.env.example) lists all of them with comments. Required: the five passwords, `INTERNAL_JWT_SECRET` (32 characters or more) and `FIQ_PEPPER`. Compose refuses to start without them. Apply changes with `docker compose up -d`.

## Open it on phones

`./scripts/share.sh` adds three containers from [`docker-compose.share.yml`](../docker-compose.share.yml) next to the running copy, which is neither restarted nor changed: a gateway that only knows the public https address (secure cookies), a web server without any port on this computer, and the ngrok tunnel. `./scripts/share.sh stop` removes them.

- **First visit**: the free plan shows a page of ngrok with a *Visit Site* button, once per phone.
- **Install**: Android: open the address in Chrome, ⋮ → *Add to Home screen* → *Install*; fiQ then appears in the Share menu of other apps. iPhone: open it in Safari, Share → *Add to Home Screen*; iPhones cannot share into a web app, so copy the message and press *Paste*. The manifest is requested with cookies (`crossorigin="use-credentials"`), otherwise ngrok answers it with its own page and no phone offers to install.
- **Visitor address**: ngrok appends it and nginx trusts only the last one, so rate limits cannot be dodged with a made-up header. A room on one Wi-Fi has one address, so the limits of this entrance are 6 times wider (`FIQ_SHARE_RATE_LIMIT_FACTOR`).
- **Guests**: *Try without an account* opens an empty account. Off with `FIQ_GUESTS=false`.
- **Email** still goes to the local mailbox at port 8025, so registering with a real address from a phone needs the link from there. Guests do not need it.
- **Google sign-in** works from the public address only after adding `https://<your domain>/api/v1/auth/oidc/callback` to the authorised redirect addresses in Google Cloud.
- Anyone with the address can open it and try the demo accounts, the administrator included. Their password is set on the first start of an empty database, so choose your own `FIQ_DEMO_PASSWORD` before that start, share the address only with the room, and stop the tunnel afterwards.
