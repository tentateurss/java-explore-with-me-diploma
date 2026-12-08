package ru.practicum.ewm.stats.analyzer.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EventSimilarityRepository extends JpaRepository<EventSimilarity, Long> {

    Optional<EventSimilarity> findByEventAAndEventB(long eventA, long eventB);

    List<EventSimilarity> findByEventAInOrEventBIn(Collection<Long> eventA, Collection<Long> eventB);

    @Query("""
            SELECT s
            FROM EventSimilarity s
            WHERE s.score > 0 AND ((s.eventA = :eventId AND NOT EXISTS (
                SELECT i.id FROM UserInteraction i
                WHERE i.userId = :userId AND i.eventId = s.eventB
            ))
            OR (s.eventB = :eventId AND NOT EXISTS (
                SELECT i.id FROM UserInteraction i
                WHERE i.userId = :userId AND i.eventId = s.eventA
            )))
            ORDER BY s.score DESC,
                CASE WHEN s.eventA = :eventId THEN s.eventB ELSE s.eventA END ASC
            """)
    List<EventSimilarity> findSimilarForUser(@Param("eventId") long eventId, @Param("userId") long userId,
            Pageable pageable);
}
