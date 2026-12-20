#!/usr/bin/env bash
# Runs the automated checks. Nothing here touches the running application or its data, except `e2e`.
#   ./scripts/test.sh              unit, integration and frontend
#   ./scripts/test.sh unit         backend unit tests (no infrastructure)
#   ./scripts/test.sh integration  backend *IT tests against throwaway PostgreSQL, Redis and RabbitMQ
#   ./scripts/test.sh frontend     formatting, lint, types, contracts, component tests, production build
#   ./scripts/test.sh e2e [args]   Playwright against the running stack (arguments go to Playwright)
#   ./scripts/test.sh static       backend formatting and compiler warnings as errors
#   ./scripts/test.sh contracts    generated types still match the running services
#   ./scripts/test.sh security     vulnerabilities, secrets, container settings (Trivy)
#   ./scripts/test.sh ai           AI evaluation report (docs/ai-evaluation-results.md)
#   ./scripts/test.sh train        teaches the built-in pattern model again (after changing its library of messages)
#   ./scripts/test.sh kinds        teaches fiQ to name a scam told in other words, then measures it
#   ./scripts/test.sh library      how close messages come to the library of known scams
#   ./scripts/test.sh all          everything above
# MODULE=trust ./scripts/test.sh integration   limits the backend to one service
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1
MODULES="${MODULE:+-pl $MODULE -am}"
WORK="${FIQ_TEST_WORK:-$PWD/.test-work}"

# Maven works on a copy: the development stack mounts backend/*/target and must not see jars change under it.
maven() {
  mkdir -p "$WORK/backend" "$HOME/.m2/repository"
  (cd backend && tar --exclude=target -cf - .) | tar -xf - -C "$WORK/backend"
  # Sources deleted from the project must not survive in the copy.
  (cd "$WORK/backend" && find . -path '*/target' -prune -o -type f -print) | while read -r f; do [ -e "backend/$f" ] || rm -f "$WORK/backend/$f"; done
  docker run --rm -u "$(id -u):$(id -g)" ${NET:+--network "$NET"} -v "$HOME/.m2/repository:/m2" -v "$WORK/backend:/w" -w /w -e HOME=/tmp -e MAVEN_OPTS=-Xmx700m \
    -e AI_EVAL_URL -e AI_EVAL_KEY -e AI_EVAL_MODEL "$@"
}
IMAGE=maven:3.9-eclipse-temurin-25-alpine

unit() {
  maven "$IMAGE" mvn -q -B -T2 -Dmaven.repo.local=/m2 $MODULES -Dsurefire.failIfNoSpecifiedTests=false ${TEST:+-Dtest=$TEST} test
}

integration() {
  local dc=(docker compose -p fiq-test -f docker-compose.test.yml)
  [ -n "${KEEP:-}" ] || trap "docker compose -p fiq-test -f docker-compose.test.yml down -v >/dev/null 2>&1" EXIT
  "${dc[@]}" up -d --wait --quiet-pull
  NET=fiq-test_default maven \
    -e DB_HOST=postgres -e DB_PORT=5432 -e DB_NAME=fiq -e DB_SERVICE_PASSWORD=test-only \
    -e REDIS_HOST=redis -e REDIS_PORT=6379 -e REDIS_PASSWORD=test-only \
    -e RABBIT_HOST=rabbitmq -e RABBIT_PORT=5672 -e RABBIT_USER=fiq -e RABBIT_PASSWORD=test-only \
    -e INTERNAL_JWT_SECRET=test-only-test-only-test-only-test-only -e FIQ_PEPPER=test-only-pepper -e FIQ_DEMO=false \
    "$IMAGE" mvn -q -B -T2 -Dmaven.repo.local=/m2 $MODULES -DskipUnit=true -Dfailsafe.failIfNoSpecifiedTests=false ${TEST:+-Dit.test=$TEST} verify
}

frontend() {
  cd frontend
  [ -d node_modules ] || npm ci
  npm run check
  cd ..
}

# A second entrance (port 8089) with higher rate limits over the same services, so the normal one is left alone.
e2e() {
  if [ -z "${E2E_URL:-}" ]; then
    docker compose -f docker-compose.yml -f docker-compose.e2e.yml up -d --no-deps --no-build --wait gateway-e2e web-e2e
    trap 'docker compose -f docker-compose.yml -f docker-compose.e2e.yml rm -sf gateway-e2e web-e2e >/dev/null 2>&1' EXIT
    export E2E_URL=http://localhost:8089
  fi
  cd frontend
  npx playwright test "$@"
  cd ..
}

# Fails when the generated TypeScript types or form rules differ from what the running services publish.
contracts() {
  cd frontend
  GATEWAY="${E2E_URL:-http://localhost:${FIQ_PORT:-8088}}" npm run contracts -- --check
  cd ..
}

static() {
  maven "$IMAGE" mvn -q -B -T2 -Dmaven.repo.local=/m2 spotless:check compile
}

# Known vulnerabilities in what ships, committed secrets and unsafe container settings. Needs the images to be built.
security() {
  local trivy=(docker run --rm -v "$HOME/.cache/trivy:/root/.cache/trivy" -v /var/run/docker.sock:/var/run/docker.sock -v "$PWD:/src:ro" aquasec/trivy:latest)
  "${trivy[@]}" fs --quiet --scanners vuln,secret,misconfig --severity HIGH,CRITICAL --exit-code 1 \
    --skip-dirs '**/node_modules' --skip-dirs '**/target' --skip-dirs .test-work --skip-files .env --ignorefile /src/.trivyignore --skip-files '**/pom.xml' /src
  for i in submission web; do "${trivy[@]}" image --quiet --scanners vuln --ignore-unfixed --severity HIGH,CRITICAL --exit-code 1 --ignorefile /src/.trivyignore "fiq/$i"; done
}

ai() {
  TEST=AiEvaluation MODULE=submission unit
  cp "$WORK/backend/submission/target/ai-evaluation-results.md" docs/
}

train() {
  TEST=PatternModelTraining MODULE=submission unit
  cp "$WORK/backend/submission/target/pattern-model.bin.gz" backend/submission/src/main/resources/
  cat "$WORK/backend/submission/target/pattern-model.txt"
}

kinds() {
  TEST=ScamKindsTraining MODULE=submission unit
  cp "$WORK/backend/submission/target/scam-kinds.bin.gz" backend/submission/src/main/resources/
  cat "$WORK/backend/submission/target/scam-kinds.txt"
}

library() {
  TEST=KnownScamsCalibration MODULE=intelligence unit
  cat "$WORK/backend/intelligence/target/library.txt"
}

case "${1:-default}" in
  default) unit; integration; frontend ;;
  all) static; unit; integration; frontend; ai; contracts; security; e2e ;;
  unit|integration|frontend|ai|train|kinds|library|static|contracts|security) "$1" ;;
  e2e) shift; e2e "$@" ;;
  *) sed -n 2,18p "$0"; exit 2 ;;
esac
