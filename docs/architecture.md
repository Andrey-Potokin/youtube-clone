# Архитектура YouTube-клона

Документ описывает варианты построения системы, принятое решение и устройство
подсистем на согласованном стеке: **Java 21**, **Spring Boot 3**, **PostgreSQL 16**,
**MinIO**, **docker-compose**.

Связанные материалы:

- [Схема базы данных](db_schema.md)
- [Развёртывание](deployment.md)

## Цели и ограничения

| Требование | Решение |
| ------------ | --------- |
| Критический сценарий: регистрация → загрузка → просмотр → лайк/комментарий | REST API + MinIO + очередь `media_jobs` |
| Деплой одной командой на Ubuntu | `infra/deploy.sh` + `docker compose` |
| Роли USER / MODERATOR / ADMIN | Spring Security + `user_roles` |
| Приватные видео | `visibility` + таблица `video_acl` |
| Видеопайплайн MVP | Исходный MP4 без транскода; FFmpeg только для превью; раздача с HTTP Range |
| Автотесты | JUnit 5, MockMvc, Zonky embedded PostgreSQL; MinIO — моки в тестах |
| Стек | Без Redis, Kafka и иных внешних брокеров — очередь заданий в PostgreSQL |

## Варианты архитектуры

### Вариант A — монолит «всё в одном контейнере»

```mermaid
flowchart LR
  Client[Browser]
  App[SpringBoot_monolith]
  PG[(PostgreSQL)]
  S3[(MinIO)]
  Client --> App
  App --> PG
  App --> S3
```

| Критерий | Оценка |
| ---------- | -------- |
| Масштабируемость | Низкая: FFmpeg и HTTP API делят один JVM и пул потоков |
| Сложность развёртывания | Минимальная (3 сервиса) |
| Безопасность | Один периметр; риск DoS при одновременных загрузках и генерации превью |
| Удобство поддержки | Простая структура, но смешение лёгких и тяжёлых задач |

Подходит только для локальной демонстрации; не удовлетворяет требованию
устойчивости под нагрузкой.

### Вариант B — модульный монолит + worker превью (выбран)

```mermaid
flowchart TB
  subgraph edge [Edge]
    Nginx[nginx]
  end
  subgraph app [Application]
    API[SpringBoot_API]
    Worker[SpringBoot_worker]
  end
  PG[(PostgreSQL)]
  MinIO[(MinIO)]
  Client[Browser] --> Nginx
  Nginx -->|static_and_api| API
  Nginx -->|media_proxy_optional| MinIO
  API --> PG
  API --> MinIO
  Worker --> PG
  Worker --> MinIO
  API -->|media_jobs| Worker
```

Один Maven-проект, логическое разбиение по пакетам:

| Пакет | Ответственность |
| ------- | ----------------- |
| `web` | Контроллеры, DTO, валидация |
| `domain` | Сущности, доменные правила |
| `service` | Бизнес-логика, транзакции |
| `repository` | JPA / Spring Data |
| `storage` | Клиент MinIO, presigned URL, ключи объектов |
| `security` | JWT, фильтры, `@PreAuthorize` |
| `moderation` | Жалобы, скрытие видео |
| `worker` | Опрос `media_jobs`, вызов FFmpeg |

Точки входа:

- **API:** `Application` (профиль по умолчанию).
- **Worker:** тот же JAR, `SPRING_PROFILES_ACTIVE=worker`, отдельный `main` или
  включённый `@Scheduled` без HTTP.

Очередь без внешнего брокера: таблица `media_jobs`, выборка
`SELECT … FOR UPDATE SKIP LOCKED` для конкурентных воркеров.

| Критерий | Оценка |
| ---------- | -------- |
| Масштабируемость | Средняя: реплики API и worker; БД — основное узкое место |
| Сложность развёртывания | Умеренная (4–5 контейнеров, одна команда) |
| Безопасность | API без FFmpeg; учётные данные MinIO только у API/worker |
| Удобство поддержки | Слои controller → service → repository; тестируемый API |

### Вариант C — API + media-gateway (nginx)

```mermaid
flowchart LR
  Client --> Nginx
  Nginx --> API[SpringBoot]
  Nginx --> MinIO
  API --> PG[(PostgreSQL)]
  API --> MinIO
```

API выдаёт короткоживущие presigned URL; nginx проксирует `/media` к MinIO
для единого origin и корректной работы Range. Worker — как в варианте B.

| Критерий | Оценка |
| ---------- | -------- |
| Масштабируемость | Средняя+: раздача файлов не нагружает JVM |
| Сложность развёртывания | Выше (конфиг nginx, CORS, заголовки Range) |
| Безопасность | Доступ к объектам по подписи или через контролируемый прокси |
| Удобство поддержки | Два конфигурационных слоя (Spring + nginx) |

### Итоговый выбор

**Вариант B** с элементами **C**:

- nginx отдаёт статику фронта и проксирует API;
- опционально `/media` к MinIO;
- presigned URL для прямой загрузки и скачивания с клиента.

Обоснование: соответствует структуре репозитория (`backend/`, `frontend/`,
`infra/`), не требует технологий вне стека, отделяет тяжёлую работу (превью)
от API и сохраняет путь к масштабированию (больше реплик worker без смены схемы БД).

