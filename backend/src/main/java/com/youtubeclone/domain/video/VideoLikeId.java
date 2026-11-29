package com.youtubeclone.domain.video;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class VideoLikeId implements Serializable {

    private UUID userId;
    private UUID videoId;

    public VideoLikeId() {
    }

    public VideoLikeId(UUID userId, UUID videoId) {
        this.userId = userId;
        this.videoId = videoId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof VideoLikeId that)) {
            return false;
        }
        return Objects.equals(userId, that.userId) && Objects.equals(videoId, that.videoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, videoId);
    }
}