# Run fiQ

Run every command from the project folder:

```bash
cd ~/fiq
```

## The perfect run, step by step

For an ordinary day or a demonstration. Nothing is deleted.

**1. Make room.** Close other heavy programs, and Jenkins if it is running. fiQ needs about 4 GB of free memory before it starts:

```bash
free -h
```

**2. Start fiQ.** It takes one to three minutes, and the command ends when everything is ready:

```bash
docker compose up -d --wait
```

**3. Open it to phones**, if you want to (needs the internet):

```bash
./scripts/share.sh
```

**4. Check that it is ready.** This tests the containers, a real scam message, the radar, a sign-in and the phone link. It also wakes every service, so the first click is quick:

```bash
./scripts/check.sh
```

It must end with **Ready.** Otherwise, each `FAIL` line shows the command to run.

**5. Open** http://localhost:8088. The accounts and passwords are [below](#addresses), and the [demo guide](docs/demo-guide.md) says what to show.

**6. When you finish**, close the phone link and stop. Your data is kept:

```bash
./scripts/share.sh stop; docker compose stop
```

**Good to know**
- After a restart of the computer, fiQ starts again by itself unless you stopped it. Steps 3 and 4 are still worth doing.
- After changing the code, use [this command](#after-changing-the-code) instead of step 2.
- **Before a jury:** do all of this the evening before, and again 15 minutes before. Plug in the charger, and do not rebuild or delete anything on the day.

---

## All the ways to start

| I want | Keep my data and images | Delete everything, then rebuild |
|---|---|---|
| **The app only** | [A1](#a1-start-the-app) | [A2](#a2-delete-and-rebuild-the-app) |
| **Everything**: app, monitoring, Jenkins, phone link | [B1](#b1-start-everything) | [B2](#b2-delete-and-rebuild-everything) |

**First time on a new computer?** Create `.env` with fresh passwords, then use A2 or B2. An existing `.env` is never changed.

```bash
./scripts/setup.sh
```

---

## A. The app only

The app, its seven services, its database, cache and message queue, and the local mailbox. Needs about 4 GB of free memory.

### A1. Start the app

Nothing is deleted and nothing is rebuilt. Use this one every day.

```bash
docker compose up -d --wait
```

Stop it, keeping the data:

```bash
docker compose stop
```

### A2. Delete and rebuild the app

> **This permanently deletes every fiQ account, check and report.** Only the demo data comes back. To keep a copy, [back up](#back-up-the-database) first.

1. Delete the containers, the stored data and the built images. The phone link and monitoring are removed too, because they use the same network:

```bash
./scripts/share.sh stop; docker compose --profile monitoring down -v --remove-orphans && docker images -q 'fiq/*' | sort -u | xargs -r docker image rm -f
```

2. Build and start. This takes several minutes:

```bash
docker compose up -d --build --wait
```

The three years of demo history appear on the radar one or two minutes after the app opens.

---

## B. Everything

The app, plus Grafana, Prometheus, Jaeger, Jenkins and the public link for phones.

> With 8 GB of memory, everything can be slow. Don't let Jenkins build while you present: stop it first with `docker stop fiq-jenkins-jenkins-1`.

Jenkins needs `JENKINS_PASSWORD` and `DOCKER_GID` in `.env`. The phone link needs `NGROK_AUTHTOKEN` and `NGROK_DOMAIN`.

### B1. Start everything

Nothing you saved is deleted. Stopped monitoring containers are made again, because old ones can point to a network that no longer exists.

```bash
mkdir -p /var/tmp/fiq-jenkins && docker compose --profile monitoring rm -f grafana prometheus jaeger && TRACING_SAMPLING=1 docker compose --profile monitoring up -d --wait && docker compose -f docker-compose.jenkins.yml up -d && ./scripts/share.sh
```

Stop everything, keeping the data:

```bash
./scripts/share.sh stop; docker compose -f docker-compose.jenkins.yml stop; docker compose --profile monitoring stop
```

### B2. Delete and rebuild everything

> **This permanently deletes every fiQ account, check and report, the measurements, and the history of Jenkins builds.** Only the demo data comes back. Your code, `.env` and GitHub are not touched. To keep a copy, [back up](#back-up-the-database) first.

1. Delete the app and monitoring:

```bash
./scripts/share.sh stop; docker compose --profile monitoring down -v --remove-orphans && docker images -q 'fiq/*' | sort -u | xargs -r docker image rm -f
```

2. Delete Jenkins and its build history. Wait until no build is running:

```bash
docker compose -f docker-compose.jenkins.yml down --rmi local && rm -rf /var/tmp/fiq-jenkins
```

3. Build and start everything. This takes several minutes:

```bash
mkdir -p /var/tmp/fiq-jenkins && TRACING_SAMPLING=1 docker compose --profile monitoring up -d --build --wait && docker compose -f docker-compose.jenkins.yml up -d --build && ./scripts/share.sh
```

Jenkins has no history left, so it starts a first build by itself within about five minutes. Let it finish, or cancel it with the red ✕.

---

## Addresses

They open on this computer only, except the phone link.

| Tool | Address | User | Password (name in `.env`) | Use |
|---|---|---|---|---|
| **fiQ** | http://localhost:8088 | see below | `FIQ_DEMO_PASSWORD` | The app |
| **fiQ on phones** | `https://` + `NGROK_DOMAIN` | see below | `FIQ_DEMO_PASSWORD` | Public link. Press *Visit Site* once |
| **Mailpit** | http://localhost:8025 | none | none | Emails sent by fiQ (confirmation, password reset) |
| **Grafana** | http://localhost:3000 | `admin` | `GRAFANA_PASSWORD` | *fiQ* dashboard |
| **Jaeger** | http://localhost:16686 | none | none | The path of one request through the services |
| **Jenkins** | http://localhost:8090 | `admin` | `JENKINS_PASSWORD` | Automatic tests, job *fiq* |
| **Prometheus** | no address, read it through Grafana | | | Collects the measurements |

The first three ports can be changed in `.env`: `FIQ_PORT`, `MAILPIT_PORT`, `GRAFANA_PORT`.

### Show the passwords

They are not written here because this file goes to GitHub. This prints them in your terminal, so don't run it while sharing your screen:

```bash
grep -E '^(FIQ_DEMO|GRAFANA|JENKINS|POSTGRES|REDIS|RABBIT)_PASSWORD=' .env
```

### fiQ accounts

All of them use `FIQ_DEMO_PASSWORD`.

| Email | Role |
|---|---|
| `salma@demo.fiq.test` | Family plan, owner of the family |
| `fatima@demo.fiq.test` | Family member, shares only a warning |
| `karim@demo.fiq.test` | Family member, shares the message too |
| `nadia@demo.fiq.test` | Owner of the four demo banks: **live demonstration** |
| `yassir@demo.fiq.test` | Developer in one organisation, owner of another |
| `imane@demo.fiq.test` | Moderator |
| `admin@demo.fiq.test` | Administrator |

### Database, cache and queue

They have no port on purpose: only fiQ can reach them. These commands open them from the inside, without typing a password.

| Storage | User | Open it |
|---|---|---|
| PostgreSQL, database `fiq` | `fiq` | `docker compose exec postgres psql -U fiq fiq` |
| Redis | none | `docker compose exec redis redis-cli` |
| RabbitMQ | `fiq` | `docker compose exec rabbitmq rabbitmqctl list_queues` |

---

## Useful

### Back up the database

fiQ must be running.

```bash
mkdir -p ~/fiq-backups && docker compose exec -T postgres pg_dump -U fiq -Fc fiq > ~/fiq-backups/fiq-$(date +%m%d-%H%M).dump
```

### After changing the code

Keeps the data and rebuilds only what changed:

```bash
docker compose up -d --build --wait
```

### Free disk space

Deletes the build cache that nothing uses, **for all your Docker projects**. No data is lost, but the next builds are slower:

```bash
docker builder prune
```

Don't use `docker system prune --volumes` or `docker volume prune`: they can delete the data of your other projects.

### Something doesn't start

```bash
./scripts/check.sh
```

It names what is wrong and what to do. To look closer:

```bash
docker compose ps
```

```bash
docker compose logs --tail 50 gateway
```

Replace `gateway` with the service that is not *healthy*. The usual causes are too little free memory or a full disk. More help is in [operations](docs/operations.md#when-something-is-wrong).
