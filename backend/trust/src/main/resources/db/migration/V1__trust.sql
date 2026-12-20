create table api_key (
    id           uuid primary key,
    org_id       uuid        not null,
    name         text        not null,
    prefix       text        not null unique,
    secret_hash  text        not null,
    scopes       text[]      not null,
    simulator    boolean     not null default false,
    created_by   uuid        not null,
    created_at   timestamptz not null default now(),
    expires_at   timestamptz,
    revoked_at   timestamptz,
    last_used_at timestamptz,
    demo         boolean     not null default false
);
create index api_key_org on api_key (org_id, created_at desc);

create table trust_check (
    id         uuid primary key,
    org_id     uuid        not null,
    key_id     uuid references api_key,
    kind       text        not null check (kind in ('URL', 'DOMAIN', 'PHONE', 'RIB', 'TRANSACTION')),
    subject    text        not null,
    verdict    text        not null check (verdict in ('NO_KNOWN_RISK', 'CAUTION', 'HIGH_RISK', 'CONFIRMED_CAMPAIGN')),
    score      double precision not null,
    amount_mad int,
    latency_ms int         not null,
    demo       boolean     not null default false,
    at         timestamptz not null default now()
);
create index trust_check_org on trust_check (org_id, at desc);

create table monthly_usage (
    org_id uuid not null,
    month  date not null,
    used   int  not null default 0,
    primary key (org_id, month)
);

create table key_audit (
    id     bigint generated always as identity primary key,
    org_id uuid        not null,
    actor  text,
    action text        not null,
    detail text,
    at     timestamptz not null default now()
);
create index key_audit_org on key_audit (org_id, at desc);
