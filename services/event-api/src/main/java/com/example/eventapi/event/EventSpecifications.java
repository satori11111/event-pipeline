package com.example.eventapi.event;

import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;

/** Returns null when the arg is null; dropping the predicate avoids Postgres "could not determine data type of parameter". */
final class EventSpecifications {

    private EventSpecifications() {}

    static Specification<Event> typeEquals(String type) {
        if (type == null) return null;
        return (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    static Specification<Event> createdAtGte(Instant from) {
        if (from == null) return null;
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from);
    }

    static Specification<Event> createdAtLt(Instant to) {
        if (to == null) return null;
        return (root, query, cb) -> cb.lessThan(root.get("createdAt"), to);
    }
}
