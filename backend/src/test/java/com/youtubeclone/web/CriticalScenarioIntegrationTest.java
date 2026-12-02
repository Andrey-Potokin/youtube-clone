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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CriticalScenarioIntegrationTest extends PostgresIntegrationTest {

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
    void registerUploadReadyFeedPlaybackLikeComment() throws Exception {
        String uploaderToken = registerToken("uploader");
        UUID videoId = initiateAndCompleteUpload(uploaderToken, "Demo critical", "Public clip");

        videoService.markReadyFromWorker(videoId, "thumbnails/test.jpg");

        mockMvc.perform(get("/api/v1/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title == 'Demo critical')]").isNotEmpty());

        mockMvc.perform(get("/api/v1/videos/" + videoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/v1/videos/" + videoId + "/playback"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playbackUrl").value("https://minio.example/playback"));

        String viewerToken = registerToken("viewer");
        mockMvc.perform(put("/api/v1/videos/" + videoId + "/like")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liked").value(true))
                .andExpect(jsonPath("$.likeCount").value(1));

        mockMvc.perform(post("/api/v1/videos/" + videoId + "/comments")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"Сквозной комментарий\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Сквозной комментарий"));

        mockMvc.perform(get("/api/v1/videos/" + videoId + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void searchFindsReadyVideoByUniqueTitle() throws Exception {
        String token = registerToken("search");
        String uniqueTitle = "ZonkyFtsMarker" + System.nanoTime();
        UUID videoId = initiateAndCompleteUpload(token, uniqueTitle, "FTS probe");
        videoService.markReadyFromWorker(videoId, "thumbnails/search.jpg");

        mockMvc.perform(get("/api/v1/videos/search").param("q", uniqueTitle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value(uniqueTitle));
    }

    @Test
    void moderatorHidesVideoAfterReport() throws Exception {
        String uploaderToken = registerToken("owner");
        UUID videoId = initiateAndCompleteUpload(uploaderToken, "Report me", "To be hidden");
        videoService.markReadyFromWorker(videoId, "thumbnails/hide.jpg");

        String reporterToken = registerToken("reporter");
        MvcResult reportResult = mockMvc.perform(post("/api/v1/videos/" + videoId + "/reports")
                        .header("Authorization", "Bearer " + reporterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID reportId = UUID.fromString(
                objectMapper.readTree(reportResult.getResponse().getContentAsString()).get("id").asText()
        );

        String modToken = registerModeratorToken("mod");
        mockMvc.perform(patch("/api/v1/moderation/reports/" + reportId)
                        .header("Authorization", "Bearer " + modToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"HIDE_VIDEO\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + videoId + "')]").isEmpty());

        mockMvc.perform(get("/api/v1/videos/" + videoId))
                .andExpect(status().isForbidden());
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