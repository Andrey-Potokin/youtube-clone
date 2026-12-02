# План развёртывания

Развёртывание на **чистой Ubuntu** одной командой через `infra/deploy.sh` и
`docker compose`. Порты и имена сервисов согласуются с этим документом и
скриптом `deploy.sh` в [infra/](../infra/).

См. также: [архитектура](architecture.md), [схема БД](db_schema.md).

## Требования к хосту

| Компонент | Минимум |
|-----------|---------|
| ОС | Ubuntu 22.04 / 24.04 LTS (чистая VM или VPS) |
| CPU | 2 vCPU |
| RAM | 4 GB (FFmpeg в worker) |
| Диск | 20 GB + объём видео |
| Сеть | входящий TCP **80** (достаточно для проверки тестового) |

На хосте должны быть установлены:

- **Docker Engine** 24+
- **Docker Compose** v2 (`docker compose`)

`deploy.sh` проверяет наличие `docker` и `docker compose` и выводит ссылку
на официальную установку при отсутствии.

## Топология контейнеров

```mermaid
flowchart TB
  subgraph compose [docker_compose]
    Nginx[nginx:80]
    API[api:8080]
    Worker[worker]
    PG[postgres:5432]
    MinIO[minio:9000]
  end
  User[Browser] --> Nginx
  Nginx --> API
  Nginx -->|optional| MinIO
  API --> PG
  API --> MinIO
  Worker --> PG
  Worker --> MinIO
```

| Сервис | Образ / сборка | Порт (хост) | Назначение |
|--------|----------------|-------------|------------|
| `postgres` | `postgres:16-alpine` | не публикуется | Метаданные |
| `minio` | `pgsty/minio` (тег в `MINIO_IMAGE`) | не публикуется (9000 внутри) | Видео и превью |
| `api` | `build: backend/` | не публикуется (8080) | REST API |
| `worker` | тот же образ, `command` + profile | — | FFmpeg, `media_jobs` |
| `nginx` | `nginx:alpine` + конфиг | **80:80** | Статика, прокси `/api`, опционально `/media` |

Единственная публичная точка входа — **nginx:80**. PostgreSQL и MinIO доступны
только в сети compose.

## Переменные окружения

Файл `.env` в корне репозитория (не коммитится). Шаблон — [.env.example](../.env.example).

| Переменная | Описание | Пример |
|------------|----------|--------|
| `POSTGRES_DB` | Имя БД | `youtube` |
| `POSTGRES_USER` | Пользователь PostgreSQL | `youtube` |
| `POSTGRES_PASSWORD` | Пароль PostgreSQL | *генерируется deploy.sh* |
| `JWT_SECRET` | Подпись access JWT (≥ 32 байт) | *генерируется deploy.sh* |
| `JWT_ACCESS_TTL_MINUTES` | Время жизни access | `15` |
| `JWT_REFRESH_TTL_DAYS` | Время жизни refresh | `7` |
| `MINIO_IMAGE` | Образ S3-хранилища | `pgsty/minio:RELEASE.2026-08-04T00-00-00Z` |
| `MINIO_ROOT_USER` | Root MinIO | *генерируется* |
| `MINIO_ROOT_PASSWORD` | Root MinIO | *генерируется* |
| `MINIO_BUCKET` | Имя бакета | `youtube-media` |
| `MINIO_ENDPOINT` | URL MinIO для API/worker (compose + Spring) | `http://minio:9000` |
| `MINIO_PUBLIC_ENDPOINT` | URL MinIO с хоста (presigned в браузере) | `http://localhost:9000` |
| `MINIO_HTTP_PORT` | Проброс S3 API на хост | `9000` |
| `SPRING_DATASOURCE_URL` | JDBC для API/worker | `jdbc:postgresql://postgres:5432/${POSTGRES_DB}` |
| `APP_PUBLIC_URL` | Базовый URL для CORS и presigned | `http://localhost` |
| `SEED_DEMO_DATA` | Запуск seed после старта | `true` |
| `APP_VIDEO_PRE_MODERATION_ENABLED` | После worker: `true` — очередь публикаций (`PENDING_MODERATION`), `false` — сразу `READY` | `false` |
| `DEMO_USER_PASSWORD` | Пароль demo/mod/admin при seed | *генерируется deploy.sh* |

`deploy.sh` при отсутствии `.env`:

1. Копирует `.env.example` → `.env`.
2. Подставляет случайные значения для `POSTGRES_PASSWORD`, `JWT_SECRET`,
   `MINIO_ROOT_PASSWORD` (например `openssl rand -hex 32`).

## Команда запуска

```bash
git clone <repository-url> youtube-clone
cd youtube-clone
./infra/deploy.sh
```

Альтернатива с предварительной загрузкой скрипта (когда репозиторий опубликован):

```bash
curl -fsSL https://raw.githubusercontent.com/<org>/<repo>/main/infra/deploy.sh | bash
```

