package com.example.eventapi.event;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record EventResponse(
        UUID id,
        JsonNode payload,
        String status,
        Instant createdAt
) {
    public static EventResponse from(Event event) {
        return new EventResponse(event.getId(), event.getPayload(), event.getStatus(), event.getCreatedAt());
    }
}
