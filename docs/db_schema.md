# Схема базы данных

PostgreSQL 16. Миграции — **Flyway** в `backend/src/main/resources/db/migration/`.
Согласовано с [архитектурой](architecture.md).

## ER-диаграмма

```mermaid
erDiagram
  users ||--o| channels : owns
  channels ||--o{ videos : publishes
  users ||--o{ subscriptions : makes
  channels ||--o{ subscriptions : receives
  videos ||--o{ comments : has
  videos ||--o{ video_likes : has
  users ||--o{ video_likes : gives
  videos ||--o{ video_acl : grants
  users ||--o{ video_acl : granted_to
  videos ||--o{ reports : reported
  users ||--o{ reports : files
  videos ||--o{ media_jobs : processes
  users }o--o{ user_roles : has
  roles ||--o{ user_roles : assigns
  channels ||--o{ playlists : has
  playlists ||--o{ playlist_items : contains
  videos ||--o{ playlist_items : in
  users ||--o{ refresh_tokens : has
```

## Перечисления (enum / check)

Рекомендуется PostgreSQL `ENUM` или `VARCHAR` + `CHECK`:

| Тип | Значения |
|-----|----------|
| `user_status` | `ACTIVE`, `SUSPENDED`, `DELETED` |
| `video_visibility` | `PUBLIC`, `PRIVATE`, `UNLISTED` |
| `video_status` | `UPLOADING`, `PROCESSING`, `PENDING_MODERATION`, `READY`, `HIDDEN`, `FAILED`, `REJECTED` |
| `report_status` | `OPEN`, `RESOLVED`, `DISMISSED` |
| `media_job_type` | `THUMBNAIL` |
| `media_job_status` | `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED` |

## Таблицы

### users

| Колонка | Тип | Описание |
|---------|-----|----------|
| `id` | `UUID` PK | |
| `email` | `VARCHAR(320)` UNIQUE NOT NULL | |
| `password_hash` | `VARCHAR(255)` NOT NULL | BCrypt |
| `display_name` | `VARCHAR(100)` | |
| `status` | `user_status` NOT NULL DEFAULT `ACTIVE` | |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |
| `updated_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |

### roles / user_roles

**roles** — справочник, seed: `USER`, `MODERATOR`, `ADMIN`.

| Колонка | Тип |
|---------|-----|
| `id` | `SMALLINT` PK |
| `name` | `VARCHAR(50)` UNIQUE NOT NULL |

**user_roles** — PK `(user_id, role_id)`.

### channels

Один канал на пользователя (как упрощение YouTube «канал автора»).

| Колонка | Тип | Описание |
|---------|-----|----------|
| `id` | `UUID` PK | |
| `user_id` | `UUID` FK → `users` UNIQUE NOT NULL | |
| `title` | `VARCHAR(200)` NOT NULL | |
| `slug` | `VARCHAR(100)` UNIQUE NOT NULL | URL `/channel/{slug}` |
| `description` | `TEXT` | |
| `avatar_url` | `VARCHAR(512)` | опционально, ключ MinIO |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |

### videos

| Колонка | Тип | Описание |
|---------|-----|----------|
| `id` | `UUID` PK | |
| `channel_id` | `UUID` FK → `channels` NOT NULL | |
| `title` | `VARCHAR(200)` NOT NULL | |
| `description` | `TEXT` | |
| `visibility` | `video_visibility` NOT NULL DEFAULT `PUBLIC` | |
| `status` | `video_status` NOT NULL DEFAULT `UPLOADING` | |
| `object_key` | `VARCHAR(512)` | ключ в MinIO, например `videos/{id}/source.mp4` |
| `content_type` | `VARCHAR(100)` | `video/mp4` |
| `size_bytes` | `BIGINT` | |
| `duration_sec` | `INTEGER` | заполняется worker/ffprobe при необходимости |
| `thumbnail_key` | `VARCHAR(512)` | `thumbnails/{id}.jpg` |
| `view_count` | `BIGINT` NOT NULL DEFAULT 0 | денормализация |
| `like_count` | `BIGINT` NOT NULL DEFAULT 0 | денормализация |
| `published_at` | `TIMESTAMPTZ` | когда стало `READY` |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |
| `updated_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |
| `deleted_at` | `TIMESTAMPTZ` | soft delete |
| `moderation_note` | `TEXT` | сообщение модератора при отклонении (`REJECTED`) |

**Ограничения:** при `status = READY` поля `object_key`, `published_at` обязательны
(проверка на уровне сервиса или `CHECK` с осторожностью).

### video_acl

Доступ к `PRIVATE` видео для конкретных пользователей.