Для сдачи тестового используется ZIP; шаги — в [README.md](../README.md) (раздел «Сдача тестового»).

Сайт: `http://<ip-хоста>/`  
Swagger: `http://<ip-хоста>/swagger-ui.html`

## Поведение `deploy.sh` (спецификация)

Скрипт `infra/deploy.sh` должен выполнять:

1. **Preflight:** `docker --version`, `docker compose version`, свободное место на диске.
2. **Env:** создание/дополнение `.env` из `.env.example` с генерацией секретов.
3. **Build & up:**
   ```bash
   docker compose -f infra/docker-compose.yml --env-file .env up -d --build
   ```
4. **Health wait:** цикл до 120 с — HTTP `GET http://127.0.0.1/actuator/health`
   через nginx или прямой к `api:8080` из служебного `docker compose exec`.
5. **MinIO bucket:** при старте API создаётся бакет `MINIO_BUCKET` (S3 API), если его ещё нет.
6. **Seed (опционально):** если `SEED_DEMO_DATA=true`:
   - профиль Spring `seed` или `docker compose run --rm api java -jar ... --spring.profiles.active=seed`;
   - учётные записи demo/mod/admin (пароли вывести один раз в лог deploy или задать в `.env`).
7. **Итог:** вывести URL и напомнить про `DEMO_USER_PASSWORD` в `.env` для учёток demo.

## docker-compose

Актуальный файл: [infra/docker-compose.yml](../infra/docker-compose.yml).
Healthcheck MinIO — проверка TCP `:9000` без `curl`/`mc`. Фрагмент:

```yaml
services:
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_DB: ${POSTGRES_DB}
      POSTGRES_USER: ${POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
    volumes:
      - postgres_data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U ${POSTGRES_USER} -d ${POSTGRES_DB}"]
      interval: 5s
      timeout: 5s
      retries: 10
    restart: unless-stopped

  minio:
    image: ${MINIO_IMAGE:-pgsty/minio:RELEASE.2026-08-04T00-00-00Z}
    command: server /data --console-address ":9001"
    environment:
      MINIO_ROOT_USER: ${MINIO_ROOT_USER}
      MINIO_ROOT_PASSWORD: ${MINIO_ROOT_PASSWORD}
    volumes:
      - minio_data:/data
    healthcheck:
      test: ["CMD-SHELL", "sh -c '</dev/tcp/127.0.0.1/9000' || exit 1"]
      interval: 5s
      timeout: 5s
      retries: 12
      start_period: 10s
    restart: unless-stopped

  api:
    build:
      context: ../backend
    environment:
      SPRING_PROFILES_ACTIVE: prod
      SPRING_DATASOURCE_URL: ${SPRING_DATASOURCE_URL}
      SPRING_DATASOURCE_USERNAME: ${POSTGRES_USER}
      SPRING_DATASOURCE_PASSWORD: ${POSTGRES_PASSWORD}
      JWT_SECRET: ${JWT_SECRET}
      MINIO_ENDPOINT: ${MINIO_ENDPOINT:-http://minio:9000}
      MINIO_ACCESS_KEY: ${MINIO_ROOT_USER}
      MINIO_SECRET_KEY: ${MINIO_ROOT_PASSWORD}
      MINIO_BUCKET: ${MINIO_BUCKET}
      APP_PUBLIC_URL: ${APP_PUBLIC_URL:-http://localhost}
    depends_on:
      postgres:
        condition: service_healthy
      minio:
        condition: service_healthy
    healthcheck:
      test: ["CMD", "wget", "-qO-", "http://localhost:8080/actuator/health"]
      interval: 10s
      timeout: 5s
      retries: 12
    restart: unless-stopped

  worker:
    build:
      context: ../backend
    command: ["java", "-jar", "app.jar", "--spring.profiles.active=worker,prod"]
    environment:
      MINIO_ENDPOINT: ${MINIO_ENDPOINT:-http://minio:9000}
      # ... те же MINIO_*, JDBC, JWT, что у api
    depends_on:
      api:
        condition: service_healthy
  # образ backend содержит ffmpeg в PATH

  nginx:
    image: nginx:alpine
    ports:
      - "80:80"
    volumes:
      - ./nginx.conf:/etc/nginx/nginx.conf:ro
      - ../frontend:/usr/share/nginx/html:ro
    depends_on:
      api:
        condition: service_healthy
    restart: unless-stopped

volumes:
  postgres_data:
  minio_data:
```

### nginx (кратко)

- `location /` — статика `frontend/`.
- `location /api/` — `proxy_pass http://api:8080/`.
- `location /media/` — опционально `proxy_pass http://minio:9000/youtube-media/` с заголовками Range.
- `client_max_body_size` — согласовать с лимитом загрузки (например `512m` или больше для presigned-only).

## Отказоустойчивость на одном хосте

