package com.youtubeclone.repository;

import com.youtubeclone.domain.comment.CommentReactionEntity;
import com.youtubeclone.domain.comment.CommentReactionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CommentReactionRepository extends JpaRepository<CommentReactionEntity, CommentReactionId> {

    Optional<CommentReactionEntity> findByUserIdAndCommentId(UUID userId, UUID commentId);

    void deleteByUserIdAndCommentId(UUID userId, UUID commentId);

    @Query("""
            SELECT r FROM CommentReactionEntity r
            WHERE r.userId = :userId AND r.commentId IN :commentIds
            """)
    List<CommentReactionEntity> findByUserIdAndCommentIdIn(
            @Param("userId") UUID userId,
            @Param("commentIds") Collection<UUID> commentIds
    );
}