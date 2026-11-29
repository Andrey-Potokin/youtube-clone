package com.youtubeclone.repository;

import com.youtubeclone.domain.playlist.PlaylistItemEntity;
import com.youtubeclone.domain.playlist.PlaylistItemId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlaylistItemRepository extends JpaRepository<PlaylistItemEntity, PlaylistItemId> {

    @Query("""
            SELECT i FROM PlaylistItemEntity i
            WHERE i.id.playlistId = :playlistId
            ORDER BY i.position ASC
            """)
    List<PlaylistItemEntity> findByPlaylistIdOrderByPosition(@Param("playlistId") UUID playlistId);

    @Query("SELECT COALESCE(MAX(i.position), 0) FROM PlaylistItemEntity i WHERE i.id.playlistId = :playlistId")
    int findMaxPosition(@Param("playlistId") UUID playlistId);

    boolean existsByIdPlaylistIdAndIdVideoId(UUID playlistId, UUID videoId);

    Optional<PlaylistItemEntity> findByIdPlaylistIdAndIdVideoId(UUID playlistId, UUID videoId);

    long countByIdPlaylistId(UUID playlistId);
}