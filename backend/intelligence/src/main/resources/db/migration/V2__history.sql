-- Old reports keep their words but not their vector: a campaign is recognised from a few representative messages.
alter table report alter column embedding drop not null;
create index report_created on report (created_at desc);
