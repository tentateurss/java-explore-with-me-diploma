package ru.practicum.ewm.stats.analyzer;

import org.apache.avro.io.DecoderFactory;
import org.apache.avro.specific.SpecificDatumReader;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarity;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;
import ru.practicum.ewm.stats.analyzer.repository.EventSimilarityRepository;
import ru.practicum.ewm.stats.analyzer.repository.UserInteractionRepository;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.io.IOException;
import java.util.Optional;

@Component
public class AnalyzerKafkaConsumer {

    private final UserInteractionRepository interactionRepository;
    private final EventSimilarityRepository similarityRepository;

    public AnalyzerKafkaConsumer(UserInteractionRepository interactionRepository,
                                 EventSimilarityRepository similarityRepository) {
        this.interactionRepository = interactionRepository;
        this.similarityRepository = similarityRepository;
    }

    @Transactional
    @KafkaListener(topics = "stats.user-actions.v1")
    public void consumeUserAction(byte[] payload) throws IOException {
        UserActionAvro action = new SpecificDatumReader<UserActionAvro>(UserActionAvro.getClassSchema())
                .read(null, DecoderFactory.get().binaryDecoder(payload, null));

        double weight = switch (action.getActionType()) {
            case VIEW -> 0.4;
            case REGISTER -> 0.8;
            case LIKE -> 1.0;
        };

        long userId = action.getUserId();
        long eventId = action.getEventId();

        Optional<UserInteraction> existing = interactionRepository.findByUserIdAndEventId(userId, eventId);

        if (existing.isEmpty()) {
            interactionRepository.save(new UserInteraction(userId, eventId, weight, action.getTimestamp()));
            return;
        }

        UserInteraction interaction = existing.get();
        boolean changed = false;

        if (weight > interaction.getWeight()) {
            interaction.setWeight(weight);
            changed = true;
        }

        if (action.getTimestamp().isAfter(interaction.getLastInteractionAt())) {
            interaction.setLastInteractionAt(action.getTimestamp());
            changed = true;
        }

        if (changed) {
            interactionRepository.save(interaction);
        }
    }

    @Transactional
    @KafkaListener(topics = "stats.events-similarity.v1")
    public void consumeEventSimilarity(byte[] payload) throws IOException {
        EventSimilarityAvro action = new SpecificDatumReader<EventSimilarityAvro>(
                EventSimilarityAvro.getClassSchema())
                .read(null, DecoderFactory.get().binaryDecoder(payload, null));

        long eventA = Math.min(action.getEventA(), action.getEventB());
        long eventB = Math.max(action.getEventA(), action.getEventB());

        Optional<EventSimilarity> existing = similarityRepository.findByEventAAndEventB(eventA, eventB);

        if (existing.isEmpty()) {
            similarityRepository.save(new EventSimilarity(eventA, eventB, action.getScore(), action.getTimestamp()));
            return;
        }

        EventSimilarity similarity = existing.get();
        similarity.setScore(action.getScore());
        similarity.setUpdatedAt(action.getTimestamp());
        similarityRepository.save(similarity);
    }
}
