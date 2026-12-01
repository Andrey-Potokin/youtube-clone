package com.youtubeclone.repository;

import com.youtubeclone.domain.video.VideoEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VideoRepository extends JpaRepository<VideoEntity, UUID> {

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.status = 'READY'
              AND v.visibility = 'PUBLIC'
              AND v.deletedAt IS NULL
              AND (:userId IS NULL OR NOT EXISTS (
                  SELECT 1 FROM UserHiddenVideoEntity hv
                  WHERE hv.userId = :userId AND hv.videoId = v.id))
              AND (:userId IS NULL OR NOT EXISTS (
                  SELECT 1 FROM UserBlockedChannelEntity bc
                  WHERE bc.userId = :userId AND bc.channelId = v.channelId))
            ORDER BY v.publishedAt DESC
            """)
    Page<VideoEntity> findPublicFeed(@Param("userId") UUID userId, Pageable pageable);

    @Query(
            value = """
                    SELECT v.* FROM videos v
                    WHERE v.status = 'READY'
                      AND v.visibility = 'PUBLIC'
                      AND v.deleted_at IS NULL
                      AND to_tsvector('russian', v.title || ' ' || coalesce(v.description, ''))
                          @@ plainto_tsquery('russian', :query)
                      AND (:userId IS NULL OR NOT EXISTS (
                          SELECT 1 FROM user_hidden_videos hv
                          WHERE hv.user_id = :userId AND hv.video_id = v.id))
                      AND (:userId IS NULL OR NOT EXISTS (
                          SELECT 1 FROM user_blocked_channels bc
                          WHERE bc.user_id = :userId AND bc.channel_id = v.channel_id))
                    ORDER BY v.published_at DESC
                    """,
            countQuery = """
                    SELECT count(*) FROM videos v
                    WHERE v.status = 'READY'
                      AND v.visibility = 'PUBLIC'
                      AND v.deleted_at IS NULL
                      AND to_tsvector('russian', v.title || ' ' || coalesce(v.description, ''))
                          @@ plainto_tsquery('russian', :query)
                      AND (:userId IS NULL OR NOT EXISTS (
                          SELECT 1 FROM user_hidden_videos hv
                          WHERE hv.user_id = :userId AND hv.video_id = v.id))
                      AND (:userId IS NULL OR NOT EXISTS (
                          SELECT 1 FROM user_blocked_channels bc
                          WHERE bc.user_id = :userId AND bc.channel_id = v.channel_id))
                    """,
            nativeQuery = true
    )
    Page<VideoEntity> searchPublic(
            @Param("query") String query,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.channelId = :channelId
              AND v.status = 'READY'
              AND v.visibility = 'PUBLIC'
              AND v.deletedAt IS NULL
              AND (:userId IS NULL OR NOT EXISTS (
                  SELECT 1 FROM UserHiddenVideoEntity hv
                  WHERE hv.userId = :userId AND hv.videoId = v.id))
              AND (:userId IS NULL OR NOT EXISTS (
                  SELECT 1 FROM UserBlockedChannelEntity bc
                  WHERE bc.userId = :userId AND bc.channelId = v.channelId))
            ORDER BY v.publishedAt DESC
            """)
    Page<VideoEntity> findPublicChannelVideos(
            @Param("channelId") UUID channelId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.channelId = :channelId
              AND v.status IN ('READY', 'PROCESSING', 'PENDING_MODERATION', 'UPLOADING', 'FAILED', 'REJECTED')
              AND v.deletedAt IS NULL
            ORDER BY COALESCE(v.publishedAt, v.createdAt) DESC
            """)
    Page<VideoEntity> findOwnerChannelVideos(@Param("channelId") UUID channelId, Pageable pageable);

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.status = :status
              AND v.deletedAt IS NULL
            ORDER BY v.createdAt DESC
            """)
    Page<VideoEntity> findModerationQueue(@Param("status") String status, Pageable pageable);

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.status = 'READY'
              AND v.visibility = 'PRIVATE'
              AND v.deletedAt IS NULL
              AND EXISTS (
                  SELECT 1 FROM VideoAclEntity a
                  WHERE a.videoId = v.id AND a.userId = :userId
              )
            ORDER BY v.publishedAt DESC
            """)
    Page<VideoEntity> findSharedWithUser(@Param("userId") UUID userId, Pageable pageable);

    @Query("""
            SELECT v FROM VideoEntity v
            WHERE v.id = :id AND v.deletedAt IS NULL
            """)
    Optional<VideoEntity> findActiveById(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE VideoEntity v SET v.viewCount = v.viewCount + 1 WHERE v.id = :id")
    int incrementViewCount(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE VideoEntity v SET v.likeCount = v.likeCount + 1 WHERE v.id = :id")
    int incrementLikeCount(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE VideoEntity v
            SET v.likeCount = CASE WHEN v.likeCount > 0 THEN v.likeCount - 1 ELSE 0 END
            WHERE v.id = :id
            """)
    int decrementLikeCount(@Param("id") UUID id);
}