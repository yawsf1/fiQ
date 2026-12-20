create table users (
    id              uuid primary key,
    email           text        not null unique check (email = lower(email)),
    name            text        not null,
    password_hash   text,
    role            text        not null default 'USER' check (role in ('USER', 'MODERATOR', 'ADMIN')),
    status          text        not null default 'ACTIVE' check (status in ('ACTIVE', 'SUSPENDED')),
    email_verified  boolean     not null default false,
    language        text        not null default 'fr',
    failed_attempts int         not null default 0,
    locked_until    timestamptz,
    demo            boolean     not null default false,
    created_at      timestamptz not null default now(),
    version         bigint      not null default 0
);

create table one_time_token (
    hash       text primary key,
    user_id    uuid        not null references users on delete cascade,
    purpose    text        not null check (purpose in ('VERIFY_EMAIL', 'RESET_PASSWORD')),
    expires_at timestamptz not null,
    used_at    timestamptz
);
create index one_time_token_user on one_time_token (user_id, purpose);

create table oauth_identity (
    provider text not null,
    subject  text not null,
    user_id  uuid not null references users on delete cascade,
    primary key (provider, subject)
);
create index oauth_identity_user on oauth_identity (user_id);

create table security_event (
    id      bigint generated always as identity primary key,
    user_id uuid        not null references users on delete cascade,
    type    text        not null,
    ip      text,
    agent   text,
    at      timestamptz not null default now()
);
create index security_event_user on security_event (user_id, at desc);
