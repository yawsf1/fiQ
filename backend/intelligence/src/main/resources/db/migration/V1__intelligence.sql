create table campaign (
    id                 uuid primary key,
    name               text        not null,
    description        text,
    category           text        not null,
    status             text        not null default 'CANDIDATE' check (status in ('CANDIDATE', 'VERIFIED', 'REJECTED')),
    confidence         double precision not null default 0,
    report_count       int         not null default 0,
    reporter_count     int         not null default 0,
    first_seen         timestamptz not null default now(),
    last_seen          timestamptz not null default now(),
    demo               boolean     not null default false
);
create index campaign_recent on campaign (last_seen desc) where status <> 'REJECTED';

create table report (
    id              uuid primary key,
    reporter        text        not null,
    content_hash    text        not null,
    text            text        not null,
    language        text,
    category        text        not null,
    risk            text        not null,
    score           double precision not null,
    region          text,
    embedding       public.vector(384) not null,
    embedding_model text        not null,
    campaign_id     uuid references campaign,
    similarity      double precision,
    status          text        not null default 'ACCEPTED' check (status in ('ACCEPTED', 'REJECTED')),
    demo            boolean     not null default false,
    created_at      timestamptz not null default now(),
    unique (reporter, content_hash)
);
create index report_campaign on report (campaign_id, created_at);
create index report_radar on report (created_at, region) where status = 'ACCEPTED';
create index report_embedding on report using hnsw (embedding public.vector_cosine_ops);

create table indicator (
    id         uuid primary key,
    type       text        not null check (type in ('URL', 'DOMAIN', 'PHONE', 'RIB')),
    value      text        not null,
    display    text        not null,
    status     text        not null default 'REPORTED' check (status in ('REPORTED', 'CONFIRMED', 'CLEARED')),
    first_seen timestamptz not null default now(),
    last_seen  timestamptz not null default now(),
    demo       boolean     not null default false,
    unique (type, value)
);

-- One row per person and indicator, which is what makes "independent reporters" mean something.
create table sighting (
    indicator_id uuid        not null references indicator on delete cascade,
    reporter     text        not null,
    stance       text        not null default 'CONFIRM' check (stance in ('CONFIRM', 'DISPUTE')),
    reports      int         not null default 1,
    at           timestamptz not null default now(),
    primary key (indicator_id, reporter)
);

create table report_indicator (
    report_id    uuid not null references report on delete cascade,
    indicator_id uuid not null references indicator on delete cascade,
    primary key (report_id, indicator_id)
);
create index report_indicator_reverse on report_indicator (indicator_id);

create table dispute (
    id           uuid primary key,
    indicator_id uuid        not null references indicator on delete cascade,
    user_id      uuid        not null,
    reason       text        not null,
    status       text        not null default 'OPEN' check (status in ('OPEN', 'ACCEPTED', 'REJECTED')),
    demo         boolean     not null default false,
    created_at   timestamptz not null default now(),
    resolved_at  timestamptz
);
create unique index dispute_one_open on dispute (indicator_id, user_id) where status = 'OPEN';
create index dispute_queue on dispute (created_at) where status = 'OPEN';

-- Evidence and moderation history, append only.
create table history (
    id          bigint generated always as identity primary key,
    target_type text        not null check (target_type in ('CAMPAIGN', 'INDICATOR', 'REPORT')),
    target_id   uuid        not null,
    action      text        not null,
    actor       text,
    note        text,
    at          timestamptz not null default now()
);
create index history_target on history (target_type, target_id, at desc);
create index history_recent on history (at desc);
