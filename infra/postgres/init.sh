#!/bin/sh
# One role and one schema per service: a service cannot read another service's tables.
set -e
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c 'create extension if not exists vector' -c 'revoke create on schema public from public'
for s in identity account submission intelligence trust protection; do
  psql -v ON_ERROR_STOP=1 -v pw="$DB_SERVICE_PASSWORD" -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<SQL
create role fiq_$s login password :'pw' connection limit 20;
create schema $s authorization fiq_$s;
alter role fiq_$s set search_path = $s, public;
SQL
done
