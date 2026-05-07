package com.example.eventapi.auth;

import com.example.eventapi.IntegrationTestBase;
import com.example.eventapi.event.EventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends IntegrationTestBase {

    @Autowired private EventRepository repository;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void login_with_valid_credentials_returns_token() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"user\",\"password\":\"user\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.expiresAt").isString());
    }

    @Test
    void login_with_wrong_password_returns_401() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"user\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void login_with_unknown_user_returns_401() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_validation_returns_400_for_blank_username() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void protected_endpoint_without_token_returns_401() throws Exception {
        mockMvc.perform(get("/events/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbled_bearer_token_returns_401() throws Exception {
        mockMvc.perform(get("/events/" + UUID.randomUUID())
                        .header("Authorization", "Bearer not-a-real-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void empty_bearer_token_returns_401() throws Exception {
        // Filter ignores `Bearer ` (no token), the request continues, then
        // the entry-point returns 401 because the endpoint requires auth.
        mockMvc.perform(get("/events/" + UUID.randomUUID())
                        .header("Authorization", "Bearer "))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void delete_with_user_role_returns_403() throws Exception {
        UUID id = createEvent("{\"type\":\"x\"}");
        String userToken = login("user", "user");

        mockMvc.perform(delete("/events/" + id)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        assertThat(repository.existsById(id)).isTrue();
    }

    @Test
    void delete_with_admin_role_succeeds() throws Exception {
        UUID id = createEvent("{\"type\":\"y\"}");
        String adminToken = login("admin", "admin");

        mockMvc.perform(delete("/events/" + id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertThat(repository.existsById(id)).isFalse();
    }

    @Test
    void delete_unknown_id_as_admin_returns_404() throws Exception {
        String adminToken = login("admin", "admin");
        mockMvc.perform(delete("/events/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    private UUID createEvent(String json) throws Exception {
        MvcResult res = mockMvc.perform(post("/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode body = objectMapper.readTree(res.getResponse().getContentAsString());
        return UUID.fromString(body.get("id").asText());
    }
}
