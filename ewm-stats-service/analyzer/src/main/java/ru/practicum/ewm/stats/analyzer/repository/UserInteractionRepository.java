package ru.practicum.ewm.stats.analyzer.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.practicum.ewm.stats.analyzer.dto.EventWeightSum;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserInteractionRepository extends JpaRepository<UserInteraction, Long> {

    Optional<UserInteraction> findByUserIdAndEventId(long userId, long eventId);

    List<UserInteraction> findByUserId(long userId);

    List<UserInteraction> findByUserIdOrderByLastInteractionAtDesc(long userId, Pageable pageable);

    @Query("""
            SELECT new ru.practicum.ewm.stats.analyzer.dto.EventWeightSum(
                i.eventId, SUM(i.weight))
            FROM UserInteraction i
            WHERE i.eventId IN :eventIds
            GROUP BY i.eventId
            """)
    List<EventWeightSum> sumWeightsByEventIds(@Param("eventIds") Collection<Long> eventIds);
}
