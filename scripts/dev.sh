#!/usr/bin/env bash
# Compiles the backend in a JDK 25 container and restarts the given services (default: all) from the fresh jars.
set -euo pipefail
cd "$(dirname "$0")/.."
services=("$@"); [ ${#services[@]} -eq 0 ] && services=(gateway identity account submission intelligence trust protection)
mkdir -p "$HOME/.m2/repository"
docker run --rm -u "$(id -u):$(id -g)" -v "$HOME/.m2/repository:/m2" -v "$PWD/backend:/w" -w /w -e HOME=/tmp -e MAVEN_CONFIG=/tmp \
  maven:3.9-eclipse-temurin-25-alpine mvn -q -B -T2 -Dmaven.repo.local=/m2 package -DskipUnit=true
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d --no-deps --force-recreate "${services[@]}"
