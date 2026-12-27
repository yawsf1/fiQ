-- A key may be limited to the servers of the bank: stolen, it is then useless elsewhere. Empty means from anywhere.
alter table api_key add column allowed_addresses text[] not null default '{}';
