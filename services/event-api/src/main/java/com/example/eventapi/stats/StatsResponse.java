package com.example.eventapi.stats;

import java.util.List;
import java.util.Map;

public record StatsResponse(
        long totalEvents,
        Map<String, Long> countByType,
        long last24hCount,
        List<TypeCount> topTypes7d
) {
    public record TypeCount(String type, long count) {}
}
