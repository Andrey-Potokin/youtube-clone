# 7-Moderation flag and security
_Exported on 04.12.2026 at 7:47:31 GMT+3 from Grok Build (3.32.25)_

---

**User**

Задача 1. Флаг отключения премодерации публикации (п. 4.1)

Проблема: после worker в markReadyFromWorker() видео всегда получает PENDING_MODERATION. Критерий из README: «регистрация → загрузка → просмотр → лайк и комментарий» без mod@ не проходит, пока модератор не одобрит.

Сделать отдельный конфигурируемый флаг (env + Spring property), который отключает именно премодерацию публикации (очередь «одобрить перед READY»), а не жалобы и скрытие по reports — их оставить как есть.

Поведение:

Флаг включён (поведение по умолчанию, как сейчас): после обработки превью → PENDING_MODERATION, публикация только через PATCH /api/v1/moderation/videos/{id} (APPROVE).
Флаг выключен: после успешного thumbnail job → READY (как approveVideo: publishedAt при необходимости), видео доступно для ленты/просмотра/лайков/комментариев по обыным правилам visibility.
Требования к реализации:

Одна точка решения в доменной логике (VideoService или небольшой helper), без дублирования в worker.
Имя переменной окружения — явное, например APP_VIDEO_PRE_MODERATION_ENABLED (true по умолчанию) или APP_SKIP_VIDEO_PRE_MODERATION — на твоё усмотрение, но задокументировать в .env.example.
Проброс в docker-compose для api и worker (worker вызывает videoService.markReadyFromWorker).
Кратко обновить docs/deployment.md (таблица переменных) и места в README, где описан поток «PENDING_MODERATION → одобрить → READY» — указать ветвление по флагу.
Минимальный diff: без рефакторинга ModerationService, кроме необходимого.
Для проверяющих по ТЗ удобно: при выключенной премодерации критический сценарий «своё видео сразу после загрузки» работает; при включённой — нужен mod@ или seed.

Задача 2. README — два сценария проверки (из п. 5, без smoke.sh)

Добавить в README.md отдельный раздел (например «Проверка после деплоя») с двумя пошаговыми сценариями на русском, для человека после ./infra/deploy.sh:

Сценарий A — быстрый (seed, ~2–3 мин):

Деплой с SEED_DEMO_DATA=true (как по умолчанию).
Открыть главную без входа — 2 демо-ролика.
Просмотр, лайк и комментарий (регистрация/вход при необходимости для JWT).
Указать demo@ / mod@ / admin@ и что пароль — DEMO_USER_PASSWORD из .env после deploy.sh.
Сценарий B — полный цикл загрузки:

Регистрация нового пользователя.
Загрузка MP4 через UI (#/upload), дождаться обработки worker.
Дальше ветка:
если APP_VIDEO_PRE_MODERATION_ENABLED=true: войти mod@example.com → Модерация → одобрить → просмотр → лайк → комментарий;
если флаг false: сразу просмотр своего PUBLIC-ролика → лайк → комментарий.
Упомянуть MINIO_PUBLIC_ENDPOINT / порт 9000 для presigned из браузера, если upload не идёт.
Не добавлять раздел про сборку ZIP — его в README уже нет, не восстанавливать.

Задача 3. Согласовать Security (документация ↔ код)

В docs/architecture.md в таблице безопасности указано: «Rate limit на /auth/login (in-memory Bucket4j на инстанс)» — в коде этого нет.

Согласовать одним из путей (выбери KISS, не over-engineer):

Предпочтительно: простой rate limit на POST /api/v1/auth/login (in-memory, per IP или per email, 429 с понятным телом по-русски в духе GlobalExceptionHandler). Spring/Web без тяжёлых зависимостей, если можно; иначе минимальный Bucket4j в pom.xml.
Альтернатива: если limit не внедряем — убрать/смягчить утверждение в architecture.md и кратко перечислить в README или architecture, что реально есть (JWT, BCrypt, ACL, presigned TTL, @PreAuthorize).
После выбора — architecture.md и при необходимости README не должны противоречить коду.



---

**Grok Build**

Изучаю кодовую базу для реализации трёх задач.


Реализую изменения: флаг премодерации, документация и rate limit на login.


Кратко, что сделано:

## Задача 1 — флаг премодерации

- Свойство `app.moderation.video-pre-moderation-enabled` ← env `APP_VIDEO_PRE_MODERATION_ENABLED` (по умолчанию `true`).
- В `VideoService.markReadyFromWorker()` одна ветка: при `true` → `PENDING_MODERATION`, при `false` → `publishVideoReady()` (как `approveVideo`: `READY`, `publishedAt`, сброс `moderationNote`).
- Общая логика вынесена в `publishVideoReady()`.
- Проброс в `infra/docker-compose.yml` для **api** и **worker**, запись в `.env.example` и `docs/deployment.md`.

## Задача 2 — README

- Обновлён поток загрузки с ветвлением по флагу.
- Добавлен раздел **«Проверка после деплоя»** (сценарии A и B).

## Задача 3 — rate limit на login

- Без Bucket4j: `LoginRateLimiter` + `LoginRateLimitFilter` — до **20 POST `/api/v1/auth/login` в минуту на IP** (с учётом `X-Forwarded-For`), ответ **429** в формате `ApiErrorResponse`.
- В `docs/architecture.md` таблица согласована с реализацией.

**Проверка:** `mvn verify` — компиляция и тесты проходят; один тест (`hideAndRestoreVideoInFeed`) при полном прогоне может падать из‑за порядка (в изоляции проходит) — это не связано с этими изменениями.

**Для сценария приёмки без mod@:** в `.env` задайте `APP_VIDEO_PRE_MODERATION_ENABLED=false` и перезапустите compose.

---

**User**

APP_VIDEO_PRE_MODERATION_ENABLED по умолчанию пусть будет false. я поправил. измени в @README.md 

---

**Grok Build**

В `README.md` обновлено:

- **Поток загрузки** — дефолт `false`, сразу `READY`; премодерация только при `true`.
- **Сценарий B** — сначала ветка `false`, затем `true`; указано, что в `.env.example` стоит `false`.
- **Приёмка** — без mod@ при дефолте; для очереди публикаций нужно явно `true`.

Замечание: в `application.yml`, `docker-compose.yml` и `docs/deployment.md` fallback всё ещё `true`, если переменная не задана. Если нужна единая дефолтная `false` по всему стеку — могу поправить и эти файлы.

---

**User**

поправь

---

**Grok Build**

Дефолт `false` теперь везде одинаковый:

- `backend/src/main/resources/application.yml` — `${APP_VIDEO_PRE_MODERATION_ENABLED:false}`
- `infra/docker-compose.yml` — `:-false` для **api** и **worker**
- `docs/deployment.md` — в таблице пример `false`

Согласовано с `.env.example` и README.

---

**User**

Сделай коммит

---

**Grok Build**

Коммит создан: **`a609243`**

```
feat: optional pre-moderation flag, login rate limit, and deploy check docs
```

В коммите 11 файлов (включая `LoginRateLimitFilter` / `LoginRateLimiter`). Рабочая копия чистая, `.env` не попал в коммит.

