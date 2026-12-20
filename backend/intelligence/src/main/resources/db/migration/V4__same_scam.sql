-- Which known scam a report tells, whatever its words: the link between messages that share no sentence. Null when fiQ is not sure.
alter table report add column scam text;
-- How the report joined its campaign, so a moderator can judge the weaker links first.
alter table report add column linked_by text check (linked_by in ('DETAIL', 'WORDING', 'MEANING', 'MODERATOR'));
create index report_scam on report (scam, created_at) where status = 'ACCEPTED' and scam is not null;
-- The scam most of its reports tell.
alter table campaign add column scam text;
create index campaign_scam on campaign (scam, last_seen) where status <> 'REJECTED' and scam is not null;
