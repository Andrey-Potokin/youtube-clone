ALTER TABLE videos
    ADD COLUMN IF NOT EXISTS moderation_note TEXT;