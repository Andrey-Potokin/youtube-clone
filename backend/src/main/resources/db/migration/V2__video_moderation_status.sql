-- Очередь модерации публикаций и отклонённые загрузки.
ALTER TABLE videos DROP CONSTRAINT IF EXISTS videos_status_check;

ALTER TABLE videos
    ADD CONSTRAINT videos_status_check
        CHECK (status IN (
            'UPLOADING',
            'PROCESSING',
            'PENDING_MODERATION',
            'READY',
            'HIDDEN',
            'FAILED',
            'REJECTED'
        ));

CREATE INDEX IF NOT EXISTS videos_moderation_queue_idx
    ON videos (created_at DESC)
    WHERE status = 'PENDING_MODERATION' AND deleted_at IS NULL;