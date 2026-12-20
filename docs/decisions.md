# Decisions

Each entry: what was decided, why, and what it costs.

### 1. Seven services instead of nine
The brief lists nine candidate services and asks to avoid unnecessary ones. Organisation and billing live with profiles in `account`, and notifications live in `protection`. They share data and would fail together. Each extra JVM costs roughly 250 MB, which matters on a laptop. *Cost*: `account` is the largest service. Billing has its own classes and tables, so it can be moved out later.

### 2. Sessions in the gateway, not tokens in the browser
The browser holds one opaque `HttpOnly` cookie. The session lives in Redis and can be ended at once. Services receive a 60-second token signed by the gateway. *Cost*: the gateway needs Redis to sign anyone in.

### 3. One PostgreSQL, one schema and role per service
A service cannot read another's tables because its role has no right to. One server keeps the demo light. *Cost*: the services share a failure point.

### 4. Outbox and inbox instead of distributed transactions
Publishing directly would lose events when the broker is down, or announce changes that were rolled back. *Cost*: a short delay, and consumers must be idempotent.

### 5. The model advises, it does not decide
Rules and shared reports carry the score. A model alone can reach ELEVATED, never HIGH, and cannot erase strong evidence. "Confirmed campaign" needs a human moderator. *Cost*: some unusual scams that only a model spots stay at ELEVATED.

### 6. Built-in embedding by default
Similarity search uses a deterministic 384-dimension embedding computed locally, so fiQ runs without a key and nothing leaves the machine. An OpenAI-compatible endpoint can replace it. *Cost*: it recognises variants of the same message, not paraphrases with entirely different words. Switching models does not re-embed old reports.

### 7. Simulated payments with real states
Payments go through PENDING, PROCESSING, then SUCCEEDED or FAILED, settled by an event consumer. Only settlement grants a plan. The page never decides the outcome. *Cost*: none of the rules of a real payment provider are covered.

### 8. Reporters are pseudonyms in shared data
`intelligence` stores an HMAC of the user id. Counting independent people works, finding them does not, not even for moderators. *Cost*: changing `FIQ_PEPPER` breaks the link to past reports.

### 9. Polling for results
The result page asks again every second or so while an analysis runs. WebSockets would add a stateful channel for a wait of a few seconds. *Cost*: a few extra small requests.

### 10. JDK HTTP sender for traces
The default OpenTelemetry sender brings OkHttp 5, which shadows the OkHttp 4 required by Spring AI's client and breaks every AI call at runtime. The JDK sender removes the conflict. `AiRouterTest` makes real HTTP calls so this cannot return unnoticed.
