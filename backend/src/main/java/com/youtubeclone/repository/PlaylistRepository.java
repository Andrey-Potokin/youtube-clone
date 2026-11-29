package com.youtubeclone.repository;

import com.youtubeclone.domain.playlist.PlaylistEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PlaylistRepository extends JpaRepository<PlaylistEntity, UUID> {

    @Query("""
            SELECT p FROM PlaylistEntity p
            WHERE p.channelId = :channelId
              AND (p.visibility = 'PUBLIC' OR :includePrivate = true)
            ORDER BY p.createdAt DESC
            """)
    List<PlaylistEntity> findVisibleForChannel(
            @Param("channelId") UUID channelId,
            @Param("includePrivate") boolean includePrivate
    );
}