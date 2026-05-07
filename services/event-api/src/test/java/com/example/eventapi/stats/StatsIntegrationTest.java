package com.example.eventapi.stats;

import com.example.eventapi.IntegrationTestBase;
import com.example.eventapi.event.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StatsIntegrationTest extends IntegrationTestBase {

    @Autowired private EventRepository repository;

    private String userToken;

    @BeforeEach
    void setUp() throws Exception {
        repository.deleteAll();
        userToken = login("user", "user");
    }

    @Test
    void summary_aggregates_by_type_and_24h_window() throws Exception {
        for (int i = 0; i < 3; i++) postEvent("{\"type\":\"click\"}");
        for (int i = 0; i < 2; i++) postEvent("{\"type\":\"view\"}");
        postEvent("{\"type\":\"login\"}");

        mockMvc.perform(get("/stats/summary").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(6))
                .andExpect(jsonPath("$.countByType.click").value(3))
                .andExpect(jsonPath("$.countByType.view").value(2))
                .andExpect(jsonPath("$.countByType.login").value(1))
                .andExpect(jsonPath("$.last24hCount").value(6))
                .andExpect(jsonPath("$.topTypes7d.length()").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.topTypes7d[0].type").value("click"))
                .andExpect(jsonPath("$.topTypes7d[0].count").value(3));
    }

    @Test
    void summary_on_empty_db_returns_zeros() throws Exception {
        mockMvc.perform(get("/stats/summary").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(0))
                .andExpect(jsonPath("$.last24hCount").value(0))
                .andExpect(jsonPath("$.topTypes7d.length()").value(0));
    }

    @Test
    void summary_ignores_events_with_no_type() throws Exception {
        postEvent("{\"foo\":\"bar\"}");      // no type — excluded from byType / topTypes
        postEvent("{\"type\":\"click\"}");
        mockMvc.perform(get("/stats/summary").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(2))
                .andExpect(jsonPath("$.countByType.click").value(1))
                .andExpect(jsonPath("$.countByType.length()").value(1));
    }

    @Test
    void summary_requires_authentication() throws Exception {
        mockMvc.perform(get("/stats/summary"))
                .andExpect(status().isUnauthorized());
    }

    private void postEvent(String json) throws Exception {
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isAccepted());
    }
}
