#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="${ROOT_DIR}/infra/docker-compose.yml"
ENV_FILE="${ROOT_DIR}/.env"

log() {
  printf '[deploy] %s\n' "$*"
}

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    log "Команда '$1' не найдена. Установите Docker и Docker Compose v2."
    exit 1
  fi
}

generate_secret() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex 32
  else
    head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n'
  fi
}

ensure_env_file() {
  if [[ ! -f "${ENV_FILE}" ]]; then
    log "Создаю .env из .env.example"
    cp "${ROOT_DIR}/.env.example" "${ENV_FILE}"
  fi

  # shellcheck disable=SC1090
  source "${ENV_FILE}"

  local changed=false
  if [[ "${POSTGRES_PASSWORD:-change-me}" == "change-me" ]]; then
    POSTGRES_PASSWORD="$(generate_secret)"
    sed -i.bak "s/^POSTGRES_PASSWORD=.*/POSTGRES_PASSWORD=${POSTGRES_PASSWORD}/" "${ENV_FILE}" && rm -f "${ENV_FILE}.bak"
    changed=true
  fi
  if [[ "${JWT_SECRET:-}" == *"change-me"* ]] || [[ ${#JWT_SECRET} -lt 32 ]]; then
    JWT_SECRET="$(generate_secret)"
    sed -i.bak "s/^JWT_SECRET=.*/JWT_SECRET=${JWT_SECRET}/" "${ENV_FILE}" && rm -f "${ENV_FILE}.bak"
    changed=true
  fi
  if [[ "${MINIO_ROOT_PASSWORD:-change-me}" == "change-me" ]]; then
    MINIO_ROOT_PASSWORD="$(generate_secret)"
    sed -i.bak "s/^MINIO_ROOT_PASSWORD=.*/MINIO_ROOT_PASSWORD=${MINIO_ROOT_PASSWORD}/" "${ENV_FILE}" && rm -f "${ENV_FILE}.bak"
    changed=true
  fi
  if [[ "${DEMO_USER_PASSWORD:-change-me}" == "change-me" ]]; then
    DEMO_USER_PASSWORD="$(generate_secret | cut -c1-16)"
    sed -i.bak "s/^DEMO_USER_PASSWORD=.*/DEMO_USER_PASSWORD=${DEMO_USER_PASSWORD}/" "${ENV_FILE}" && rm -f "${ENV_FILE}.bak"
    changed=true
  fi

  if [[ "${changed}" == true ]]; then
    log "Сгенерированы секреты в .env"
  fi
}

run_tests() {
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  if [[ "${SKIP_TESTS:-false}" == "true" ]]; then
    log "SKIP_TESTS=true — пропуск mvn verify"
    return 0
  fi
  if command -v mvn >/dev/null 2>&1 && command -v java >/dev/null 2>&1; then
    log "Запуск тестов: mvn verify"
    (cd "${ROOT_DIR}/backend" && mvn -q verify)
  else
    log "Maven/Java не найдены локально — сборка с тестами только в Docker (mvn package -DskipTests)"
  fi
}

fetch_url() {
  local url="$1"
  if command -v curl >/dev/null 2>&1; then
    curl -fsS --max-time 5 "${url}" 2>/dev/null
    return
  fi
  if command -v wget >/dev/null 2>&1; then
    wget -qO- "${url}" 2>/dev/null
    return
  fi
  return 1
}

wait_for_health() {
  local url="$1"
  local attempts="${2:-60}"
  local i
  for ((i = 1; i <= attempts; i++)); do
    if fetch_url "${url}" | grep -q '"status":"UP"'; then
      return 0
    fi
    sleep 2
  done
  return 1
}

main() {
  require_command docker
  if ! docker compose version >/dev/null 2>&1; then
    log "Нужен Docker Compose v2 (docker compose)"
    exit 1
  fi

  ensure_env_file
  run_tests

  log "Сборка и запуск контейнеров"
  docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" up -d --build

  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  local port="${HTTP_PORT:-80}"
  log "Ожидание готовности API (actuator health)"
  if ! wait_for_health "http://127.0.0.1:${port}/actuator/health" 90; then
    log "API не перешёл в состояние UP. Проверьте: docker compose -f infra/docker-compose.yml logs api"
    exit 1
  fi

  if [[ "${SEED_DEMO_DATA:-true}" == "true" ]]; then
    log "Наполнение демо-данными (профиль seed)"
    if ! docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" run --rm \
      -e SPRING_PROFILES_ACTIVE=seed,prod \
      -e DEMO_USER_PASSWORD="${DEMO_USER_PASSWORD}" \
      api; then
      log "Seed не выполнен — можно зарегистрироваться через POST /api/v1/auth/register"
    fi
  fi

  log "Готово. Откройте http://127.0.0.1:${port}/"
  log "Swagger: http://127.0.0.1:${port}/swagger-ui.html"
  if [[ -n "${DEMO_USER_PASSWORD:-}" ]]; then
    log "Demo: demo@ / mod@ / admin@ example.com — пароль из DEMO_USER_PASSWORD; на главной 2 готовых видео"
  fi
}

main "$@"