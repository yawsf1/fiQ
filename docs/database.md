# Database

One PostgreSQL 17 with pgvector. Each service has its own schema, role and Flyway history (`backend/<service>/src/main/resources/db/migration`). Dotted relations below cross schemas: they hold an id, never a foreign key.

Every schema also has `outbox` (events waiting to be published) and `processed_event` (events already applied).

## Identity and account

```mermaid
erDiagram
  users ||--o{ one_time_token : "confirm, reset"
  users ||--o{ oauth_identity : "OIDC"
  users ||--o{ security_event : ""
  users ||..|| profile : "same id"
  profile ||--o{ org_member : ""
  organization ||--|{ org_member : "role"
  family ||--|{ family_member : "share level, consent time"
  profile ||--o| family_member : "one family"
  family ||--o{ family_alert : ""
  plan ||--o{ subscription : ""
  plan ||--o{ payment : ""
  organization ||--o{ audit_event : ""
  users { uuid id PK
    text email UK
    text password_hash "Argon2id"
    text role "USER MODERATOR ADMIN"
    text status
    timestamptz locked_until }
  one_time_token { text hash PK "SHA-256, the token is only in the email"
    timestamptz expires_at
    timestamptz used_at }
  family_member { uuid user_id PK
    text share_level "NONE SUMMARY FULL"
    timestamptz consent_at }
  payment { uuid id PK
    text idempotency_key
    text status "PENDING PROCESSING SUCCEEDED FAILED CANCELLED REFUNDED"
    int amount_mad }
  subscription { uuid owner_id
    text plan
    timestamptz current_period_end }
```

`invitation` serves both families and organisations (`kind`, `target_id`).

## Submission and intelligence

```mermaid
erDiagram
  submission ||--o| pending_media : "deleted after reading"
  submission ||..o| report : "same id, with consent"
  campaign ||--o{ report : ""
  report ||--o{ report_indicator : ""
  indicator ||--o{ report_indicator : ""
  indicator ||--o{ sighting : "one per pseudonym"
  indicator ||--o{ dispute : ""
  submission { uuid id PK
    uuid user_id
    text idempotency_key "unique per user"
    text status "RECEIVED ANALYZING COMPLETED NEEDS_INPUT FAILED"
    jsonb result }
  report { uuid id PK
    text reporter "HMAC, not a user id"
    text text "personal data removed"
    vector embedding "384, HNSW cosine index"
    uuid campaign_id }
  campaign { uuid id PK
    text status "CANDIDATE VERIFIED REJECTED"
    float confidence
    int reporter_count }
  indicator { uuid id PK
    text type "URL DOMAIN PHONE RIB"
    text value "RIB stored as HMAC"
    text status "REPORTED CONFIRMED CLEARED" }
  known_scam { text family "traffic-fine, code-mistake…"
    text category
    text language
    text text "one variant"
    vector embedding "384, HNSW cosine index" }
```

`known_scam` is the library written by fiQ. It is filled in the background at the first start and again when the library changes. It has no link to `report`, because nobody reported it.

`history` records every moderation decision. `check_usage` counts the checks of the last 24 hours separately from `submission`, so deleting a check does not reset the allowance. `ai_allowance` counts the AI answers one pseudonym received today and is emptied after two days. `answer_count` holds totals per day, without people. Questions themselves are never stored. `report.scam` and `campaign.scam` name the known scam, and `report.linked_by` says whether a report joined by a shared detail, by its wording or by its meaning. `ai_call` stores model, outcome, latency and token counts, never the text.

## Trust and protection

```mermaid
erDiagram
  api_key ||--o{ trust_check : ""
  incident ||--|{ incident_step : ""
  incident ||--o{ evidence : ""
  api_key { uuid id PK
    uuid org_id
    text prefix "shown in lists"
    text secret_hash "HMAC"
    text_array scopes }
  monthly_usage { uuid org_id PK
    date month PK
    int used }
  trust_check { uuid id PK
    text subject "masked"
    text beneficiary "hashed account"
    text payer "hashed per bank"
    text decision
    text verdict }
  payment_alert { uuid id PK
    uuid org_id
    text beneficiary
    int payments
    text outcome }
  notification { uuid id PK
    uuid user_id
    text template "worded in the reader's language" }
```

## Choices worth knowing

- **Aggregates are recomputed from reports**, not incremented, so campaign numbers cannot drift.
- **Quota** is one atomic `insert … on conflict … where used < limit`, safe under parallel calls.
- **Opening campaigns** is serialised with an advisory lock, so two similar reports cannot open two campaigns.
- **Organisation ownership** changes lock the organisation row, so the last two owners cannot both leave.
