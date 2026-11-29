package com.youtubeclone.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youtubeclone.domain.user.RoleEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.repository.RoleRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminControllerIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Test
    void onlyAdminCanAssignRoles() throws Exception {
        ElevatedAdmin admin = elevateToAdmin();
        TargetUser target = registerUser("target");

        mockMvc.perform(put("/api/v1/admin/users/" + target.userId() + "/roles")
                        .header("Authorization", "Bearer " + target.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"USER\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/admin/users/" + target.userId() + "/roles")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"USER\",\"MODERATOR\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasItem("MODERATOR")));

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("email", target.email())
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(target.email()))
                .andExpect(jsonPath("$.roles", hasItem("MODERATOR")));
    }

    @Test
    void adminCannotRemoveOwnAdminRole() throws Exception {
        ElevatedAdmin admin = elevateToAdmin();

        mockMvc.perform(put("/api/v1/admin/users/" + admin.userId() + "/roles")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"USER\"]}"))
                .andExpect(status().isBadRequest());
    }

    private ElevatedAdmin elevateToAdmin() throws Exception {
        TargetUser registered = registerUser("admin");
        UserEntity user = userRepository.findById(registered.userId()).orElseThrow();
        RoleEntity adminRole = roleRepository.findByName("ADMIN").orElseThrow();
        RoleEntity userRole = roleRepository.findByName("USER").orElseThrow();
        user.setRoles(Set.of(adminRole, userRole));
        userRepository.save(user);
        String token = loginToken(registered.email());
        return new ElevatedAdmin(token, registered.userId(), registered.email());
    }

    private TargetUser registerUser(String prefix) throws Exception {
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
        return new TargetUser(
                json.get("accessToken").asText(),
                UUID.fromString(json.get("userId").asText()),
                email
        );
    }

    private String loginToken(String email) throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private record TargetUser(String token, UUID userId, String email) {
    }

    private record ElevatedAdmin(String token, UUID userId, String email) {
    }
}