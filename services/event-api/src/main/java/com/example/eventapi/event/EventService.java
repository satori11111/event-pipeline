package com.example.eventapi.event;

import com.example.eventapi.error.BadRequestException;
import com.example.eventapi.error.NotFoundException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);
    private static final String INITIAL_STATUS = "RECEIVED";

    private final EventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final EventsProperties properties;

    public EventService(EventRepository repository,
                        KafkaTemplate<String, String> kafkaTemplate,
                        ObjectMapper objectMapper,
                        EventsProperties properties) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    // Save runs in its own short tx; Kafka publish stays outside so a slow broker doesn't pin a JDBC connection.
    @CacheEvict(cacheNames = "stats:summary", allEntries = true)
    public Event create(JsonNode payload) {
        if (payload == null || !payload.isObject()) {
            throw new BadRequestException("Request body must be a JSON object");
        }

        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setPayload(payload);
        event.setStatus(INITIAL_STATUS);
        event.setCreatedAt(Instant.now());
        repository.save(event);

        publishToKafka(event.getId(), payload);
        return event;
    }

    @Transactional(readOnly = true)
    public Event get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Event " + id + " not found"));
    }

    @Transactional(readOnly = true)
    public Page<Event> search(String type, Instant from, Instant to, Integer page, Integer size) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BadRequestException("'from' must be strictly before 'to'");
        }
        int p = page == null ? 0 : page;
        int s = size == null ? properties.getDefaultPageSize() : size;
        if (p < 0) {
            throw new BadRequestException("'page' must be >= 0");
        }
        if (s < 1) {
            throw new BadRequestException("'size' must be >= 1");
        }
        if (s > properties.getMaxPageSize()) {
            throw new BadRequestException("'size' must be <= " + properties.getMaxPageSize());
        }
        var pageable = PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "createdAt"));
        Specification<Event> spec = Specification.where(EventSpecifications.typeEquals(type))
                .and(EventSpecifications.createdAtGte(from))
                .and(EventSpecifications.createdAtLt(to));
        return repository.findAll(spec, pageable);
    }

    @CacheEvict(cacheNames = "stats:summary", allEntries = true)
    public void delete(UUID id) {
        if (!repository.existsById(id)) {
            throw new NotFoundException("Event " + id + " not found");
        }
        repository.deleteById(id);
    }

    private void publishToKafka(UUID id, JsonNode payload) {
        try {
            ObjectNode message = objectMapper.createObjectNode();
            message.put("id", id.toString());
            message.set("payload", payload);
            kafkaTemplate.send(properties.getTopic(), id.toString(), objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize event {} for Kafka", id, e);
            throw new IllegalStateException("Failed to publish event " + id, e);
        }
    }
}