## Компоненты и отказоустойчивость

```mermaid
flowchart TB
  subgraph host [Single_host_Ubuntu]
    Nginx
    API
    Worker
    PG[(PostgreSQL_volume)]
    MinIO[(MinIO_volume)]
  end
```

- **PostgreSQL:** именованный volume, `restart: unless-stopped`, healthcheck `pg_isready`.
- **MinIO:** именованный volume; healthcheck TCP `:9000` (`sh` + `/dev/tcp`, без `curl`/`mc`).
  Образ по умолчанию — форк `pgsty/minio` (см. [deployment.md](deployment.md));
  бакет `MINIO_BUCKET` создаётся API при старте (`BucketInitializer`).
- **API / Worker:** healthcheck `/actuator/health` (API); worker — проверка лога или sidecar-actuator.
- **nginx:** зависит от здорового API; отдача статики не требует БД.

На одном хосте отказоустойчивость ограничена; документ [deployment.md](deployment.md)
фиксирует бэкапы volume и порядок восстановления.

## Потоки данных

### Критический сценарий (end-to-end)

```mermaid
sequenceDiagram
  participant U as User
  participant API as SpringAPI
  participant PG as PostgreSQL
  participant S3 as MinIO
  participant W as Worker
  U->>API: register_or_login
  API->>PG: users_JWT
  U->>API: initiate_upload
  API->>PG: video_UPLOADING
  API->>S3: presigned_PUT
  U->>S3: upload_MP4
  U->>API: complete_upload
  API->>PG: media_job_PENDING
  W->>PG: claim_job_SKIP_LOCKED
  W->>S3: ffmpeg_thumbnail
  W->>PG: video_READY
  U->>API: get_stream_url
  API->>PG: ACL_visibility_check
  API->>U: presigned_GET
  U->>S3: Range_request
  U->>API: like_and_comment
  API->>PG: video_likes_comments
```

### Загрузка и хранение видео

1. **Инициация:** `POST /api/v1/videos/uploads` — запись `videos` со статусом
   `UPLOADING`, генерация `object_key` (`videos/{videoId}/source.mp4`), presigned PUT (TTL 1 ч).
2. **Клиент:** загрузка напрямую в MinIO (прогресс на фронте).
3. **Завершение:** `POST /api/v1/videos/{id}/upload/complete` — HEAD в MinIO,
   проверка размера/MIME, статус `PROCESSING`, insert `media_jobs` (тип `THUMBNAIL`).
4. **Альтернатива (малые файлы):** multipart через API с лимитом в Spring и nginx
   `client_max_body_size` — для малых файлов; в compose основной путь — presigned PUT.

Метаданные (название, описание, visibility) — в PostgreSQL; байты — только в MinIO.
См. [db_schema.md](db_schema.md).

### Раздача (просмотр)

1. `GET /api/v1/videos/{id}/playback` — авторизация + проверка `visibility`, `status`,
   `video_acl` для `PRIVATE`.
2. Ответ: presigned GET (5–15 мин) или внутренний URL `/media/...` через nginx.
3. HTML5 `<video>` использует **HTTP Range**; MinIO и nginx должны пробрасывать
   `Accept-Ranges`, `Content-Range`.

Просмотры (MVP): `POST /api/v1/videos/{id}/views` когда в плеере достигнуто **80%**
длительности (`timeupdate`, `seeked`, `ended`); вкладка запоминает факт в `sessionStorage`
(повтор за ту же сессию/видео не считается). `GET .../playback` — только presigned URL,
без инкремента.

**post-MVP:** серверная валидация порога, учёт очень коротких роликов, таблица событий.

### Обработка медиа (MVP)

| Этап | Действие |
| ------ | ---------- |
| Вход | `media_jobs.status = PENDING` |
| Claim | Worker: `FOR UPDATE SKIP LOCKED`, `status = PROCESSING` |
| FFmpeg | Кадр с `duration_sec/4` или 1 с: `-ss … -vframes 1` → JPEG |
| Выход | Upload `thumbnails/{videoId}.jpg`, `videos.status = READY`, job `COMPLETED` |
| Ошибка | `attempts++`, при лимите — `FAILED`, `last_error` |

**Транскодирование в v1 не выполняется** — принимаются клиентские MP4 (H.264/AAC).
Расширение: новый тип job `TRANSCODE` и поля `playback_profiles` без ломки API.

### Аутентификация и авторизация

```mermaid
flowchart LR
  Login[POST_auth_login] --> JWT[JWT_access_15m]
  Login --> Cookie[Refresh_httpOnly_7d]
  Cookie --> PG[(refresh_tokens)]
  Request[API_request] --> Filter[JwtAuthFilter]
  Filter --> Roles[user_roles]
```

- **Регистрация:** `POST /api/v1/auth/register` — email, пароль (политика сложности),
  создание `users`, канала `channels`, роль `USER`.
