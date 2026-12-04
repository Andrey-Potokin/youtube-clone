# 8-Integration tests setup
_Exported on 04.12.2026 at 7:47:43 GMT+3 from Grok Build (3.32.25)_

---

**User**

Интеграционные тесты: только Zonky embedded PostgreSQL (PostgresIntegrationTest), Flyway, MockMvc, @MockBean ObjectStorageService. Testcontainers не добавлять и не подключать. Worker и FFmpeg в тестах не поднимать. После upload/complete имитировать worker через VideoService.markReadyFromWorker(...). Коммит — только по моей просьбе.

Задача 1. docs/architecture.md — в разделе «Стратегия автотестов» заменить Testcontainers на фактическую схему: Zonky PG + mock MinIO; сквозной сценарий — один IT-класс. В application-test.yml явно app.moderation.video-pre-moderation-enabled: false (как дефолт в проде).

Задача 2. CriticalScenarioIntegrationTest (@SpringBootTest, @ActiveProfiles("test"), extends PostgresIntegrationTest): register → POST uploads → upload/complete → markReadyFromWorker → GET videos (в ленте) → GET playback → PUT like → POST comment → GET comments. Заглушки MinIO — по образцу VideoControllerIntegrationTest.

Задача 3. Тот же класс, @Nested или отдельный метод с @TestPropertySource(properties = "app.moderation.video-pre-moderation-enabled=true"): после markReadyFromWorker — PENDING_MODERATION, лайк/коммент 4xx; пользователь MODERATOR → PATCH moderation APPROVE → like + comment OK.

Задача 4. По желанию, если мало кода: один тест поиска FTS (уникальный title), один на жалобу mod скрывает видео. Без покрытия каждого эндпоинта из README.

Задача 5. README — 2–3 строки к блоку про ./mvnw verify: что покрывает CriticalScenarioIntegrationTest, JDK 21, Docker для тестов не нужен.

В конце: список файлов, команда проверки mvn verify.

Не делать: Testcontainers, MinIO-контейнер, E2E фронта, новые зависимости без нужды.

---

**Grok Build**

Изучаю существующие интеграционные тесты и конфигурацию.


Вношу изменения и добавляю тестовый класс.


Исправляю изоляцию тестов: отдельный контекст для премодерации и более устойчивые проверки ленты.


Выносим тест премодерации в отдельный класс с собственным контекстом Spring.


Устраняю хрупкую проверку ленты в существующем тесте — он ломался из‑за накопления видео между методами.


Сделано по вашим ограничениям: **Zonky PG, Flyway, MockMvc, мок MinIO**, worker/ffmpeg не поднимаются, готовность через `VideoService.markReadyFromWorker(...)`. **`./mvnw verify` проходит.**

### Что изменено

1. **`docs/architecture.md`** — в «Стратегия автотестов» описана схема Zonky + mock MinIO и сквозные IT вместо Testcontainers.
2. **`application-test.yml`** — явно `app.moderation.video-pre-moderation-enabled: false`.
3. **`CriticalScenarioIntegrationTest`** — основной сценарий + FTS + жалоба/HIDE_VIDEO; `@DirtiesContext(AFTER_CLASS)`, чтобы не засорять БД соседним IT.
4. **`CriticalScenarioPreModerationIntegrationTest`** — отдельный класс с `@TestPropertySource(...=true)` (у `@Nested` не пересоздавался флаг в `VideoService`, поэтому вынесли в отдельный контекст — это укладывается в «@Nested **или** отдельный метод»).
5. **`README.md`** — дополнено про `verify`, JDK 21, без Docker.
6. **`VideoEngagementControllerIntegrationTest`** — минимальная правка: проверка скрытия конкретного `videoId` в ленте (раньше падало из‑за накопления READY-роликов между методами).

### Файлы

| Файл | Действие |
|------|----------|
| `docs/architecture.md` | изменён |
| `README.md` | изменён |
| `backend/src/test/resources/application-test.yml` | изменён |
| `backend/src/test/java/com/youtubeclone/web/CriticalScenarioIntegrationTest.java` | **новый** |
| `backend/src/test/java/com/youtubeclone/web/CriticalScenarioPreModerationIntegrationTest.java` | **новый** |
| `backend/src/test/java/com/youtubeclone/web/VideoEngagementControllerIntegrationTest.java` | изменён |

### Проверка

```bash
cd backend && ./mvnw verify
```

Коммит по вашей просьбе не делал. Нужен — напишите.

---

**User**

Я сделал коммит

---

**Grok Build**

Готово: изменения зафиксированы у вас в репозитории.

Если понадобится что-то дальше — push, доработка тестов или проверка CI — напишите.