| Мера | Реализация |
|------|------------|
| Перезапуск | `restart: unless-stopped` для всех сервисов |
| Порядок старта | `depends_on` + `condition: service_healthy` |
| Данные | named volumes `postgres_data`, `minio_data` |
| Логи | драйвер `json-file`, `max-size=10m`, `max-file=3` |
| Миграции | Flyway при старте API; worker стартует после API |

При падении worker задания остаются в `PENDING`/`PROCESSING`; таймаут
`PROCESSING` (будущий scheduled reset) или ручной сброс статуса после N минут.

## Резервное копирование

```bash
# PostgreSQL
docker compose -f infra/docker-compose.yml exec -T postgres \
  pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB" > backup_$(date +%F).sql

# MinIO volume — архив каталога volume на хосте
docker run --rm -v youtube-clone_minio_data:/data -v $(pwd):/backup alpine \
  tar czf /backup/minio_$(date +%F).tar.gz -C /data .
```

Восстановление: остановить compose, восстановить volume/SQL, `up` снова.

## Автотесты в контуре деплоя

Перед сборкой образов (локально или в CI):

```bash
cd backend && ./mvnw -q verify
```

Рекомендуется шаг в `deploy.sh` с флагом `SKIP_TESTS=true` для быстрого деплоя
на слабом хосте; по умолчанию на CI — тесты обязательны.

Интеграционные тесты используют **встроенный PostgreSQL (Zonky)** — Docker для `./mvnw verify`
не требуется (см. `PostgresIntegrationTest`).

## Seed и критерий приёмки

Чтобы после деплоя сразу работал сценарий «регистрация → …» **без ручной регистрации**,
seed создаёт:

| Сущность | Значение |
|----------|----------|
| Пользователи | `demo@example.com` (USER), `mod@example.com` (MODERATOR), `admin@example.com` (ADMIN) — общий пароль из `DEMO_USER_PASSWORD` в `.env` |
| Канал | привязан к demo |
| Видео | 2 записи `READY` (фиксированные UUID) + sample `.mp4` и JPEG-превью из `classpath:seed/` в MinIO |

Пользователь может также пройти полный сценарий регистрации нового аккаунта.

## Troubleshooting

| Симптом | Действие |
|---------|----------|
| `[deploy] API не перешёл в состояние UP`, но `docker compose ps` — api healthy | На macOS часто нет `wget`; раньше из‑за этого не выполнялся seed. Обновите `infra/deploy.sh` (health через `curl`) и перезапустите `./infra/deploy.sh` или вручную seed (см. ниже) |
| API unhealthy | `docker compose logs api`, проверить JDBC и Flyway. На **чистом** MinIO при первом старте мог ронять API вызов PutBucketCors (501) — обновите код и пересоберите `api`; при частичном деплое: `docker compose -f infra/docker-compose.yml --env-file .env up -d` |
| Не качается MinIO-образ | Официальный `minio/minio` на Hub недоступен; по умолчанию `pgsty/minio` (см. `.env.example`). Не используйте `elestio/minio` (CVE-2025-62506) |
| MinIO unhealthy, api не стартует | Healthcheck — TCP :9000, не HTTP/curl. Проверить `docker compose logs minio`, `MINIO_ROOT_*`, место на диске |
| API не видит MinIO | `MINIO_ENDPOINT` в `.env` (по умолчанию `http://minio:9000`); бакет создаётся при старте API (`BucketInitializer`) |
| Загрузка MP4: **403** на шаге «в хранилище» | В `.env` задайте `MINIO_PUBLIC_ENDPOINT=http://localhost:9000`, откройте порт `MINIO_HTTP_PORT`, перезапустите API (CORS на бакете). В DevTools → Network: 403 на `localhost:9000` — подпись/CORS; 403 на `/api/` — перелогиньтесь (истёк JWT) |
| Видео не играет | проверить presigned URL, CORS, Range в nginx |
| Превью не появляется, статус `PROCESSING` | Загрузка прошла; смотреть `docker compose logs worker` (FFmpeg, MinIO). Застывшие `PENDING` в `media_jobs` — перезапустить worker |
| 502 от nginx | API ещё не поднялся; подождать healthcheck |
| Не входят `mod@` / `admin@` | Seed при деплое мог упасть (в логах deploy — «Seed не выполнен»). После `./infra/deploy.sh` или вручную: `docker compose -f infra/docker-compose.yml --env-file .env run --rm -e SPRING_PROFILES_ACTIVE=seed,prod -e DEMO_USER_PASSWORD=… api`. Пароль — только `DEMO_USER_PASSWORD`, не пароль от вашей регистрации |

## Чеклист перед сдачей тестового

- [ ] `.env` не попадает в ZIP и не в git
- [ ] В архиве есть `.env.example`, исходники и `infra/deploy.sh`
- [ ] `cd backend && ./mvnw verify` прошёл
- [ ] На чистой Ubuntu (или локально) `./infra/deploy.sh` поднимает стек и demo-ролики на главной