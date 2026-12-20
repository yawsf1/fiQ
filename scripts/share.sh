#!/usr/bin/env bash
# Opens this copy of fiQ to phones through a free ngrok tunnel, then prints the address.  ./scripts/share.sh [stop]
set -euo pipefail
cd "$(dirname "$0")/.."
compose() { docker compose -f docker-compose.yml -f docker-compose.share.yml "$@"; }
value() { sed -n "s/^$1=//p" .env 2>/dev/null | tail -1 | tr -d "\"' \r"; }

domain=$(value NGROK_DOMAIN); domain=${domain#https://}; domain=${domain%%/*}
if [ "${1:-}" = stop ]; then
  NGROK_DOMAIN=${domain:-none} NGROK_AUTHTOKEN=none compose rm -sf tunnel web-share gateway-share
  echo "The public address is closed. fiQ still runs on this computer."
  exit
fi
if [ -z "$domain" ] || [ -z "$(value NGROK_AUTHTOKEN)" ]; then
  cat >&2 <<'HELP'
Two free values are missing in .env:
  1. Create an account at https://dashboard.ngrok.com/signup
  2. NGROK_AUTHTOKEN  from https://dashboard.ngrok.com/get-started/your-authtoken
  3. NGROK_DOMAIN     from https://dashboard.ngrok.com/domains  (for example your-name.ngrok-free.app)
Then run this script again.
HELP
  exit 1
fi
export NGROK_DOMAIN=$domain
docker image inspect fiq/web fiq/gateway >/dev/null 2>&1 || { echo "Build and start fiQ first: docker compose up -d --build" >&2; exit 1; }
[ -n "$(docker compose ps -q --status running identity)" ] || { echo "Start fiQ first: docker compose up -d" >&2; exit 1; }
compose up -d --no-deps --wait gateway-share
compose up -d --no-deps --wait web-share
compose up -d --no-deps tunnel
for _ in $(seq 20); do
  if curl -fsS -m 5 -H 'ngrok-skip-browser-warning: 1' "https://$domain/healthz" >/dev/null 2>&1; then
    printf '\nfiQ is open to phones at  https://%s\n' "$domain"
    echo "Open that address on this computer too: its front page shows a QR code to scan."
    echo "The first visit shows a page of ngrok: press \"Visit Site\" once. Close everything with: ./scripts/share.sh stop"
    exit
  fi
  sleep 2
done
echo "The tunnel did not answer. Its last messages:" >&2
compose logs --tail 15 tunnel >&2
exit 1
