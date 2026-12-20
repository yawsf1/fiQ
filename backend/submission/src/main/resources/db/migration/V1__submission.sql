create table submission (
    id              uuid primary key,
    user_id         uuid        not null,
    idempotency_key text        not null,
    kind            text        not null check (kind in ('TEXT', 'URL', 'PHONE', 'RIB', 'IMAGE', 'VOICE')),
    content         text,
    content_hash    text,
    locale          text        not null,
    status          text        not null check (status in ('RECEIVED', 'ANALYZING', 'NEEDS_INPUT', 'COMPLETED', 'FAILED')),
    duplicate       boolean     not null default false,
    risk            text check (risk in ('LOW', 'UNKNOWN', 'ELEVATED', 'HIGH', 'CONFIRMED_CAMPAIGN')),
    score           double precision,
    category        text,
    language        text,
    result          jsonb,
    campaign_id     uuid,
    campaign_name   text,
    campaign_status text,
    demo            boolean     not null default false,
    created_at      timestamptz not null default now(),
    completed_at    timestamptz,
    unique (user_id, idempotency_key)
);
create index submission_history on submission (user_id, created_at desc);
create index submission_dedupe on submission (user_id, content_hash);
create index submission_campaign on submission (campaign_id) where campaign_id is not null;
create index submission_stuck on submission (created_at) where status in ('RECEIVED', 'ANALYZING');

-- Uploaded bytes live here only until text has been extracted, then the row is deleted.
create table pending_media (
    submission_id uuid primary key references submission on delete cascade,
    mime          text  not null,
    bytes         bytea not null
);

create table ai_call (
    id             bigint generated always as identity primary key,
    provider       text        not null,
    model          text        not null,
    prompt_version text        not null,
    outcome        text        not null,
    latency_ms     int         not null,
    input_tokens   int         not null default 0,
    output_tokens  int         not null default 0,
    at             timestamptz not null default now()
);
create index ai_call_recent on ai_call (at desc);
