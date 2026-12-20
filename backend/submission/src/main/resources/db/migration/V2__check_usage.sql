-- The daily allowance counts checks that were made, not checks that still exist: deleting one must not give it back.
create table check_usage (
    submission_id uuid primary key,
    user_id       uuid        not null,
    at            timestamptz not null default now()
);
create index check_usage_window on check_usage (user_id, at);

insert into check_usage(submission_id, user_id, at)
select id, user_id, created_at from submission where not demo and created_at > now() - interval '24 hours';
