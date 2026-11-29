package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.PlaylistService;
import com.youtubeclone.web.dto.AddPlaylistItemRequest;
import com.youtubeclone.web.dto.CreatePlaylistRequest;
import com.youtubeclone.web.dto.PlaylistDetailResponse;
import com.youtubeclone.web.dto.PlaylistSummaryResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PlaylistController {

    private final PlaylistService playlistService;

    public PlaylistController(PlaylistService playlistService) {
        this.playlistService = playlistService;
    }

    @GetMapping("/channels/{slug}/playlists")
    List<PlaylistSummaryResponse> listChannelPlaylists(@PathVariable String slug) {
        return playlistService.listChannelPlaylists(slug, SecurityUtils.currentUserId());
    }

    @PostMapping("/channels/{slug}/playlists")
    @ResponseStatus(HttpStatus.CREATED)
    PlaylistSummaryResponse createPlaylist(
            @PathVariable String slug,
            @Valid @RequestBody CreatePlaylistRequest request
    ) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        return playlistService.createPlaylist(userId, slug, request);
    }

    @GetMapping("/playlists/{playlistId}")
    PlaylistDetailResponse getPlaylist(@PathVariable UUID playlistId) {
        return playlistService.getPlaylist(playlistId, SecurityUtils.currentUserId());
    }

    @PostMapping("/playlists/{playlistId}/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addItem(@PathVariable UUID playlistId, @Valid @RequestBody AddPlaylistItemRequest request) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        playlistService.addVideo(userId, playlistId, request);
    }

    @DeleteMapping("/playlists/{playlistId}/items/{videoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeItem(@PathVariable UUID playlistId, @PathVariable UUID videoId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        playlistService.removeVideo(userId, playlistId, videoId);
    }

    @DeleteMapping("/playlists/{playlistId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deletePlaylist(@PathVariable UUID playlistId) {
        UUID userId = SecurityUtils.requireCurrentUserId();
        playlistService.deletePlaylist(userId, playlistId);
    }
}