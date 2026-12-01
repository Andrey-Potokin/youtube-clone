# Клон YouTube (тестовое задание)

Веб-сервис — копия YouTube, созданный с помощью ИИ-агентов.

## Задача

Экраны: главная с лентой видео, просмотр (плеер, лайки, комментарии),
канал (видео, плейлисты, подписка), поиск по названию, загрузка
(выбор файла, прогресс, метаданные), вход и регистрация, модерация
(жалобы, скрытие видео).

Начинка:

- загрузка, хранение и раздача видео — сердце системы;
- роли: пользователь, модератор, администратор;
- приватные видео — доступ только тем, кому разрешил владелец;
- автотесты критичного поведения;
- скрипт наполнения базы демо-данными;
- деплой на чистой Ubuntu одной командой.

Критерии приёмки:

1. После развёртывания сразу работает сценарий
   «регистрация → загрузка → просмотр → лайк и комментарий».
2. Разворачивание — одной командой из README.
3. Каждая фича завершается осмысленным коммитом.

## Стек

Java 21 + Spring Boot 3, PostgreSQL 16, MinIO (S3-совместимое хранилище),
docker-compose. Стек заменён с Python + FastAPI на Java по согласованию.

## Документация

| Документ | Содержание |
| ---------- | ------------ |
| [docs/architecture.md](docs/architecture.md) | Варианты архитектуры, выбранное решение, подсистемы |
| [docs/db_schema.md](docs/db_schema.md) | Схема БД, индексы, DDL-черновик Flyway |
| [docs/deployment.md](docs/deployment.md) | Docker Compose, `deploy.sh`, переменные окружения |

Правила для агентов и разработчиков: [AGENTS.md](AGENTS.md).

## Запуск

Локальная разработка:

1. Скопировать переменные: `cp .env.example .env` и задать секреты.
2. Поднять стек: `./infra/deploy.sh` или `docker compose -f infra/docker-compose.yml --env-file .env up --build`.
3. Открыть `http://localhost/` (фронт) и `http://localhost/swagger-ui.html` (API).

### Videos API (кратко)

| Метод | Путь | Доступ |
| ------- | ------ | -------- |
| `POST` | `/api/v1/videos/uploads` | JWT — presigned PUT в MinIO |
| `POST` | `/api/v1/videos/{id}/upload/complete` | JWT — владелец канала |
| `POST` | `/api/v1/videos/{id}/thumbnail/upload` | JWT — presigned PUT для превью (JPEG/PNG) |
| `POST` | `/api/v1/videos/{id}/thumbnail/complete` | JWT — подтвердить загрузку превью |
| `GET` | `/api/v1/videos` | публичная лента (`READY` + `PUBLIC`) |
| `GET` | `/api/v1/videos/{id}` | по visibility / владельцу |
| `GET` | `/api/v1/videos/{id}/playback` | presigned GET (без счётчика) |
| `POST` | `/api/v1/videos/{id}/views` | +1 просмотр, когда в плеере достигнуто 80% длительности (один раз за сессию вкладки) |
| `GET/PUT` | `/api/v1/videos/{id}/like` | состояние (`liked`, `disliked`, `likeCount`) / лайк (JWT для PUT) |
| `PUT` | `/api/v1/videos/{id}/dislike` | переключить дизлайк (JWT); счётчик дизлайков не отдаётся |
| `GET/POST` | `/api/v1/videos/{id}/comments` | корневые комментарии (`sort=top\|newest`, `parentId` для ответов) / новый (JWT для POST) |
| `GET` | `/api/v1/videos/{id}/comments/count` | всего комментариев (с ответами) |
| `PUT` | `/api/v1/videos/{id}/comments/{commentId}/like` | лайк комментария (JWT) |
| `PUT` | `/api/v1/videos/{id}/comments/{commentId}/dislike` | дизлайк комментария (JWT); счётчик только у лайков |
| `POST` | `/api/v1/videos/{id}/comments/{commentId}/reports` | жалоба на комментарий (JWT) |
| `GET` | `/api/v1/videos/search?q=` | полнотекстовый поиск (PostgreSQL FTS) |
| `GET` | `/api/v1/channels/{slug}` | канал, подписчики, подписка (если JWT) |
| `GET/PUT` | `/api/v1/channels/{slug}/subscription` | состояние / подписка (JWT для PUT) |
| `GET` | `/api/v1/channels/{slug}/videos` | видео канала |
| `POST` | `/api/v1/videos/{id}/reports` | жалоба на видео (JWT) |
| `POST/DELETE` | `/api/v1/videos/{id}/not-interested` | скрыть / вернуть видео в ленте (JWT) |
| `POST` | `/api/v1/videos/{id}/block-channel` | не рекомендовать канал (JWT) |
| `DELETE` | `/api/v1/channels/{slug}/recommendation-block` | снять блок рекомендаций канала (JWT) |
| `GET` | `/api/v1/moderation/videos` | очередь публикаций `PENDING_MODERATION` (MODERATOR, ADMIN) |
| `GET` | `/api/v1/moderation/videos/{id}` | карточка видео в очереди (описание, канал, превью) |
| `GET` | `/api/v1/moderation/videos/{id}/playback` | presigned URL для просмотра в очереди модерации |
| `PATCH` | `/api/v1/moderation/videos/{id}` | одобрить (`APPROVE`) или отклонить (`REJECT`) |
| `GET` | `/api/v1/moderation/reports` | очередь жалоб (MODERATOR, ADMIN) |
| `PATCH` | `/api/v1/moderation/reports/{id}` | скрыть видео или отклонить жалобу |
| `GET` | `/api/v1/moderation/comment-reports` | очередь жалоб на комментарии |
| `PATCH` | `/api/v1/moderation/comment-reports/{id}` | `HIDE_COMMENT` или `DISMISS` |
| `PATCH` | `/api/v1/moderation/comments/{id}` | скрыть комментарий |
| `GET/POST` | `/api/v1/channels/{slug}/playlists` | список / создать (владелец) |
| `GET` | `/api/v1/playlists/{id}` | плейлист с видео |
| `POST/DELETE` | `/api/v1/playlists/{id}/items[/{videoId}]` | добавить / убрать видео (владелец) |
| `GET/POST` | `/api/v1/videos/{id}/access` | список / выдать доступ по email (владелец, только `PRIVATE`) |
| `DELETE` | `/api/v1/videos/{id}/access/{userId}` | отозвать доступ (владелец) |
| `GET` | `/api/v1/me/channel` | JWT — свой канал |
| `PATCH` | `/api/v1/me/channel` | JWT — название и описание канала |
| `GET` | `/api/v1/me/subscriptions` | JWT — каналы, на которые подписан пользователь |
| `GET` | `/api/v1/me/videos/liked` | JWT — понравившиеся видео (пагинация) |
| `GET` | `/api/v1/me/videos/shared` | JWT — приватные ролики, доступные по ACL |
| `GET` | `/api/v1/admin/users?email=` | поиск пользователя (ADMIN) |
| `PUT` | `/api/v1/admin/users/{id}/roles` | назначить роли `{ "roles": ["USER","MODERATOR"] }` (ADMIN) |

