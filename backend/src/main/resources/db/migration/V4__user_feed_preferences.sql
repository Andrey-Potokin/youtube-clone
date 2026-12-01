CREATE TABLE user_hidden_videos (
    user_id  UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    video_id UUID NOT NULL REFERENCES videos (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, video_id)
);

CREATE TABLE user_blocked_channels (
    user_id    UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    channel_id UUID NOT NULL REFERENCES channels (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, channel_id)
);

CREATE INDEX user_hidden_videos_user_idx ON user_hidden_videos (user_id);
CREATE INDEX user_blocked_channels_user_idx ON user_blocked_channels (user_id);