| Колонка | Тип |
|---------|-----|
| `video_id` | `UUID` FK → `videos` |
| `user_id` | `UUID` FK → `users` |
| `granted_by` | `UUID` FK → `users` NOT NULL |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |

PK: `(video_id, user_id)`.

### subscriptions

| Колонка | Тип |
|---------|-----|
| `subscriber_id` | `UUID` FK → `users` |
| `channel_id` | `UUID` FK → `channels` |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |

UNIQUE `(subscriber_id, channel_id)`.

### video_likes

| Колонка | Тип |
|---------|-----|
| `user_id` | `UUID` FK → `users` |
| `video_id` | `UUID` FK → `videos` |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |

PK: `(user_id, video_id)`. При INSERT/DELETE — обновление `videos.like_count` в сервисе.

### video_dislikes

PK `(user_id, video_id)` — дизлайк видео; при лайке дизлайк снимается и наоборот. Отдельного счётчика дизлайков нет.

### comments

| Колонка | Тип | Описание |
|---------|-----|----------|
| `id` | `UUID` PK | |
| `video_id` | `UUID` FK → `videos` NOT NULL | |
| `user_id` | `UUID` FK → `users` NOT NULL | |
| `parent_id` | `UUID` FK → `comments` NULL | тред |
| `body` | `TEXT` NOT NULL | |
| `is_hidden` | `BOOLEAN` NOT NULL DEFAULT false | модерация |
| `like_count` | `BIGINT` NOT NULL DEFAULT 0 | лайки (для сортировки «популярные») |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |
| `updated_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` | |

### comment_reactions

PK `(user_id, comment_id)`, поле `reaction` — `LIKE` или `DISLIKE` (взаимоисключающие). Дизлайки не увеличивают публичный счётчик.

### comment_reports

Жалобы на комментарии: `comment_id`, `video_id`, `reporter_id`, `reason`, статус `OPEN` / `RESOLVED` / `DISMISSED` (обработка модератором, действие `HIDE_COMMENT`).

### playlists / playlist_items

**playlists:**

| Колонка | Тип |
|---------|-----|
| `id` | `UUID` PK |
| `channel_id` | `UUID` FK → `channels` |
| `title` | `VARCHAR(200)` NOT NULL |
| `visibility` | `video_visibility` NOT NULL DEFAULT `PUBLIC` |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |

**playlist_items:**

| Колонка | Тип |
|---------|-----|
| `playlist_id` | `UUID` FK → `playlists` |
| `video_id` | `UUID` FK → `videos` |
| `position` | `INTEGER` NOT NULL |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |

PK: `(playlist_id, video_id)`. UNIQUE `(playlist_id, position)`.

### reports

| Колонка | Тип |
|---------|-----|
| `id` | `UUID` PK |
| `video_id` | `UUID` FK → `videos` NOT NULL |
| `reporter_id` | `UUID` FK → `users` NOT NULL |
| `reason` | `TEXT` NOT NULL |
| `status` | `report_status` NOT NULL DEFAULT `OPEN` |
| `resolved_by` | `UUID` FK → `users` NULL |
| `resolution_note` | `TEXT` | |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |
| `resolved_at` | `TIMESTAMPTZ` | |

UNIQUE `(video_id, reporter_id)` WHERE `status = 'OPEN'` (частичный индекс) — одна активная жалоба от пользователя на видео.

### user_hidden_videos / user_blocked_channels

Персональные настройки ленты (пункты «Не интересует» и «Не рекомендовать канал»).

| Таблица | PK | Назначение |
|---------|-----|------------|
| `user_hidden_videos` | `(user_id, video_id)` | скрытое видео в ленте, поиске и списках канала |
| `user_blocked_channels` | `(user_id, channel_id)` | видео канала не показываются зрителю в рекомендациях |

### media_jobs

Очередь обработки превью (и будущих job-типов).

