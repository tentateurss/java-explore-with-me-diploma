package ru.practicum.ewm.stats.analyzer.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.stats.analyzer.dto.EventWeightSum;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarity;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;
import ru.practicum.ewm.stats.analyzer.repository.EventSimilarityRepository;
import ru.practicum.ewm.stats.analyzer.repository.UserInteractionRepository;
import ru.practicum.ewm.stats.proto.RecommendedEventProto;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class RecommendationService {

    private static final Comparator<Map.Entry<Long, Double>> SCORE_ORDER =
            Comparator.<Map.Entry<Long, Double>>comparingDouble(Map.Entry::getValue)
                    .reversed()
                    .thenComparingLong(Map.Entry::getKey);

    private final UserInteractionRepository interactionRepository;
    private final EventSimilarityRepository similarityRepository;

    public RecommendationService(
            UserInteractionRepository interactionRepository,
            EventSimilarityRepository similarityRepository) {
        this.interactionRepository = interactionRepository;
        this.similarityRepository = similarityRepository;
    }

    public List<RecommendedEventProto> getSimilarEvents(
            long eventId, long userId, int maxResults) {

        if (maxResults <= 0) {
            return List.of();
        }

        return similarityRepository.findSimilarForUser(
                        eventId, userId, PageRequest.of(0, maxResults))
                .stream()
                .map(similarity -> RecommendedEventProto.newBuilder()
                        .setEventId(similarity.getEventA() == eventId
                                ? similarity.getEventB()
                                : similarity.getEventA())
                        .setScore(similarity.getScore())
                        .build())
                .toList();
    }

    public List<RecommendedEventProto> getInteractionsCount(
            Collection<Long> eventIds) {

        Set<Long> uniqueIds = new LinkedHashSet<>(eventIds);

        if (uniqueIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> totals = interactionRepository
                .sumWeightsByEventIds(uniqueIds)
                .stream()
                .collect(Collectors.toMap(
                        EventWeightSum::eventId,
                        EventWeightSum::totalWeight
                ));

        return uniqueIds.stream()
                .map(eventId -> RecommendedEventProto.newBuilder()
                        .setEventId(eventId)
                        .setScore(totals.getOrDefault(eventId, 0.0))
                        .build())
                .toList();
    }

    public List<RecommendedEventProto> getRecommendationsForUser(
            long userId, int maxResults) {

        if (maxResults <= 0) {
            return List.of();
        }

        List<UserInteraction> history = interactionRepository.findByUserId(userId);

        if (history.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> userWeights = history.stream()
                .collect(Collectors.toMap(
                        UserInteraction::getEventId,
                        UserInteraction::getWeight
                ));

        Set<Long> recentIds =
                interactionRepository.findByUserIdOrderByLastInteractionAtDesc(
                                userId, PageRequest.of(0, maxResults))
                        .stream()
                        .map(UserInteraction::getEventId)
                        .collect(Collectors.toSet());

        if (recentIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> candidates = new HashMap<>();

        for (EventSimilarity similarity :
                similarityRepository.findByEventAInOrEventBIn(recentIds, recentIds)) {

            long eventA = similarity.getEventA();
            long eventB = similarity.getEventB();
            double score = similarity.getScore();

            if (score <= 0.0) {
                continue;
            }

            if (recentIds.contains(eventA)
                    && !userWeights.containsKey(eventB)) {
                candidates.merge(eventB, score, Math::max);
            }

            if (recentIds.contains(eventB)
                    && !userWeights.containsKey(eventA)) {
                candidates.merge(eventA, score, Math::max);
            }
        }

        List<Long> selected = candidates.entrySet()
                .stream()
                .sorted(SCORE_ORDER)
                .limit(maxResults)
                .map(Map.Entry::getKey)
                .toList();

        if (selected.isEmpty()) {
            return List.of();
        }

        Set<Long> selectedIds = new HashSet<>(selected);
        Map<Long, List<Map.Entry<Long, Double>>> neighbors = new HashMap<>();

        for (EventSimilarity similarity :
                similarityRepository.findByEventAInOrEventBIn(selectedIds, selectedIds)) {

            long eventA = similarity.getEventA();
            long eventB = similarity.getEventB();
            double score = similarity.getScore();

            if (score <= 0.0) {
                continue;
            }

            if (selectedIds.contains(eventA)
                    && userWeights.containsKey(eventB)) {
                neighbors.computeIfAbsent(eventA, key -> new ArrayList<>())
                        .add(Map.entry(eventB, score));
            }

            if (selectedIds.contains(eventB)
                    && userWeights.containsKey(eventA)) {
                neighbors.computeIfAbsent(eventB, key -> new ArrayList<>())
                        .add(Map.entry(eventA, score));
            }
        }

        List<RecommendedEventProto> result = new ArrayList<>();

        for (long candidateId : selected) {
            double weightedSum = 0.0;
            double similaritySum = 0.0;

            List<Map.Entry<Long, Double>> nearest =
                    neighbors.getOrDefault(candidateId, List.of())
                            .stream()
                            .sorted(SCORE_ORDER)
                            .limit(maxResults)
                            .toList();

            for (Map.Entry<Long, Double> neighbor : nearest) {
                double similarity = neighbor.getValue();

                weightedSum += userWeights.get(neighbor.getKey()) * similarity;
                similaritySum += similarity;
            }

            if (similaritySum > 0.0) {
                result.add(RecommendedEventProto.newBuilder()
                        .setEventId(candidateId)
                        .setScore(weightedSum / similaritySum)
                        .build());
            }
        }

        return result.stream()
                .sorted(Comparator.comparingDouble(
                        RecommendedEventProto::getScore)
                        .reversed()
                        .thenComparingLong(RecommendedEventProto::getEventId))
                .toList();
    }
}