**Видимость (как у YouTube + ACL из ТЗ):**

| Значение | Лента / поиск | Кто смотрит |
| ---------- | --------------- | ------------- |
| `PUBLIC` | да | все |
| `UNLISTED` (по ссылке) | нет | любой, у кого есть URL |
| `PRIVATE` | нет | владелец в «Моём канале»; плюс пользователи из `video_acl` — блок «Доступные вам» на главной |

Поток: инициация → опционально превью (JPEG/PNG) → загрузка MP4 → `upload/complete` → worker (превью из первого кадра, если своё не загружено) → `PENDING_MODERATION` → модератор одобряет → `READY` → лайк и комментарий на странице просмотра.
Фронт: «Пожаловаться» на просмотре; пункт «Модерация» в шапке для `mod@` / `admin@`.
Плейлисты: создать на странице своего канала, затем на **своём** видео — «В плейлист».

Фронт (`frontend/`): главная с лентой, просмотр с плеером, загрузка MP4 с прогресс-баром, вход/регистрация.
Для presigned URL из браузера задайте `MINIO_PUBLIC_ENDPOINT` (по умолчанию `http://localhost:9000`) и порт `MINIO_HTTP_PORT`.

После деплоя с `SEED_DEMO_DATA=true` на главной появляются **2 демо-ролика** канала `demo@` (вход не обязателен для просмотра).

Детали, healthchecks и seed: [docs/deployment.md](docs/deployment.md).

## Сдача тестового (ZIP)

Проект сдаётся **архивом**, без обязательного git remote. Перед упаковкой проверьте:

- в архиве нет `.env`, `target/`, `.idea/`, `node_modules/`;
- есть `.env.example` и исходники `backend/`, `frontend/`, `infra/`, `docs/`;
- на проверяющей машине: распаковать → `cp .env.example .env` (или сгенерирует `deploy.sh`) → `./infra/deploy.sh`.

Пример сборки архива из корня репозитория (macOS/Linux):

```bash
zip -r youtube-clone.zip . -x '*.git/*' -x '*/target/*' -x '*/.env' -x '*/node_modules/*' -x '*/.idea/*'
```

## Команда запуска (Ubuntu)

На чистой Ubuntu (Docker и Compose v2): распаковать архив или клонировать репозиторий, затем:

```bash
cd youtube-clone && ./infra/deploy.sh
```

Переменные окружения — шаблон [.env.example](.env.example). Скрипт `deploy.sh`
создаст `.env`, сгенерирует секреты, соберёт контейнеры и (опционально) создаст
демо-пользователей `demo@example.com`, `mod@example.com`, `admin@example.com`.

Локальная сборка backend без установленного Java:

```bash
docker build -t youtube-clone-api ./backend
```

Интеграционные тесты (JUnit + встроенный PostgreSQL через Zonky, **Docker не нужен**):

```bash
cd backend && ./mvnw -q verify
```