| Колонка | Тип |
|---------|-----|
| `id` | `UUID` PK |
| `video_id` | `UUID` FK → `videos` NOT NULL |
| `job_type` | `media_job_type` NOT NULL |
| `status` | `media_job_status` NOT NULL DEFAULT `PENDING` |
| `attempts` | `INTEGER` NOT NULL DEFAULT 0 |
| `max_attempts` | `INTEGER` NOT NULL DEFAULT 5 |
| `last_error` | `TEXT` | |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |
| `updated_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |
| `started_at` | `TIMESTAMPTZ` | |
| `finished_at` | `TIMESTAMPTZ` | |

### refresh_tokens

| Колонка | Тип |
|---------|-----|
| `id` | `UUID` PK |
| `user_id` | `UUID` FK → `users` NOT NULL |
| `token_hash` | `VARCHAR(64)` NOT NULL | SHA-256 hex |
| `expires_at` | `TIMESTAMPTZ` NOT NULL |
| `created_at` | `TIMESTAMPTZ` NOT NULL DEFAULT `now()` |
| `revoked_at` | `TIMESTAMPTZ` | |

INDEX `(user_id)`, INDEX `(token_hash)` UNIQUE.

## Индексы

| Индекс | Назначение |
|--------|------------|
| `videos_channel_id_published_at_idx` ON `videos(channel_id, published_at DESC)` WHERE `deleted_at IS NULL` | лента канала |
| `videos_feed_idx` ON `videos(published_at DESC)` WHERE `status = 'READY' AND visibility = 'PUBLIC' AND deleted_at IS NULL` | главная |
| `videos_search_idx` GIN `to_tsvector('russian', title \|\| ' ' \|\| coalesce(description, ''))` | полнотекстовый поиск |
| `videos_title_trgm_idx` GIN `title gin_trgm_ops` | опционально: `pg_trgm` для подстроки |
| `subscriptions_subscriber_idx` ON `subscriptions(subscriber_id)` | кого смотрю |
| `subscriptions_channel_idx` ON `subscriptions(channel_id)` | подписчики |
| `comments_video_created_idx` ON `comments(video_id, created_at)` | комментарии |
| `reports_status_created_idx` ON `reports(status, created_at)` | очередь модерации |
| `media_jobs_pending_idx` ON `media_jobs(created_at)` WHERE `status = 'PENDING'` | worker |
| `video_acl_user_idx` ON `video_acl(user_id)` | список доступных private |

## Хранение метаданных vs объекты MinIO

| Данные | Где хранится |
|--------|--------------|
| Название, описание, visibility, статусы, счётчики | PostgreSQL `videos` |
| Пути к файлам | `object_key`, `thumbnail_key` |
| Видеофайл, превью | MinIO bucket (например `youtube-media`) |

Соглашение по ключам:

```
videos/{videoId}/source.mp4
thumbnails/{videoId}.jpg
uploads/tmp/{uploadSessionId}/part   # при multipart, если используется
```

`videoId` = UUID из БД; не доверять клиенту при формировании ключей.

## DDL-черновик (Flyway V1)

Ниже — свёрнутый SQL для первой миграции. При реализации enum можно заменить на `CREATE TYPE`.

```sql
-- V1__init_schema.sql (черновик)

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(320) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    display_name    VARCHAR(100),
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE roles (
    id   SMALLINT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

INSERT INTO roles (id, name) VALUES
    (1, 'USER'),
    (2, 'MODERATOR'),
    (3, 'ADMIN');

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id SMALLINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE channels (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    title       VARCHAR(200) NOT NULL,
    slug        VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    avatar_url  VARCHAR(512),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE videos (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id     UUID NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    title          VARCHAR(200) NOT NULL,
    description    TEXT,
    visibility     VARCHAR(20) NOT NULL DEFAULT 'PUBLIC'
        CHECK (visibility IN ('PUBLIC', 'PRIVATE', 'UNLISTED')),
    status         VARCHAR(20) NOT NULL DEFAULT 'UPLOADING'
        CHECK (status IN ('UPLOADING', 'PROCESSING', 'READY', 'HIDDEN', 'FAILED')),
    object_key     VARCHAR(512),
    content_type   VARCHAR(100),
    size_bytes     BIGINT,
    duration_sec   INTEGER,
    thumbnail_key  VARCHAR(512),
    view_count     BIGINT NOT NULL DEFAULT 0,
    like_count     BIGINT NOT NULL DEFAULT 0,
    published_at   TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ
);

CREATE TABLE video_acl (
    video_id    UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    granted_by  UUID NOT NULL REFERENCES users(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (video_id, user_id)
);

CREATE TABLE subscriptions (
    subscriber_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    channel_id    UUID NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (subscriber_id, channel_id)
);

CREATE TABLE video_likes (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    video_id   UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, video_id)
);

CREATE TABLE comments (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    video_id   UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    parent_id  UUID REFERENCES comments(id) ON DELETE CASCADE,
    body       TEXT NOT NULL,
    is_hidden  BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE playlists (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id  UUID NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    title       VARCHAR(200) NOT NULL,
    visibility  VARCHAR(20) NOT NULL DEFAULT 'PUBLIC'
        CHECK (visibility IN ('PUBLIC', 'PRIVATE', 'UNLISTED')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE playlist_items (
    playlist_id UUID NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
    video_id    UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (playlist_id, video_id),
    UNIQUE (playlist_id, position)
);

CREATE TABLE reports (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    video_id        UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    reporter_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason          TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    resolved_by     UUID REFERENCES users(id),
    resolution_note TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at     TIMESTAMPTZ
);

CREATE TABLE media_jobs (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    video_id     UUID NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
    job_type     VARCHAR(30) NOT NULL DEFAULT 'THUMBNAIL'
        CHECK (job_type IN ('THUMBNAIL')),
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
    attempts     INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    last_error   TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at   TIMESTAMPTZ,
    finished_at  TIMESTAMPTZ
);

CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at TIMESTAMPTZ
);

-- Индексы
CREATE INDEX videos_channel_published_idx
    ON videos (channel_id, published_at DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX videos_public_feed_idx
    ON videos (published_at DESC)
    WHERE status = 'READY' AND visibility = 'PUBLIC' AND deleted_at IS NULL;

CREATE INDEX videos_fts_idx ON videos
    USING GIN (to_tsvector('russian', title || ' ' || coalesce(description, '')));

CREATE INDEX subscriptions_subscriber_idx ON subscriptions (subscriber_id);
CREATE INDEX subscriptions_channel_idx ON subscriptions (channel_id);
CREATE INDEX comments_video_created_idx ON comments (video_id, created_at);
CREATE INDEX reports_status_created_idx ON reports (status, created_at);
CREATE INDEX media_jobs_pending_idx ON media_jobs (created_at) WHERE status = 'PENDING';
CREATE INDEX video_acl_user_idx ON video_acl (user_id);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);

CREATE UNIQUE INDEX reports_one_open_per_user_video_idx
    ON reports (video_id, reporter_id)
    WHERE status = 'OPEN';
```

## Примеры запросов

### Главная лента (публичные готовые видео)

```sql
SELECT v.id, v.title, v.thumbnail_key, v.view_count, v.published_at,
       c.title AS channel_title, c.slug AS channel_slug
FROM videos v
JOIN channels c ON c.id = v.channel_id
WHERE v.status = 'READY'
  AND v.visibility = 'PUBLIC'
  AND v.deleted_at IS NULL
ORDER BY v.published_at DESC
LIMIT :limit OFFSET :offset;
```

### Поиск по названию и описанию

```sql
SELECT v.id, v.title, ts_rank(
           to_tsvector('russian', v.title || ' ' || coalesce(v.description, '')),
           plainto_tsquery('russian', :q)
       ) AS rank
FROM videos v
WHERE v.status = 'READY'
  AND v.visibility = 'PUBLIC'
  AND v.deleted_at IS NULL
  AND to_tsvector('russian', v.title || ' ' || coalesce(v.description, ''))
      @@ plainto_tsquery('russian', :q)
ORDER BY rank DESC, v.published_at DESC
LIMIT :limit;
```

### Проверка доступа к private видео

```sql
SELECT EXISTS (
    SELECT 1 FROM videos v
    JOIN channels c ON c.id = v.channel_id
    WHERE v.id = :videoId
      AND (
          v.visibility = 'PUBLIC'
          OR (v.visibility = 'UNLISTED')
          OR (v.visibility = 'PRIVATE' AND (
              c.user_id = :currentUserId
              OR EXISTS (
                  SELECT 1 FROM video_acl a
                  WHERE a.video_id = v.id AND a.user_id = :currentUserId
              )
          ))
      )
      AND v.status IN ('READY', 'HIDDEN')  -- владелец может видеть HIDDEN
      AND v.deleted_at IS NULL
) AS allowed;
```

### Claim job для worker

```sql
UPDATE media_jobs
SET status = 'PROCESSING',
    attempts = attempts + 1,
    started_at = now(),
    updated_at = now()
WHERE id = (
    SELECT id FROM media_jobs
    WHERE status = 'PENDING'
      AND attempts < max_attempts
    ORDER BY created_at
    FOR UPDATE SKIP LOCKED
    LIMIT 1
)
RETURNING *;
```

## Soft delete и каскады

- **users:** `status = DELETED` вместо физического удаления при необходимости;
  канал и видео каскадно через FK.
- **videos:** `deleted_at` — скрытие из UI; объекты в MinIO удаляются отдельным
  job (будущее) или при hard delete по политике хранения.

## Seed-данные (демо)

Отдельная миграция `V2__seed_demo.sql` или Spring `CommandLineRunner` с профилем `seed`:

- пользователь `demo@example.com`, роль `USER`;
- модератор `mod@example.com`, роль `MODERATOR`;
- админ `admin@example.com`, роль `ADMIN`;
- 1–2 канала, несколько записей `videos` в `READY` с объектами в MinIO (см. [deployment.md](deployment.md)).