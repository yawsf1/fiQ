# Technical questions: revision sheet

Checked against the code on 25 December 2026. The sentences marked **À dire** are ready to say in French.

## 1. The architectures, and where each one is

| Architecture or pattern | Where in fiQ | Why |
|---|---|---|
| **Client-server, single-page app** | React in the browser, JSON API behind it | One interface for phones, computers and four languages |
| **Feature-based components** | React code in `features/`, with shared `design/` and `lib/` | One folder per subject: check, radar, family, orgs… |
| **Microservices** | 7 Spring Boot services, split by business subject | Each part can fail, restart and change alone |
| **API gateway** | `gateway`, the only way in to the services | Sessions, CSRF and rate limits in one place |
| **MVC, in layers** | Inside each service: `controller → service → repository → model`. The view is React | Everyone knows where a rule or a query is. A test breaks the build if a layer is bypassed |
| **Event-driven** (publish/subscribe) | RabbitMQ, topic exchange `fiq.events`, 11 event types | The sender does not wait for the others |
| **Database per service** | 1 PostgreSQL server, 1 schema and 1 role per service | A service has no right to read another's tables |
| **Outbox and inbox** | In every service that has a database | No event lost, none applied twice |
| **Circuit breaker** | Resilience4j, on calls between services and to the AI | A broken part does not block the rest |

**À dire (30 s) :** « fiQ est une application web React, avec un serveur en microservices Spring Boot. Une passerelle contrôle chaque accès. Chaque service suit le modèle MVC et possède ses propres données. Les services se parlent en HTTP quand il faut une réponse tout de suite, et par RabbitMQ quand cela peut attendre. »

## 2. The seven services

| Service | Its job |
|---|---|
| `gateway` | Entrance: sessions, CSRF, rate limits, routing. No business rule, no database |
| `identity` | Accounts, passwords, email links, Google sign-in |
| `account` | Profiles, families, organisations, roles, plans, simulated payments |
| `submission` | Receives messages, reads screenshots, analyses, calls the AI |
| `intelligence` | Reports, reputation, campaigns, moderation, radar |
| `trust` | The banks' API: keys, quotas, transfer decisions |
| `protection` | First aid, incidents, notifications, email |

`common` is a shared library, not a service. Say "seven services, gateway included".

## 3. Two journeys to know by heart

### A bank checks a transfer (synchronous)

1. The bank calls `POST /api/trust/v1/transactions/assess` with its key, the account (RIB) and the amount.
2. The gateway limits the traffic and notes the real address. `trust` checks the key, its rights, its allowed addresses and the monthly quota.
3. The RIB becomes a fingerprint (HMAC). `trust` asks `intelligence` for its reputation and looks for the unusual pattern in recent payments.
4. The answer is a decision with its reasons.

| Decision | When |
|---|---|
| `ALLOW` | Nothing reported, nothing unusual |
| `WARN` | A few reports under 10,000 MAD, **or** the unusual pattern alone |
| `HOLD` | High risk, confirmed campaign, or reports from 10,000 MAD |

**The unusual pattern:** at least 3 other payers, in 3 banks, within 2 hours, to an account first seen less than 48 hours ago. Alone it only warns. With one report it suspends.

### A person checks a message (asynchronous)

1. `submission` saves the message and its event in **one transaction**, and answers `202` at once.
2. RabbitMQ hands over the work. The page asks for the result about every second.
3. The analysis runs: clean the text → rules → own model → similar known scams → reputation → AI only if in doubt.
4. If the person agreed to share, `intelligence` receives a report without a name.
5. Three different people with the same scam open a **possible** campaign. Only a human moderator confirms it.

## 4. The AI

**What is ours**
- **Rules**: concepts (code, card, urgency, fee) in Darija, Arabizi, French, Arabic and English.
- **PatternModel**: a **logistic regression** trained by us. Words, word pairs, letter groups and scam moves are hashed into 262,144 weights. About 60 kB, under a millisecond, no internet.
- **Library**: 86 scam families written by us, expanded into 16,900 messages. Compared by vectors of 384 numbers (pgvector, HNSW index, cosine distance).

**What is not ours**
- A language model (`gpt-oss-20b` through Groq, then OpenRouter), called only when fiQ hesitates. Groq's Whisper for voice notes. Tesseract, on our server, reads screenshots.

**The score:** `1 − ∏(1 − weight)`. Each clue removes part of the doubt. Example: weights 0.75, 0.55, 0.50 and 0.20 give 96%.

| Level | Score |
|---|---|
| Suspicious (`ELEVATED`) | from 0.35 |
| High (`HIGH`) | from 0.68, never from the AI alone |

**The AI is skipped** at 92% sure of a scam, or 95% sure the message is ordinary with no rule triggered.

**Measured results, without external AI**, on 97 messages never used for tuning:

