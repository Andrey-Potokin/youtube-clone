package com.youtubeclone.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youtubeclone.support.PostgresIntegrationTest;
import com.youtubeclone.storage.ObjectStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VideoControllerIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ObjectStorageService objectStorageService;

    @BeforeEach
    void stubStorage() {
        when(objectStorageService.presignedPutUrl(anyString(), anyString())).thenReturn("https://minio.example/upload");
        when(objectStorageService.presignedGetUrl(anyString())).thenReturn("https://minio.example/get");
        when(objectStorageService.headObject(anyString()))
                .thenReturn(HeadObjectResponse.builder().contentLength(1024L).build());
    }

    @Test
    void uploadInitiateAndComplete() throws Exception {
        String token = registerAndGetToken();

        String body = objectMapper.writeValueAsString(Map.of(
                "title", "Demo",
                "description", "Test video",
                "visibility", "PUBLIC",
                "contentType", "video/mp4",
                "sizeBytes", 1024
        ));

        MvcResult initiate = mockMvc.perform(post("/api/v1/videos/uploads")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.videoId").isNotEmpty())
                .andExpect(jsonPath("$.uploadUrl").value("https://minio.example/upload"))
                .andReturn();

        UUID videoId = UUID.fromString(
                objectMapper.readTree(initiate.getResponse().getContentAsString()).get("videoId").asText()
        );

        mockMvc.perform(post("/api/v1/videos/" + videoId + "/upload/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.title").value("Demo"));
    }

    @Test
    void publicFeedInitiallyEmpty() throws Exception {
        mockMvc.perform(get("/api/v1/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    private String registerAndGetToken() throws Exception {
        String email = "video" + System.nanoTime() + "@example.com";
        String registerJson = objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", "password123",
                "displayName", "Uploader"
        ));
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}