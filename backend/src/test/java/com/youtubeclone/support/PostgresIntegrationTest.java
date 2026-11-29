package com.youtubeclone.support;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;

/**
 * Встроенный PostgreSQL (Zonky) — без Docker/Testcontainers.
 * Удобно на macOS, когда сокет Docker Desktop недоступен из JVM.
 */
@AutoConfigureEmbeddedDatabase(
        type = AutoConfigureEmbeddedDatabase.DatabaseType.POSTGRES,
        provider = AutoConfigureEmbeddedDatabase.DatabaseProvider.ZONKY
)
public abstract class PostgresIntegrationTest {
}