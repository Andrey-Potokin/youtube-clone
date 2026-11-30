package com.youtubeclone.worker;

import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.service.VideoService;
import com.youtubeclone.storage.ObjectStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Profile("worker")
@Component
public class ThumbnailJobScheduler {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailJobScheduler.class);
    private static final String FFMPEG = "ffmpeg";

    private final JdbcTemplate jdbcTemplate;
    private final VideoRepository videoRepository;
    private final ObjectStorageService objectStorageService;
    private final VideoService videoService;

    public ThumbnailJobScheduler(
            JdbcTemplate jdbcTemplate,
            VideoRepository videoRepository,
            ObjectStorageService objectStorageService,
            VideoService videoService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.videoRepository = videoRepository;
        this.objectStorageService = objectStorageService;
        this.videoService = videoService;
    }

    @Scheduled(fixedDelayString = "${app.worker.poll-interval-ms:3000}")
    void pollPendingJobs() {
        ClaimedJob job = claimNextJob();
        if (job == null) {
            return;
        }
        try {
            processJob(job);
        } catch (Exception e) {
            log.warn("Thumbnail job {} failed: {}", job.id(), e.getMessage());
            handleFailure(job, e);
        }
    }

    private ClaimedJob claimNextJob() {
        String sql = """
                WITH picked AS (
                    SELECT id FROM media_jobs
                    WHERE status = 'PENDING' AND job_type = 'THUMBNAIL'
                    ORDER BY created_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE media_jobs j
                SET status = 'PROCESSING',
                    started_at = COALESCE(j.started_at, ?),
                    updated_at = ?
                FROM picked
                WHERE j.id = picked.id
                RETURNING j.id, j.video_id, j.attempts, j.max_attempts
                """;
        Timestamp now = ts(Instant.now());
        List<ClaimedJob> rows = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new ClaimedJob(
                        UUID.fromString(rs.getString("id")),
                        UUID.fromString(rs.getString("video_id")),
                        rs.getInt("attempts"),
                        rs.getInt("max_attempts")
                ),
                now,
                now
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void processJob(ClaimedJob job) throws IOException, InterruptedException {
        VideoEntity video = videoRepository.findActiveById(job.videoId())
                .orElseThrow(() -> new IllegalStateException("Video not found"));
        String objectKey = video.getObjectKey();
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalStateException("Missing object_key");
        }

        Path workDir = Files.createTempDirectory("thumb-" + job.videoId());
        Path source = workDir.resolve("source.mp4");
        Path thumb = workDir.resolve("thumb.jpg");
        try {
            String thumbnailKey = ObjectStorageService.thumbnailObjectKey(job.videoId());
            if (video.getThumbnailKey() != null && !video.getThumbnailKey().isBlank()) {
                thumbnailKey = video.getThumbnailKey();
                log.info("Custom thumbnail for video {}, skip ffmpeg", job.videoId());
            } else {
                objectStorageService.downloadToFile(objectKey, source);
                runFfmpeg(source, thumb);
                objectStorageService.uploadFile(thumbnailKey, thumb, "image/jpeg");
            }
            videoService.markReadyFromWorker(job.videoId(), thumbnailKey);
            markJobCompleted(job.id());
            log.info("Video {} sent to moderation queue", job.videoId());
        } finally {
            deleteRecursively(workDir);
        }
    }

    private void runFfmpeg(Path source, Path thumb) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(
                FFMPEG,
                "-y",
                "-ss", "1",
                "-i", source.toString(),
                "-vframes", "1",
                "-q:v", "2",
                thumb.toString()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            while (reader.readLine() != null) {
                // drain
            }
        }
        int exit = process.waitFor();
        if (exit != 0 || !Files.isRegularFile(thumb)) {
            throw new IllegalStateException("ffmpeg failed with exit code " + exit);
        }
    }

    private void markJobCompleted(UUID jobId) {
        jdbcTemplate.update(
                """
                        UPDATE media_jobs
                        SET status = 'COMPLETED', finished_at = ?, updated_at = ?
                        WHERE id = ?
                        """,
                ts(Instant.now()),
                ts(Instant.now()),
                jobId
        );
    }

    private void handleFailure(ClaimedJob job, Exception error) {
        int nextAttempts = job.attempts() + 1;
        String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        if (nextAttempts >= job.maxAttempts()) {
            jdbcTemplate.update(
                    """
                            UPDATE media_jobs
                            SET status = 'FAILED',
                                attempts = ?,
                                last_error = ?,
                                finished_at = ?,
                                updated_at = ?
                            WHERE id = ?
                            """,
                    nextAttempts,
                    message,
                    ts(Instant.now()),
                    ts(Instant.now()),
                    job.id()
            );
            videoService.markFailedFromWorker(job.videoId(), message);
            return;
        }
        jdbcTemplate.update(
                """
                        UPDATE media_jobs
                        SET status = 'PENDING',
                            attempts = ?,
                            last_error = ?,
                            updated_at = ?
                        WHERE id = ?
                        """,
                nextAttempts,
                message,
                ts(Instant.now()),
                job.id()
        );
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }

    private static void deleteRecursively(Path dir) {
        try {
            if (Files.exists(dir)) {
                try (var stream = Files.walk(dir)) {
                    stream.sorted((a, b) -> b.compareTo(a))
                            .forEach(path -> {
                                try {
                                    Files.deleteIfExists(path);
                                } catch (IOException ignored) {
                                }
                            });
                }
            }
        } catch (IOException ignored) {
        }
    }

    private record ClaimedJob(UUID id, UUID videoId, int attempts, int maxAttempts) {
    }
}