-- What the network can see across banks: a scrambled account, a scrambled payer, never a name.
alter table trust_check add column beneficiary text;
alter table trust_check add column payer text;
alter table trust_check add column decision text check (decision in ('ALLOW', 'WARN', 'HOLD'));
-- Only organizations on a paid plan feed the shared pattern, so free sandboxes cannot invent one.
alter table trust_check add column counts boolean not null default false;
create index trust_check_beneficiary on trust_check (beneficiary, at desc) where beneficiary is not null;

-- Sent to a bank whose customers already paid an account that has since become dangerous.
create table payment_alert (
    id          uuid primary key,
    org_id      uuid        not null,
    beneficiary text        not null,
    subject     text        not null,
    verdict     text        not null check (verdict in ('HIGH_RISK', 'CONFIRMED_CAMPAIGN')),
    payments    int         not null,
    amount_mad  bigint      not null,
    last_paid   timestamptz not null,
    outcome     text check (outcome in ('CONTACTED', 'RECALLED', 'DISMISSED')),
    handled_by  text,
    handled_at  timestamptz,
    demo        boolean     not null default false,
    created_at  timestamptz not null default now(),
    unique (org_id, beneficiary)
);
create index payment_alert_org on payment_alert (org_id, created_at desc);
