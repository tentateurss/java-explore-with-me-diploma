package ru.practicum.ewm.stats.analyzer.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "event_similarities", uniqueConstraints = @UniqueConstraint(columnNames = {"event_a", "event_b"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventSimilarity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_a", nullable = false)
    private long eventA;

    @Column(name = "event_b", nullable = false)
    private long eventB;

    @Setter
    @Column(nullable = false)
    private double score;

    @Setter
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public EventSimilarity(long eventA, long eventB, double score, Instant updatedAt) {
        this.eventA = eventA;
        this.eventB = eventB;
        this.score = score;
        this.updatedAt = updatedAt;
    }
}
