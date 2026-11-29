package com.youtubeclone.web.dto;

public record LikeStateResponse(
        boolean liked,
        long likeCount
) {
}