package com.youtubeclone.domain.channel;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class SubscriptionId implements Serializable {

    private UUID subscriberId;
    private UUID channelId;

    public SubscriptionId() {
    }

    public SubscriptionId(UUID subscriberId, UUID channelId) {
        this.subscriberId = subscriberId;
        this.channelId = channelId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SubscriptionId that)) {
            return false;
        }
        return Objects.equals(subscriberId, that.subscriberId) && Objects.equals(channelId, that.channelId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subscriberId, channelId);
    }
}