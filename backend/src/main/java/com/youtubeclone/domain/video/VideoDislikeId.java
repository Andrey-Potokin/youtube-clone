package com.youtubeclone.domain.video;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class VideoDislikeId implements Serializable {

    private UUID userId;
    private UUID videoId;

    public VideoDislikeId() {
    }

    public VideoDislikeId(UUID userId, UUID videoId) {
        this.userId = userId;
        this.videoId = videoId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        VideoDislikeId that = (VideoDislikeId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(videoId, that.videoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, videoId);
    }
}