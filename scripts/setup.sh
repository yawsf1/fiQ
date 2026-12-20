#!/usr/bin/env bash
# Creates .env with random secrets. Never overwrites an existing file.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -f .env ]; then echo ".env already exists, left untouched."; exit 0; fi
umask 077
while IFS= read -r line; do
  if [[ "$line" == *=generate ]]; then echo "${line%%=*}=$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')"; else echo "$line"; fi
done < .env.example > .env
echo "Created .env with fresh secrets."
