package com.example.eventapi.event;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/events")
public class EventController {

    private final EventService service;

    public EventController(EventService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<EventCreatedResponse> create(@RequestBody JsonNode body) {
        Event saved = service.create(body);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new EventCreatedResponse(saved.getId().toString(), "accepted"));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('USER')")
    public EventResponse get(@PathVariable UUID id) {
        return EventResponse.from(service.get(id));
    }

    @GetMapping
    @PreAuthorize("hasRole('USER')")
    public PageResponse<EventResponse> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return PageResponse.of(service.search(type, from, to, page, size), EventResponse::from);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    public record EventCreatedResponse(String id, String status) {}
}
