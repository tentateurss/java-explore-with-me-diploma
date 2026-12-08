package ru.practicum.ewm.stats.aggregator;

import org.springframework.stereotype.Component;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Component
public class SimilarityCalculator {

    private final Map<Long, Map<Long, Double>> weights = new TreeMap<>();

    private final Map<Long, Double> totals = new HashMap<>();

    private final Map<Long, Map<Long, Double>> minSums = new HashMap<>();

    public synchronized List<EventSimilarityAvro> update(UserActionAvro action) {
        long eventId = action.getEventId();
        long userId = action.getUserId();
        double newWeight = weightOf(action.getActionType());

        Map<Long, Double> eventWeights = weights.computeIfAbsent(eventId, ignored -> new HashMap<>());

        double oldWeight = eventWeights.getOrDefault(userId, 0.0);

        if (newWeight <= oldWeight) {
            return List.of();
        }

        eventWeights.put(userId, newWeight);
        totals.merge(eventId, newWeight - oldWeight, Double::sum);

        List<EventSimilarityAvro> result = new ArrayList<>();

        for (Map.Entry<Long, Map<Long, Double>> other : weights.entrySet()) {
            long otherId = other.getKey();

            if (otherId == eventId) {
                continue;
            }

            double otherWeight = other.getValue()
                    .getOrDefault(userId, 0.0);

            long first = Math.min(eventId, otherId);
            long second = Math.max(eventId, otherId);

            Map<Long, Double> pairSums =
                    minSums.computeIfAbsent(first, ignored -> new HashMap<>());

            double previousMinSum = pairSums.getOrDefault(second, 0.0);

            double deltaMin = Math.min(newWeight, otherWeight) - Math.min(oldWeight, otherWeight);

            double currentMinSum = previousMinSum + deltaMin;

            if (currentMinSum == 0.0) {
                continue;
            }

            pairSums.put(second, currentMinSum);

            double denominator = Math.sqrt(
                    totals.get(eventId) * totals.get(otherId)
            );

            double similarity = currentMinSum / denominator;

            result.add(EventSimilarityAvro.newBuilder()
                    .setEventA(first)
                    .setEventB(second)
                    .setScore(similarity)
                    .setTimestamp(action.getTimestamp())
                    .build());
        }

        return result;
    }

    private double weightOf(ActionTypeAvro type) {
        return switch (type) {
            case VIEW -> 0.4;
            case REGISTER -> 0.8;
            case LIKE -> 1.0;
        };
    }
}
