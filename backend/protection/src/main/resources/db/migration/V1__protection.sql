create table incident (
    id            uuid primary key,
    user_id       uuid        not null,
    scenario      text        not null,
    status        text        not null default 'OPEN' check (status in ('OPEN', 'RESOLVED')),
    occurred_at   timestamptz,
    amount_mad    int,
    notes         text,
    submission_id uuid,
    created_at    timestamptz not null default now()
);
create index incident_user on incident (user_id, created_at desc);

create table incident_step (
    incident_id uuid not null references incident on delete cascade,
    code        text not null,
    position    int  not null,
    done_at     timestamptz,
    primary key (incident_id, code)
);

create table evidence (
    id          uuid primary key,
    incident_id uuid        not null references incident on delete cascade,
    type        text        not null check (type in ('TRANSACTION', 'MESSAGE', 'PHONE', 'LINK', 'ACCOUNT', 'SCREENSHOT', 'OTHER')),
    detail      text        not null,
    happened_at timestamptz,
    created_at  timestamptz not null default now()
);
create index evidence_incident on evidence (incident_id, happened_at);

create table notification (
    id         uuid primary key,
    user_id    uuid        not null,
    template   text        not null,
    category   text        not null,
    params     jsonb       not null,
    link       text,
    read_at    timestamptz,
    created_at timestamptz not null default now()
);
create index notification_user on notification (user_id, created_at desc);
create index notification_unread on notification (user_id) where read_at is null;

create table email_delivery (
    id         uuid primary key,
    template   text        not null,
    status     text        not null check (status in ('SENT', 'FAILED')),
    at         timestamptz not null default now()
);
create index email_delivery_recent on email_delivery (at desc);
