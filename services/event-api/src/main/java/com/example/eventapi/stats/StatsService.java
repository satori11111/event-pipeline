package com.example.eventapi.stats;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class StatsService {

    private static final int TOP_TYPES_LIMIT = 5;
    private static final Duration LAST_DAY = Duration.ofHours(24);
    private static final Duration LAST_WEEK = Duration.ofDays(7);

    private final StatsRepository repository;

    public StatsService(StatsRepository repository) {
        this.repository = repository;
    }

    // Cached for the Caffeine TTL; invalidated on event create/delete via @CacheEvict.
    @Cacheable(cacheNames = "stats:summary")
    @Transactional(readOnly = true)
    public StatsResponse summary() {
        Instant now = Instant.now();
        long total = repository.totalCount();

        Map<String, Long> byType = new LinkedHashMap<>();
        for (StatsRepository.TypeCountRow row : repository.countByType()) {
            byType.put(row.getType(), row.getCnt());
        }

        long last24h = repository.countSince(now.minus(LAST_DAY));

        List<StatsResponse.TypeCount> top = repository
                .topTypesSince(now.minus(LAST_WEEK), TOP_TYPES_LIMIT)
                .stream()
                .map(r -> new StatsResponse.TypeCount(r.getType(), r.getCnt()))
                .toList();

        return new StatsResponse(total, byType, last24h, top);
    }
}
