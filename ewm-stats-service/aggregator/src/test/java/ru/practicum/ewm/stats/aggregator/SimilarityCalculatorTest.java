package ru.practicum.ewm.stats.aggregator;

import org.junit.jupiter.api.Test;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimilarityCalculatorTest {

    private final SimilarityCalculator calculator = new SimilarityCalculator();
    private final Instant timestamp = Instant.parse("2026-12-08T09:00:00Z");

    @Test
    void calculatesSimilarityUsingMinimumWeights() {
        assertTrue(calculator.update(action(1, 10, ActionTypeAvro.VIEW)).isEmpty());

        List<EventSimilarityAvro> result = calculator.update(action(1, 20, ActionTypeAvro.REGISTER));

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).getEventA());
        assertEquals(20L, result.get(0).getEventB());

        assertEquals(
                0.4 / Math.sqrt(0.4 * 0.8),
                result.get(0).getScore(),
                0.000001
        );

        assertEquals(timestamp, result.get(0).getTimestamp());
    }

    @Test
    void ignoresActionsThatDoNotIncreaseMaximumWeight() {
        calculator.update(action(1, 10, ActionTypeAvro.VIEW));
        calculator.update(action(1, 20, ActionTypeAvro.REGISTER));

        assertTrue(calculator.update(action(1, 20, ActionTypeAvro.VIEW)).isEmpty());

        List<EventSimilarityAvro> result = calculator.update(action(1, 10, ActionTypeAvro.LIKE));

        assertEquals(1, result.size());

        assertEquals(
                0.8 / Math.sqrt(1.0 * 0.8),
                result.get(0).getScore(),
                0.000001
        );
    }

    @Test
    void updatesDenominatorAndOrdersEventIds() {
        calculator.update(action(1, 70, ActionTypeAvro.VIEW));

        assertTrue(calculator.update(action(2, 20, ActionTypeAvro.LIKE)).isEmpty());

        List<EventSimilarityAvro> shared = calculator.update(action(2, 70, ActionTypeAvro.VIEW));

        assertEquals(1, shared.size());
        assertEquals(20L, shared.get(0).getEventA());
        assertEquals(70L, shared.get(0).getEventB());

        assertEquals(
                0.4 / Math.sqrt(0.8 * 1.0),
                shared.get(0).getScore(),
                0.000001
        );

        assertTrue(calculator.update(action(3, 70, ActionTypeAvro.REGISTER)).isEmpty());

        List<EventSimilarityAvro> changed = calculator.update(action(3, 20, ActionTypeAvro.VIEW));

        assertEquals(1, changed.size());
        assertEquals(20L, changed.get(0).getEventA());
        assertEquals(70L, changed.get(0).getEventB());
        assertEquals(0.8 / Math.sqrt(1.4 * 1.6), changed.get(0).getScore(), 0.000001);
    }

    @Test
    void skipsUnrelatedEventPairs() {
        assertTrue(calculator.update(action(1, 10, ActionTypeAvro.VIEW)).isEmpty());
        assertTrue(calculator.update(action(2, 20, ActionTypeAvro.VIEW)).isEmpty());
        assertTrue(calculator.update(action(3, 30, ActionTypeAvro.REGISTER)).isEmpty());

        List<EventSimilarityAvro> result = calculator.update(action(1, 30, ActionTypeAvro.VIEW));

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).getEventA());
        assertEquals(30L, result.get(0).getEventB());
    }
    @Test
    void updatesOnlyEventsSharedByCurrentUser() {
        calculator.update(action(4, 5, ActionTypeAvro.REGISTER));
        calculator.update(action(4, 3, ActionTypeAvro.REGISTER));
        calculator.update(action(2, 2, ActionTypeAvro.REGISTER));

        List<EventSimilarityAvro> result = calculator.update(action(2, 3, ActionTypeAvro.REGISTER));

        assertEquals(1, result.size());
        assertEquals(2L, result.get(0).getEventA());
        assertEquals(3L, result.get(0).getEventB());
        assertEquals(0.8 / Math.sqrt(0.8 * 1.6), result.get(0).getScore(), 0.000001);
    }
    private UserActionAvro action(long userId, long eventId, ActionTypeAvro type) {
        return UserActionAvro.newBuilder()
                .setUserId(userId)
                .setEventId(eventId)
                .setActionType(type)
                .setTimestamp(timestamp)
                .build();
    }
}
