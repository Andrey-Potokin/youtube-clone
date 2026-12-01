package com.youtubeclone.web.dto;

public record LikeStateResponse(
        boolean liked,
        boolean disliked,
        long likeCount
) {
}