- **Пароли:** BCrypt (strength 10+).
- **Access token:** JWT в заголовке `Authorization: Bearer`.
- **Refresh token:** случайная строка, hash в `refresh_tokens`, cookie `HttpOnly` + `SameSite=Lax`.
- **Авторизация:** `@PreAuthorize("hasRole('MODERATOR')")` на модерации;
  для видео — сервис `VideoAccessService` (владелец канала, ACL, PUBLIC/UNLISTED).

Публичные эндпоинты: лента PUBLIC видео, просмотр PUBLIC/UNLISTED по ссылке,
регистрация, login, swagger.

### Модерация

```mermaid
flowchart TD
  Report[User_creates_report] --> Queue[reports_OPEN]
  Queue --> Mod[Moderator_review]
  Mod --> Hide[video_status_HIDDEN]
  Mod --> Dismiss[report_DISMISSED]
  Admin[Admin] --> Assign[grant_MODERATOR_role]
```

- Пользователь: `POST /api/v1/videos/{id}/reports` с `reason`.
- Очередь публикаций: `GET /api/v1/moderation/videos`, просмотр в модальном окне на `#/moderation` через
  `GET …/videos/{id}` и `GET …/videos/{id}/playback` (без перехода на страницу watch и без учёта просмотров).
- Модератор: `GET /api/v1/moderation/reports?status=OPEN`,
  `PATCH …/reports/{id}` — скрыть видео (`videos.status = HIDDEN`) или отклонить жалобу.
- Скрытые видео исключаются из ленты и поиска; владелец видит их в кабинете канала.
- Администратор: `PUT /api/v1/admin/users/{id}/roles`.

Комментарии: модератор может выставить `comments.is_hidden = true` без удаления строки.

### API и фронтенд

- Префикс REST: `/api/v1/`.
- Документация: Springdoc OpenAPI — `/swagger-ui.html`, `/v3/api-docs`.
- Фронт: HTML/CSS/vanilla JS, тёмная тема, сетка карточек; запросы к API с JWT.
- Статика: каталог `frontend/` через nginx (корень `/`) или `spring.web.resources` на этапе разработки.

Основные группы эндпоинтов (черновик):

| Группа | Примеры |
| -------- | --------- |
| Auth | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| Videos | CRUD метаданных, upload, playback, лента, поиск |
| Channels | профиль канала, видео канала, подписка |
| Social | лайки, комментарии |
| Playlists | CRUD плейлистов |
| Moderation | reports |
| Admin | роли |

### Безопасность и производительность

| Область | Мера |
| --------- | ------ |
| Brute-force | Rate limit на `POST /api/v1/auth/login` (in-memory, до 20 попыток/мин на IP) |
| Upload | Лимит размера, whitelist `video/mp4`, проверка magic bytes |
| S3 keys | Только UUID-пути, без пользовательского ввода в ключ |
| CORS | Явный список origin |
| Секреты | Только env: см. `.env.example` и [deployment.md](deployment.md) |
| SQL | JPA + параметризованные запросы |
| XSS | Экранирование на фронте; `Content-Type: application/json` |

Производительность ленты: пагинация `page`/`size`, индексы из [db_schema.md](db_schema.md);
поиск — GIN по `tsvector` для русского и простого языка.

### Стратегия автотестов

| Уровень | Инструменты | Что покрываем |
| --------- | ------------- | --------------- |
| Web-слой | MockMvc + `@WebMvcTest` | Точечные контроллеры, коды ответов, валидация |
| Интеграция | Zonky embedded PostgreSQL, Flyway, MockMvc, `@MockBean` `ObjectStorageService` | Реальная БД без Docker; MinIO — заглушки presign/head |
| Регрессия критического сценария | `CriticalScenarioIntegrationTest` (+ `CriticalScenarioPreModerationIntegrationTest` при `video-pre-moderation-enabled=true`) | register → upload → complete → `markReadyFromWorker` (без worker/FFmpeg) → лента → playback → like → comment; опционально премодерация, FTS, жалоба |
| Прочие IT | Те же базовые средства + `PostgresIntegrationTest` | Auth, ACL, admin, engagement по отдельности |

Worker и FFmpeg в тестах **не** поднимаются: после `upload/complete` готовность имитируется вызовом `VideoService.markReadyFromWorker(...)`.

Сборка: `cd backend && ./mvnw verify` (JDK 21, Docker для тестов не нужен).

## Эволюция системы

1. **Горизонтально:** несколько реплик `api` за nginx; несколько `worker` с `SKIP LOCKED`.
2. **Транскод:** новые job-типы, отдельный bucket `transcoded/`.
3. **CDN:** замена nginx `/media` на внешний CDN с теми же ключами MinIO.
4. **Read replicas PostgreSQL** — при росте чтения ленты (вне scope ТЗ).
5. **Метрика просмотра:** порог по % досмотра (см. раздел «Раздача»), анти-накрутка.

## Структура репозитория (целевая)

```
backend/          # Spring Boot (API + worker)
frontend/         # Статика
infra/            # docker-compose.yml, deploy.sh, nginx.conf
docs/             # architecture.md, db_schema.md, deployment.md
storage/          # Описание бакетов MinIO (документация)
```

Детали развёртывания сервисов и портов — в [deployment.md](deployment.md).