| | |
|---|---|
| Scams recognised (recall) | 38 of 47, **81%** |
| Alerts that were right (precision) | 38 of 41, **93%** |
| Ordinary messages wrongly flagged | 3 of 50, **6%** |

The 9 missed: 8 answered "not sure", 1 answered low risk. Never quote the 98% of all 823 messages as the result: most of them were used for tuning.

## 5. Security in eight points

1. **Passwords**: Argon2id, slow on purpose. Never stored in clear.
2. **Session**: an unreadable cookie (`HttpOnly`, `SameSite=Lax`). The session is in Redis and ends after 24 hours at most.
3. **Between services**: a JWT signed by the gateway (HS256), valid for 60 seconds. The browser never sees it.
4. **CSRF** token on every change, and a strict content policy (CSP) against injected scripts.
5. **API keys**: shown once, stored as HMAC, limited by right, by address and in time.
6. **RIB**: stored as HMAC with a secret, never in clear. Customers are never named.
7. **SSRF**: a reported link cannot reach our internal machines. The address is checked after DNS and at each redirect.
8. **Containers**: no root, read-only files, internal network. Only nginx has the application's port.

## 6. Probable questions

### Architecture

**Pourquoi des microservices pour un projet d'école ?**
À dire : « Parce que les besoins sont différents : l'API des banques doit rester rapide, même pendant une longue analyse de message. Le prix, c'est plus de complexité et de mémoire. Pour une petite équipe, un monolithe bien découpé serait aussi un bon choix. »

**Pourquoi un seul PostgreSQL ?**
À dire : « Chaque service a son schéma et son rôle, donc il ne peut pas lire les tables d'un autre. Un seul serveur suffit pour la démonstration. C'est un point de panne commun, à séparer en production. »

**Pourquoi RabbitMQ et pas Kafka ?**
À dire : « Nous avons des tâches à distribuer, avec des essais répétés et une file de secours. RabbitMQ fait cela simplement. Kafka serait utile pour un très gros flux, ou pour relire tout l'historique. »

**Et si RabbitMQ tombe ?**
À dire : « L'événement est déjà écrit dans la base, dans la même transaction que la donnée : c'est l'outbox. Il part quand RabbitMQ revient. »

**Un message peut-il être traité deux fois ?**
À dire : « Il peut arriver deux fois, mais il n'est appliqué qu'une fois : l'inbox garde son identifiant. Après trois essais ratés, il va dans une file de secours. »

**Et si un service tombe ?**
À dire : « Cela dépend. Sans l'IA, ou sans la réputation, un message est quand même analysé. Pour une banque, si la réputation ne répond pas, l'appel échoue, et la banque applique ses contrôles habituels. »

**Les données sont-elles toujours à jour partout ?**
À dire : « À l'intérieur d'un service, oui, grâce aux transactions. Entre services, c'est une cohérence à terme, avec un petit délai, souvent moins d'une seconde quand tout va bien. »

**Où est le MVC ?**
À dire : « La vue est React. Le contrôleur et le modèle sont dans chaque service. Les règles sont dans la couche service, et le SQL seulement dans les repositories. »

**Quelle est l'architecture du frontend ? Est-ce du MVC ?**
À dire : « Non, pas dans React. Le frontend est organisé par fonctionnalité, avec des composants. Les données descendent vers les composants, et les actions remontent. Tous les appels au serveur passent par un seul fichier. À l'échelle de tout le projet, le frontend est la vue du MVC. »

**Pourquoi pas Redux ?**
À dire : « Presque tout notre état vient du serveur. TanStack Query le charge, le garde en cache et le met à jour. Le reste tient dans l'état local des composants. »

**Pourquoi pas de WebSocket ?**
À dire : « L'attente dure quelques secondes. Demander le résultat chaque seconde est plus simple, et suffit. »

### AI

**Est-ce vraiment de l'IA, ou juste ChatGPT ?**
À dire : « Nous avons notre propre modèle, une régression logistique entraînée par nous. Elle marche sans internet. Le grand modèle externe n'est qu'un second avis quand fiQ hésite. »

**D'où viennent les données d'entraînement ?**
À dire : « Nous les avons écrites, à partir de descriptions publiques d'arnaques marocaines. Ce ne sont pas de vrais messages. C'est notre limite principale, et le but du pilote. »

**Pourquoi 81 % seulement ?**
À dire : « Parce que nous l'avons mesuré sur des messages jamais vus, dont plus de la moitié sont des cas limites. Sur les cas clairs, c'est 96 %. Et sur les 9 manqués, fiQ a répondu 8 fois "pas sûr". »

**L'arnaqueur peut-il tromper l'IA avec un ordre caché ?**
À dire : « Le message est isolé entre deux balises aléatoires et traité comme du texte. L'IA doit répondre dans un format fixe, et elle ne peut pas annuler une alerte forte. »

