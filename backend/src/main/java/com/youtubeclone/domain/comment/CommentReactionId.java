package com.youtubeclone.domain.comment;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class CommentReactionId implements Serializable {

    private UUID userId;
    private UUID commentId;

    public CommentReactionId() {
    }

    public CommentReactionId(UUID userId, UUID commentId) {
        this.userId = userId;
        this.commentId = commentId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        CommentReactionId that = (CommentReactionId) o;
        return Objects.equals(userId, that.userId) && Objects.equals(commentId, that.commentId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, commentId);
    }
}