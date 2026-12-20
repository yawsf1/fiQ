create table profile (
    user_id        uuid primary key,
    email          text        not null unique,
    name           text        not null,
    language       text        not null default 'fr' check (language in ('en', 'fr', 'ar')),
    theme          text        not null default 'system' check (theme in ('system', 'light', 'dark')),
    region         text,
    contribute     boolean     not null default true,
    email_alerts   boolean     not null default true,
    campaign_alerts boolean    not null default true,
    created_at     timestamptz not null default now()
);

create table organization (
    id         uuid primary key,
    name       text        not null,
    sector     text        not null check (sector in ('BANK', 'FINTECH', 'COMMERCE', 'TELECOM', 'PUBLIC', 'OTHER')),
    demo       boolean     not null default false,
    created_at timestamptz not null default now()
);

create table org_member (
    org_id    uuid        not null references organization on delete cascade,
    user_id   uuid        not null references profile on delete cascade,
    role      text        not null check (role in ('OWNER', 'ADMIN', 'ANALYST', 'DEVELOPER', 'VIEWER')),
    joined_at timestamptz not null default now(),
    primary key (org_id, user_id)
);
create index org_member_user on org_member (user_id);

create table family (
    id         uuid primary key,
    name       text        not null,
    owner_id   uuid        not null references profile on delete cascade,
    created_at timestamptz not null default now()
);

-- share_level is chosen by the member themselves and defaults to sharing nothing.
create table family_member (
    family_id      uuid        not null references family on delete cascade,
    user_id        uuid        not null unique references profile on delete cascade,
    share_level    text        not null default 'NONE' check (share_level in ('NONE', 'SUMMARY', 'FULL')),
    receive_alerts boolean     not null default true,
    joined_at      timestamptz not null default now(),
    primary key (family_id, user_id)
);

create table family_alert (
    id            uuid primary key,
    family_id     uuid        not null references family on delete cascade,
    user_id       uuid        not null references profile on delete cascade,
    submission_id uuid        not null,
    risk          text        not null,
    category      text,
    message       text,
    manual        boolean     not null default false,
    created_at    timestamptz not null default now(),
    unique (family_id, submission_id)
);
create index family_alert_recent on family_alert (family_id, created_at desc);

create table invitation (
    id         uuid primary key,
    kind       text        not null check (kind in ('ORG', 'FAMILY')),
    target_id  uuid        not null,
    email      text        not null,
    role       text,
    token_hash text        not null unique,
    invited_by uuid        not null references profile on delete cascade,
    status     text        not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED')),
    expires_at timestamptz not null,
    created_at timestamptz not null default now()
);
create unique index invitation_one_pending on invitation (kind, target_id, email) where status = 'PENDING';
create index invitation_email on invitation (email) where status = 'PENDING';

create table plan (
    code          text primary key,
    audience      text    not null check (audience in ('USER', 'ORG')),
    price_mad     int     not null check (price_mad >= 0),
    custom        boolean not null default false,
    daily_checks  int     not null default 0,
    family_seats  int     not null default 0,
    org_seats     int     not null default 0,
    monthly_calls int     not null default 0,
    position      int     not null
);
insert into plan values
    ('FREE',       'USER', 0,   false, 20,  2, 0,   0,      1),
    ('FAMILY',     'USER', 29,  false, 200, 6, 0,   0,      2),
    ('SANDBOX',    'ORG',  0,   false, 0,   0, 3,   100,    3),
    ('STARTER',    'ORG',  199, false, 0,   0, 5,   5000,   4),
    ('BUSINESS',   'ORG',  499, false, 0,   0, 25,  50000,  5),
    ('ENTERPRISE', 'ORG',  0,   true,  0,   0, 250, 500000, 6);

create table subscription (
    id                 uuid primary key,
    owner_type         text        not null check (owner_type in ('USER', 'ORG')),
    owner_id           uuid        not null,
    plan               text        not null references plan,
    next_plan          text references plan,
    status             text        not null check (status in ('ACTIVE', 'CANCELLING', 'ENDED', 'PAST_DUE')),
    current_period_end timestamptz not null,
    created_at         timestamptz not null default now(),
    version            bigint      not null default 0
);
-- At most one live subscription per owner, enforced by the database.
create unique index subscription_live on subscription (owner_type, owner_id) where status <> 'ENDED';

create table payment (
    id              uuid primary key,
    idempotency_key text        not null,
    owner_type      text        not null,
    owner_id        uuid        not null,
    created_by      uuid        not null,
    plan            text        not null references plan,
    reason          text        not null check (reason in ('SUBSCRIBE', 'UPGRADE', 'RENEWAL')),
    amount_mad      int         not null,
    status          text        not null check (status in ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'REFUNDED')),
    method          text,
    failure_code    text,
    invoice_number  text unique,
    created_at      timestamptz not null default now(),
    settled_at      timestamptz,
    version         bigint      not null default 0,
    unique (created_by, idempotency_key)
);
create index payment_owner on payment (owner_type, owner_id, created_at desc);
create sequence invoice_seq start 1001;

create table audit_event (
    id      bigint generated always as identity primary key,
    org_id  uuid        not null,
    actor   uuid,
    action  text        not null,
    detail  text,
    at      timestamptz not null default now()
);
create index audit_event_org on audit_event (org_id, at desc);