**Et s'il change les mots ?**
À dire : « Les déguisements comme "c0de" sont corrigés. Un message réécrit est reconnu quand fiQ en est sûr : 31 sur 60 dans notre test, sans erreur. Et si le compte bancaire reste le même, la banque peut encore l'arrêter. »

### Security and privacy

**Pourquoi pas un JWT dans le navigateur ?**
À dire : « Un jeton volé reste valable jusqu'à son expiration. Avec une session dans Redis, on peut la couper tout de suite, et JavaScript ne peut pas lire le cookie. »

**Pourquoi HMAC pour le RIB, et pas un simple hash ?**
À dire : « Un RIB n'a que 24 chiffres et une structure connue : on pourrait essayer les possibilités. HMAC ajoute un secret, sans lequel ces essais ne servent à rien. »

**C'est anonyme ?**
À dire : « Non, c'est pseudonyme. Le même compte donne la même empreinte, sinon on ne pourrait rien relier. C'est pour cela qu'il faut l'avis de la CNDP. »

**L'IA externe reçoit-elle des données personnelles ?**
À dire : « Les e-mails, codes, cartes et comptes sont retirés avant l'envoi. Les noms et numéros de téléphone écrits dans le message peuvent rester lors de l'analyse. Une banque pourrait demander un modèle hébergé au Maroc, ou couper l'IA. »

**Des concurrents peuvent-ils signaler un innocent ?**
À dire : « Il faut trois personnes différentes pour ouvrir une campagne, et un humain pour la confirmer. La personne visée peut contester. Trois comptes complices peuvent quand même ouvrir une campagne "possible". »

### Banks and scale

**Est-ce assez rapide pour un virement instantané ?**
À dire : « Dans la démonstration, la réponse prend quelques dizaines de millisecondes sur un ordinateur portable. L'API n'appelle jamais l'IA. Nous n'avons pas encore fait de test avec le volume d'une vraie banque. »

**Comment supporter des millions de virements ?**
À dire : « Les services ne gardent pas les sessions en mémoire : on peut lancer plusieurs copies de chacun. Ensuite, il faudrait des copies de PostgreSQL et découper la table des vérifications par mois. Ce n'est pas encore fait. »

**Pourquoi 3 banques, 2 heures et 48 heures ?**
À dire : « Ce sont des seuils que nous avons choisis, pas encore réglés sur de vraies données. C'est pour cela que ce signal seul avertit, et ne bloque jamais. »

**Comment testez-vous ?**
À dire : « Trois niveaux : tests unitaires, tests de chaque service avec de vrais PostgreSQL, Redis et RabbitMQ, puis parcours complets dans un navigateur. Jenkins les lance à chaque envoi, sauf les parcours et l'analyse de sécurité, lancés à la demande. »

**Qu'est-ce qui manque pour la production ?**
À dire : « La haute disponibilité, des sauvegardes automatiques, un coffre pour les secrets, la double authentification, un audit de sécurité indépendant et l'avis de la CNDP. »

## 7. Technologies, one reason each

| Technology | Reason |
|---|---|
| Java 21, Spring Boot 4 | Mature, common in banks, virtual threads for many waiting calls |
| Spring Cloud Gateway | Ready-made routing, our own security rules on top |
| PostgreSQL 17 + pgvector | Data and similarity search in one database |
| Redis 7 | Sessions, rate limits and short caches |
| RabbitMQ 4 | Reliable tasks between services |
| React 19, TypeScript, Vite 8, Tailwind 4 | Typed interface; the types come from the API itself (OpenAPI) |
| Flyway | Every database change is a versioned file |
| Docker Compose | One command starts everything |
| Jenkins | Tests on every push |
| Prometheus, Grafana, Jaeger | Measures, charts, the path of one request |

## 8. Never say this

| Avoid | Say instead |
|---|---|
| "fiQ detects all scams" | "81% on messages it had never seen" |
| "Banks already use it" | "We are looking for a first pilot bank" |
| "The data is anonymous" | "It is pseudonymised" |
| "These are real figures" | "The dashboard uses invented demonstration data" |
| "Nobody else does this" | "We found no public equivalent in Morocco" |
| "Kubernetes", "Kafka" | They are not in the project |

**If you don't know:** « Je ne l'ai pas mesuré, donc je préfère ne pas donner de chiffre. Voici comment je le vérifierais. »

## 9. Where to show it

- Whole system: [system design](../diagrams/system-design.html)
- All classes: [class diagram](../diagrams/class-diagram.html)
- Detailed slides (services, engine, failures, results): [presentation v2](fiq-presentation-v2.html)
- Reasons behind each choice: [decisions](../decisions.md). Honest limits: [limitations](../limitations.md)
