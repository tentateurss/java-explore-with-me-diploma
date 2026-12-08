package ru.practicum.ewm.stats.analyzer;

import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumWriter;
import org.apache.avro.specific.SpecificRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarity;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;
import ru.practicum.ewm.stats.analyzer.repository.EventSimilarityRepository;
import ru.practicum.ewm.stats.analyzer.repository.UserInteractionRepository;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyzerKafkaConsumerTest {

    private final UserInteractionRepository interactionRepository = mock(UserInteractionRepository.class);

    private final EventSimilarityRepository similarityRepository = mock(EventSimilarityRepository.class);

    private final AnalyzerKafkaConsumer consumer = new AnalyzerKafkaConsumer(interactionRepository, similarityRepository);

    private final Instant timestamp = Instant.parse("2026-12-08T10:00:00Z");

    @Test
    void savesNewUserInteraction() throws IOException {
        when(interactionRepository.findByUserIdAndEventId(1L, 10L)).thenReturn(Optional.empty());

        consumer.consumeUserAction(userAction(1L, 10L, ActionTypeAvro.VIEW, timestamp));

        ArgumentCaptor<UserInteraction> captor = ArgumentCaptor.forClass(UserInteraction.class);

        verify(interactionRepository).save(captor.capture());

        UserInteraction saved = captor.getValue();

        assertEquals(1L, saved.getUserId());
        assertEquals(10L, saved.getEventId());
        assertEquals(0.4, saved.getWeight(), 0.000001);
        assertEquals(timestamp, saved.getLastInteractionAt());
    }

    @Test
    void increasesMaximumWeight() throws IOException {
        UserInteraction existing = new UserInteraction(1L, 10L, 0.4, timestamp);

        when(interactionRepository.findByUserIdAndEventId(1L, 10L)).thenReturn(Optional.of(existing));

        Instant later = timestamp.plusSeconds(60);

        consumer.consumeUserAction(userAction(1L, 10L, ActionTypeAvro.LIKE, later));

        assertEquals(1.0, existing.getWeight(), 0.000001);
        assertEquals(later, existing.getLastInteractionAt());

        verify(interactionRepository).save(existing);
    }

    @Test
    void doesNotDecreaseMaximumWeight() throws IOException {
        UserInteraction existing = new UserInteraction(1L, 10L, 1.0, timestamp);

        when(interactionRepository.findByUserIdAndEventId(1L, 10L)).thenReturn(Optional.of(existing));

        Instant later = timestamp.plusSeconds(60);

        consumer.consumeUserAction(userAction(1L, 10L, ActionTypeAvro.VIEW, later));

        assertEquals(1.0, existing.getWeight(), 0.000001);
        assertEquals(later, existing.getLastInteractionAt());

        verify(interactionRepository).save(existing);
    }

    @Test
    void ignoresUnchangedInteraction() throws IOException {
        UserInteraction existing = new UserInteraction(1L, 10L, 1.0, timestamp);

        when(interactionRepository.findByUserIdAndEventId(1L, 10L)).thenReturn(Optional.of(existing));

        consumer.consumeUserAction(userAction(
                1L, 10L, ActionTypeAvro.VIEW,
                timestamp.minusSeconds(60)));

        assertEquals(1.0, existing.getWeight(), 0.000001);
        assertEquals(timestamp, existing.getLastInteractionAt());

        verify(interactionRepository, never()).save(any(UserInteraction.class));
    }

    @Test
    void savesSimilarityWithOrderedEventIds() throws IOException {
        when(similarityRepository.findByEventAAndEventB(10L, 20L)).thenReturn(Optional.empty());

        consumer.consumeEventSimilarity(similarity(20L, 10L, 0.75, timestamp));

        ArgumentCaptor<EventSimilarity> captor = ArgumentCaptor.forClass(EventSimilarity.class);

        verify(similarityRepository).save(captor.capture());

        EventSimilarity saved = captor.getValue();

        assertEquals(10L, saved.getEventA());
        assertEquals(20L, saved.getEventB());
        assertEquals(0.75, saved.getScore(), 0.000001);
        assertEquals(timestamp, saved.getUpdatedAt());
    }

    @Test
    void updatesSimilarityWithNewerValue() throws IOException {
        EventSimilarity existing = new EventSimilarity(10L, 20L, 0.5, timestamp);

        when(similarityRepository.findByEventAAndEventB(10L, 20L)).thenReturn(Optional.of(existing));

        Instant later = timestamp.plusSeconds(60);

        consumer.consumeEventSimilarity(similarity(10L, 20L, 0.8, later));

        assertEquals(0.8, existing.getScore(), 0.000001);
        assertEquals(later, existing.getUpdatedAt());

        verify(similarityRepository).save(existing);
    }

    @Test
    void updatesSimilarityWithOlderActionTimestamp() throws IOException {
        EventSimilarity existing = new EventSimilarity(10L, 20L, 0.8, timestamp);

        when(similarityRepository.findByEventAAndEventB(10L, 20L)).thenReturn(Optional.of(existing));

        Instant earlier = timestamp.minusSeconds(60);
        consumer.consumeEventSimilarity(similarity(10L, 20L, 0.3, earlier));

        assertEquals(0.3, existing.getScore(), 0.000001);
        assertEquals(earlier, existing.getUpdatedAt());

        verify(similarityRepository).save(existing);
    }

    private byte[] userAction(long userId, long eventId, ActionTypeAvro type, Instant time) throws IOException {

        UserActionAvro action = UserActionAvro.newBuilder()
                .setUserId(userId)
                .setEventId(eventId)
                .setActionType(type)
                .setTimestamp(time)
                .build();

        return serialize(action);
    }

    private byte[] similarity(long eventA, long eventB, double score, Instant time) throws IOException {

        EventSimilarityAvro action = EventSimilarityAvro.newBuilder()
                .setEventA(eventA)
                .setEventB(eventB)
                .setScore(score)
                .setTimestamp(time)
                .build();

        return serialize(action);
    }

    private byte[] serialize(SpecificRecord record) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        BinaryEncoder encoder = EncoderFactory.get().binaryEncoder(output, null);

        new SpecificDatumWriter<SpecificRecord>(record.getSchema())
                .write(record, encoder);

        encoder.flush();

        return output.toByteArray();
    }
}
