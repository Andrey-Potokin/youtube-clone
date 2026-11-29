package com.youtubeclone.web.dto;

public record SubscriptionStateResponse(
        boolean subscribed,
        long subscriberCount
) {
}