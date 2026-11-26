package com.youtubeclone.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

@Testcontainers
public abstract class PostgresTestContainer {

    static {
        Path defaultSock = Path.of("/var/run/docker.sock");
        if (!Files.exists(defaultSock)) {
            Path macSock = Path.of(System.getProperty("user.home"), ".docker/run/docker.sock");
            if (Files.exists(macSock)) {
                String sock = macSock.toAbsolutePath().toString();
                System.setProperty("testcontainers.docker.socket.override", sock);
            }
        }
    }

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
}