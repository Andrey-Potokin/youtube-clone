package com.youtubeclone.web.dto;

public record CommentReactionStateResponse(
        boolean liked,
        boolean disliked,
        long likeCount
) {
}