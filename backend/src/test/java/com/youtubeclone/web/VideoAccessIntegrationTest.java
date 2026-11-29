package com.youtubeclone.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VideoAccessIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private ChannelRepository channelRepository;

    @Test
    void privateVideoVisibleToOwnerAndAclGrantee() throws Exception {
        AuthSession owner = register("owner");
        AuthSession guest = register("guest");

        UUID privateVideoId = savePrivateReadyVideo(owner.userId());

        mockMvc.perform(get("/api/v1/videos/" + privateVideoId))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/videos/" + privateVideoId)
                        .header("Authorization", "Bearer " + guest.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/videos/" + privateVideoId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.owner").value(true));

        mockMvc.perform(post("/api/v1/videos/" + privateVideoId + "/access")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", guest.email()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(guest.email()));

        mockMvc.perform(get("/api/v1/videos/" + privateVideoId)
                        .header("Authorization", "Bearer " + guest.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner").value(false));

        mockMvc.perform(get("/api/v1/me/videos/shared")
                        .header("Authorization", "Bearer " + guest.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(privateVideoId.toString()));
    }

    @Test
    void ownerChannelListsPrivateVideo() throws Exception {
        AuthSession owner = register("channel-owner");
        UUID videoId = savePrivateReadyVideo(owner.userId());
        ChannelEntity channel = channelRepository.findByUserId(owner.userId()).orElseThrow();

        mockMvc.perform(get("/api/v1/channels/" + channel.getSlug() + "/videos")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(videoId.toString()))
                .andExpect(jsonPath("$.items[0].visibility").value("PRIVATE"));

        mockMvc.perform(get("/api/v1/channels/" + channel.getSlug() + "/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void unlistedVideoReadableWithoutAuth() throws Exception {
        AuthSession owner = register("unlisted");
        UUID videoId = saveReadyVideo(owner.userId(), "UNLISTED");

        mockMvc.perform(get("/api/v1/videos/" + videoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("UNLISTED"));
    }

    private UUID savePrivateReadyVideo(UUID userId) {
        return saveReadyVideo(userId, "PRIVATE");
    }

    private UUID saveReadyVideo(UUID userId, String visibility) {
        ChannelEntity channel = channelRepository.findByUserId(userId).orElseThrow();
        VideoEntity video = new VideoEntity();
        video.setChannelId(channel.getId());
        video.setTitle("Access test");
        video.setStatus("READY");
        video.setVisibility(visibility);
        video.setObjectKey("videos/access-test/source.mp4");
        video.setPublishedAt(Instant.now());
        videoRepository.save(video);
        return video.getId();
    }

    private AuthSession register(String prefix) throws Exception {
        String email = prefix + System.nanoTime() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "password123",
                                "displayName", prefix
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(reg.getResponse().getContentAsString());
        return new AuthSession(
                json.get("accessToken").asText(),
                UUID.fromString(json.get("userId").asText()),
                email
        );
    }

    private record AuthSession(String token, UUID userId, String email) {
    }
}