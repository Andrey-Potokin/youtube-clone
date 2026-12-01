package com.youtubeclone.domain.feed;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class UserBlockedChannelId implements Serializable {

    private UUID userId;
    private UUID channelId;

    public UserBlockedChannelId() {
    }

    public UserBlockedChannelId(UUID userId, UUID channelId) {
        this.userId = userId;
        this.channelId = channelId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getChannelId() {
        return channelId;
    }

    public void setChannelId(UUID channelId) {
        this.channelId = channelId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        UserBlockedChannelId that = (UserBlockedChannelId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(channelId, that.channelId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, channelId);
    }
}