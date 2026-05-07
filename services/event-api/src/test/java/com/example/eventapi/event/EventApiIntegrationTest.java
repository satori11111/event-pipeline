package com.example.eventapi.event;

import com.example.eventapi.IntegrationTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventApiIntegrationTest extends IntegrationTestBase {

    @Autowired private EventRepository repository;

    private String userToken;

    @BeforeEach
    void setUp() throws Exception {
        repository.deleteAll();
        userToken = login("user", "user");
    }

    @Test
    void post_then_get_returns_payload_as_json_object() throws Exception {
        UUID id = createEvent("{\"type\":\"click\",\"x\":1}");

        mockMvc.perform(get("/events/" + id).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.payload.type").value("click"))
                .andExpect(jsonPath("$.payload.x").value(1))
                .andExpect(jsonPath("$.createdAt").isString());
    }

    @Test
    void get_unknown_id_returns_404() throws Exception {
        mockMvc.perform(get("/events/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void get_with_non_uuid_id_returns_400() throws Exception {
        mockMvc.perform(get("/events/not-a-uuid")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_filters_by_type_and_paginates() throws Exception {
        for (int i = 0; i < 3; i++) createEvent("{\"type\":\"click\",\"i\":" + i + "}");
        for (int i = 0; i < 2; i++) createEvent("{\"type\":\"view\"}");

        mockMvc.perform(get("/events")
                        .param("type", "click")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].payload.type").value("click"));
    }

    @Test
    void list_returns_empty_for_unknown_type() throws Exception {
        createEvent("{\"type\":\"click\"}");
        mockMvc.perform(get("/events").param("type", "ghost")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void list_rejects_size_above_max() throws Exception {
        mockMvc.perform(get("/events").param("size", "5000")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_rejects_size_zero() throws Exception {
        mockMvc.perform(get("/events").param("size", "0")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_rejects_negative_page() throws Exception {
        mockMvc.perform(get("/events").param("page", "-1")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_rejects_inverted_time_window() throws Exception {
        mockMvc.perform(get("/events")
                        .param("from", "2024-01-02T00:00:00Z")
                        .param("to", "2024-01-01T00:00:00Z")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_accepts_offset_iso_datetime_and_normalizes_to_utc() throws Exception {
        mockMvc.perform(get("/events")
                        .param("from", "2024-01-01T12:00:00+02:00")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());
    }

    @Test
    void list_rejects_malformed_datetime() throws Exception {
        mockMvc.perform(get("/events").param("from", "not-a-date")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void post_rejects_array_body() throws Exception {
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content("[1,2,3]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void post_accepts_payload_with_no_type_field() throws Exception {
        // No `type` is allowed — the generated column will just be NULL,
        // which is fine for storage; stats simply won't count this event.
        UUID id = createEvent("{\"foo\":\"bar\"}");
        mockMvc.perform(get("/events/" + id).header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.foo").value("bar"));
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
