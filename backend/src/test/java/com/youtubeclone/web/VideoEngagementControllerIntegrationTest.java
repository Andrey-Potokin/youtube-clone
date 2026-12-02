package com.youtubeclone.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.video.VideoEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.VideoRepository;
import com.youtubeclone.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VideoEngagementControllerIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoRepository videoRepository;

    @Autowired
    private ChannelRepository channelRepository;

    private UUID readyVideoId;

    @BeforeEach
    void seedReadyVideo() throws Exception {
        String email = "engage" + System.nanoTime() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "password123",
                                "displayName", "Engage"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        UUID userId = UUID.fromString(objectMapper.readTree(reg.getResponse().getContentAsString()).get("userId").asText());
        ChannelEntity channel = channelRepository.findByUserId(userId).orElseThrow();

        VideoEntity video = new VideoEntity();
        video.setChannelId(channel.getId());
        video.setTitle("Ready clip");
        video.setStatus("READY");
        video.setVisibility("PUBLIC");
        video.setObjectKey("videos/test/source.mp4");
        video.setPublishedAt(Instant.now());
        videoRepository.save(video);
        readyVideoId = video.getId();
    }

    @Test
    void likeAndCommentRequireAuth() throws Exception {
        mockMvc.perform(put("/api/v1/videos/" + readyVideoId + "/like"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/videos/" + readyVideoId + "/like"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(false));

        mockMvc.perform(get("/api/v1/videos/" + readyVideoId + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void hideAndRestoreVideoInFeed() throws Exception {
        String token = registerToken();
        mockMvc.perform(post("/api/v1/videos/" + readyVideoId + "/not-interested")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/videos")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + readyVideoId + "')]").isEmpty());

        mockMvc.perform(delete("/api/v1/videos/" + readyVideoId + "/not-interested")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/videos")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + readyVideoId + "')]").isNotEmpty());
    }

    @Test
    void authenticatedLikeAndComment() throws Exception {
        String token = registerToken();
        mockMvc.perform(put("/api/v1/videos/" + readyVideoId + "/like")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likeCount").value(1));

        mockMvc.perform(post("/api/v1/videos/" + readyVideoId + "/comments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"Nice video\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Nice video"));

        mockMvc.perform(get("/api/v1/videos/" + readyVideoId + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    private String registerToken() throws Exception {
        String email = "like" + System.nanoTime() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "password123",
                                "displayName", "Liker"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(reg.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}