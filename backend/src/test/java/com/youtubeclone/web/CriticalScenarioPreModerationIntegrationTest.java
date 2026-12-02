package com.youtubeclone.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youtubeclone.domain.user.RoleEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.repository.RoleRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.service.VideoService;
import com.youtubeclone.storage.ObjectStorageService;
import com.youtubeclone.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Премодерация: отдельный Spring-контекст с {@code app.moderation.video-pre-moderation-enabled=true}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.moderation.video-pre-moderation-enabled=true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CriticalScenarioPreModerationIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VideoService videoService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @MockBean
    private ObjectStorageService objectStorageService;

    @BeforeEach
    void stubStorage() {
        when(objectStorageService.presignedPutUrl(anyString(), anyString())).thenReturn("https://minio.example/upload");
        when(objectStorageService.presignedGetUrl(anyString())).thenReturn("https://minio.example/playback");
        when(objectStorageService.headObject(anyString()))
                .thenReturn(HeadObjectResponse.builder().contentLength(1024L).build());
    }

    @Test
    void pendingModerationBlocksEngagementUntilApprove() throws Exception {
        String uploaderToken = registerToken("premod-uploader");
        UUID videoId = initiateAndCompleteUpload(uploaderToken, "Awaiting mod", "Queue item");

        videoService.markReadyFromWorker(videoId, "thumbnails/pending.jpg");

        mockMvc.perform(get("/api/v1/videos/" + videoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_MODERATION"));

        mockMvc.perform(get("/api/v1/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title == 'Awaiting mod')]").isEmpty());

        String viewerToken = registerToken("premod-viewer");
        mockMvc.perform(put("/api/v1/videos/" + videoId + "/like")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/videos/" + videoId + "/comments")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"too early\"}"))
                .andExpect(status().isConflict());

        String modToken = registerModeratorToken("premod-mod");
        mockMvc.perform(patch("/api/v1/moderation/videos/" + videoId)
                        .header("Authorization", "Bearer " + modToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"APPROVE\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/videos/" + videoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/v1/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title == 'Awaiting mod')]").isNotEmpty());

        mockMvc.perform(put("/api/v1/videos/" + videoId + "/like")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true));

        mockMvc.perform(post("/api/v1/videos/" + videoId + "/comments")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"after approve\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("after approve"));
    }

    private UUID initiateAndCompleteUpload(String token, String title, String description) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "title", title,
                "description", description,
                "visibility", "PUBLIC",
                "contentType", "video/mp4",
                "sizeBytes", 1024
        ));

        MvcResult initiate = mockMvc.perform(post("/api/v1/videos/uploads")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        UUID videoId = UUID.fromString(
                objectMapper.readTree(initiate.getResponse().getContentAsString()).get("videoId").asText()
        );

        mockMvc.perform(post("/api/v1/videos/" + videoId + "/upload/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        return videoId;
    }

    private String registerToken(String prefix) throws Exception {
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
        return json.get("accessToken").asText();
    }

    private String registerModeratorToken(String prefix) throws Exception {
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
        UUID userId = UUID.fromString(json.get("userId").asText());

        UserEntity user = userRepository.findById(userId).orElseThrow();
        RoleEntity userRole = roleRepository.findByName("USER").orElseThrow();
        RoleEntity modRole = roleRepository.findByName("MODERATOR").orElseThrow();
        user.setRoles(Set.of(userRole, modRole));
        userRepository.save(user);

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasItem("MODERATOR")))
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
    }
}