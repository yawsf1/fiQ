create table outbox (
    seq            bigint generated always as identity primary key,
    id             uuid        not null unique,
    type           text        not null,
    payload        jsonb       not null,
    correlation_id text,
    created_at     timestamptz not null default now(),
    published_at   timestamptz
);
-- The relay only ever scans unpublished rows.
create index outbox_pending on outbox (seq) where published_at is null;

create table processed_event (
    consumer     text        not null,
    event_id     uuid        not null,
    processed_at timestamptz not null default now(),
    primary key (consumer, event_id)
);
