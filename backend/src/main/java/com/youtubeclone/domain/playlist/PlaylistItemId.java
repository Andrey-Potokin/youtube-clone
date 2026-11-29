package com.youtubeclone.domain.playlist;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class PlaylistItemId implements Serializable {

    @Column(name = "playlist_id")
    private UUID playlistId;

    @Column(name = "video_id")
    private UUID videoId;

    public PlaylistItemId() {
    }

    public PlaylistItemId(UUID playlistId, UUID videoId) {
        this.playlistId = playlistId;
        this.videoId = videoId;
    }

    public UUID getPlaylistId() {
        return playlistId;
    }

    public void setPlaylistId(UUID playlistId) {
        this.playlistId = playlistId;
    }

    public UUID getVideoId() {
        return videoId;
    }

    public void setVideoId(UUID videoId) {
        this.videoId = videoId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        PlaylistItemId that = (PlaylistItemId) o;
        return Objects.equals(playlistId, that.playlistId) && Objects.equals(videoId, that.videoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(playlistId, videoId);
    }
}