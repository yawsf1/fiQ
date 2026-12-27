#!/usr/bin/env bash
# Is fiQ ready to be shown? Looks at the computer, the containers and the real answers of the app. Changes nothing.  ./scripts/check.sh
set -uo pipefail
cd "$(dirname "$0")/.."
bad=0
ok() { printf '  OK    %s\n' "$1"; }
no() { printf '  FAIL  %s\n        -> %s\n' "$1" "$2"; bad=1; }
note() { printf '  NOTE  %s\n' "$1"; }
value() { sed -n "s/^$1=//p" .env 2>/dev/null | tail -1 | tr -d "\"' \r"; }
running() { [ -n "$(docker ps -q --filter "name=^$1\$")" ]; }
answers() { curl -fsS -m 15 -o /dev/null -H 'ngrok-skip-browser-warning: 1' "$1" 2>/dev/null; }

echo "This computer"
docker info >/dev/null 2>&1 || { no "Docker is not running" "sudo systemctl start docker"; exit 1; }
ok "Docker is running"
[ -f .env ] || { no ".env is missing" "./scripts/setup.sh"; exit 1; }
memory=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo 2>/dev/null || echo 9999)
[ "$memory" -ge 700 ] && ok "$memory MB of memory left" || note "Only $memory MB of memory left: close other programs, or fiQ will be slow"
disk=$(df -Pk . | awk 'NR==2{print int($4/1048576)}')
[ "$disk" -ge 5 ] && ok "$disk GB of disk left" || note "Only $disk GB of disk left: see \"Free disk space\" in RUN.md"

echo "Containers"
for s in postgres redis rabbitmq identity account submission intelligence trust protection gateway web mailpit; do
  state=$(docker inspect "fiq-$s-1" --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' 2>/dev/null) || state=missing
  case "$state" in healthy | running) ;; starting) no "$s is still starting" "wait a minute, then run this again" ;; *) no "$s is ${state:-stopped}" "docker compose up -d --wait     then: docker compose logs --tail 50 $s" ;; esac
done
[ $bad = 0 ] && ok "All 12 are healthy"

echo "The app"
app="http://localhost:$(value FIQ_PORT)"; [ "$app" = "http://localhost:" ] && app=http://localhost:8088
jar=$(mktemp); trap 'rm -f "$jar"' EXIT
if answers "$app/"; then
  ok "The page opens              $app"
  curl -s -m 15 -c "$jar" -o /dev/null "$app/api/v1/auth/session"
  csrf=$(awk '/XSRF/{print $7}' "$jar")
  post() { curl -s -m 30 -b "$jar" -c "$jar" -H "X-XSRF-TOKEN: $csrf" -H 'Content-Type: application/json' --data-binary @- "$app$1"; }
  echo '{"content":"khoya sift lia dak lcode li wslek, rah dkhelt nmertek b lghalat daba"}' | post /api/v1/public/quick-check | grep -qE '"risk":"(HIGH|CONFIRMED_CAMPAIGN)"' \
    && ok "A scam is recognised" || no "The test scam was not recognised" "docker compose logs --tail 50 submission"
  if [ "$(value FIQ_DEMO)" = true ]; then
    reports=$(curl -s -m 30 "$app/api/v1/public/radar?days=1095" | grep -oE '"reports":[0-9]+' | cut -d: -f2 | sort -n | tail -1)
    [ "${reports:-0}" -gt 100000 ] && ok "The radar holds $reports reports" || no "The three years of history are not there yet" "wait two minutes after a first start, then run this again"
    printf '{"email":"salma@demo.fiq.test","password":"%s"}' "$(value FIQ_DEMO_PASSWORD)" | post /api/v1/auth/login | grep -q '"user"' \
      && ok "A demo account can sign in" || no "The demo account cannot sign in" "FIQ_DEMO_PASSWORD changed after the first start: see A2 in RUN.md"
    curl -s -m 15 -b "$jar" -H "X-XSRF-TOKEN: $(awk '/XSRF/{print $7}' "$jar")" -X POST -o /dev/null "$app/api/v1/auth/logout"
  fi
else
  no "The page does not open" "docker compose up -d --wait"
fi
[ -n "$(value GROQ_API_KEY)$(value OPENROUTER_API_KEY)" ] && ok "An AI key is set (fiQ also works without)" || note "No AI key: fiQ answers with its own engine"

echo "Extras"
port=$(value MAILPIT_PORT); answers "http://localhost:${port:-8025}/" && ok "Mailbox                     http://localhost:${port:-8025}" || no "The mailbox does not open" "docker compose up -d mailpit"
if running fiq-tunnel-1; then
  link="https://$(value NGROK_DOMAIN | sed 's#https://##;s#/.*##')"
  answers "$link/healthz" && ok "Phone link                  $link" || no "The phone link does not answer" "check the internet connection, then ./scripts/share.sh"
else note "Phone link closed           ./scripts/share.sh"; fi
if running fiq-grafana-1; then answers "http://localhost:$(value GRAFANA_PORT | grep . || echo 3000)/login" && ok "Grafana, Prometheus, Jaeger are on" || no "Grafana does not open" "docker compose logs --tail 50 grafana"; else note "Monitoring is off"; fi
running fiq-jenkins-jenkins-1 && note "Jenkins is running: stop it before a demonstration (docker stop fiq-jenkins-jenkins-1)" || note "Jenkins is off"

echo
[ $bad = 0 ] && echo "Ready." || { echo "Not ready: follow the arrows above."; exit 1; }
