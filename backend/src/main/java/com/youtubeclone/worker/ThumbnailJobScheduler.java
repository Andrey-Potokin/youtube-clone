package com.youtubeclone.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Profile("worker")
@Component
public class ThumbnailJobScheduler {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailJobScheduler.class);

    private final JdbcTemplate jdbcTemplate;

    public ThumbnailJobScheduler(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(fixedDelayString = "${app.worker.poll-interval-ms:3000}")
    void pollPendingJobs() {
        Integer pending = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM media_jobs WHERE status = 'PENDING'",
                Integer.class
        );
        if (pending != null && pending > 0) {
            log.debug("Pending media jobs: {} (thumbnail processor — next iteration)", pending);
        }
    }
}