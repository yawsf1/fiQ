-- The public counters read every payment; from this index they read only the four columns they need, already sorted by bank.
create index trust_check_figures on trust_check (org_id) include (decision, amount_mad, demo) where counts and kind = 'TRANSACTION';
