package com.youtubeclone.repository;

import com.youtubeclone.domain.channel.SubscriptionEntity;
import com.youtubeclone.domain.channel.SubscriptionId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<SubscriptionEntity, SubscriptionId> {

    boolean existsBySubscriberIdAndChannelId(UUID subscriberId, UUID channelId);

    void deleteBySubscriberIdAndChannelId(UUID subscriberId, UUID channelId);

    long countByChannelId(UUID channelId);

    List<SubscriptionEntity> findBySubscriberIdOrderByCreatedAtDesc(UUID subscriberId);
}