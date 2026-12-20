-- Consent applies to what is received after it was given, however late the analysis event arrives.
alter table family_member add column consent_at timestamptz not null default now();
