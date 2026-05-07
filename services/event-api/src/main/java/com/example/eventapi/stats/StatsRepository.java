package com.example.eventapi.stats;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Stats projection on events; aggregation runs on the DB and uses the (created_at) and (type, created_at) indexes. */
public interface StatsRepository extends Repository<com.example.eventapi.event.Event, UUID> {

    @Query(value = "SELECT COUNT(*) FROM events", nativeQuery = true)
    long totalCount();

    @Query(value = """
            SELECT type, COUNT(*) AS cnt
              FROM events
             WHERE type IS NOT NULL
             GROUP BY type
             ORDER BY cnt DESC
            """, nativeQuery = true)
    List<TypeCountRow> countByType();

    @Query(value = "SELECT COUNT(*) FROM events WHERE created_at >= :since", nativeQuery = true)
    long countSince(@Param("since") Instant since);

    @Query(value = """
            SELECT type, COUNT(*) AS cnt
              FROM events
             WHERE type IS NOT NULL
               AND created_at >= :since
             GROUP BY type
             ORDER BY cnt DESC
             LIMIT :limit
            """, nativeQuery = true)
    List<TypeCountRow> topTypesSince(@Param("since") Instant since, @Param("limit") int limit);

    interface TypeCountRow {
        String getType();
        long getCnt();
    }
}
