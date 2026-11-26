package com.youtubeclone.domain.video;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class VideoAclId implements Serializable {

    private UUID videoId;
    private UUID userId;

    public VideoAclId() {
    }

    public VideoAclId(UUID videoId, UUID userId) {
        this.videoId = videoId;
        this.userId = userId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof VideoAclId that)) {
            return false;
        }
        return Objects.equals(videoId, that.videoId) && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(videoId, userId);
    }
}