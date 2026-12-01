package com.youtubeclone.domain.feed;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class UserHiddenVideoId implements Serializable {

    private UUID userId;
    private UUID videoId;

    public UserHiddenVideoId() {
    }

    public UserHiddenVideoId(UUID userId, UUID videoId) {
        this.userId = userId;
        this.videoId = videoId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getVideoId() {
        return videoId;
    }

    public void setVideoId(UUID videoId) {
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
        UserHiddenVideoId that = (UserHiddenVideoId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(videoId, that.videoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, videoId);
    }
}