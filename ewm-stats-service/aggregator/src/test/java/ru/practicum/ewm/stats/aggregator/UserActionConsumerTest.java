package ru.practicum.ewm.stats.aggregator;

import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserActionConsumerTest {

    @Mock
    private KafkaTemplate<String, byte[]> kafkaTemplate;

    @Test
    void sendsAllSimilaritiesBeforeWaitingForAcknowledgments() throws Exception {
        SimilarityCalculator calculator = new SimilarityCalculator();
        for (long eventId = 1; eventId <= 7; eventId++) {
            calculator.update(action(eventId));
        }

        List<CompletableFuture<SendResult<String, byte[]>>> deliveries = new ArrayList<>();
        when(kafkaTemplate.send(eq("stats.events-similarity.v1"), anyString(), any(byte[].class)))
                .thenAnswer(invocation -> {
                    CompletableFuture<SendResult<String, byte[]>> result = new CompletableFuture<>();
                    deliveries.add(result);
                    if (deliveries.size() == 7) {
                        deliveries.forEach(delivery -> delivery.complete(null));
                    }
                    return result;
                });

        assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                new UserActionConsumer(calculator, kafkaTemplate).consume(serialize(action(8))));
        assertEquals(7, deliveries.size());
    }

    private UserActionAvro action(long eventId) {
        return UserActionAvro.newBuilder()
                .setUserId(1L)
                .setEventId(eventId)
                .setActionType(ActionTypeAvro.VIEW)
                .setTimestamp(Instant.parse("2026-12-06T12:00:00Z"))
                .build();
    }

    private byte[] serialize(UserActionAvro action) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        BinaryEncoder encoder = EncoderFactory.get().binaryEncoder(output, null);
        new SpecificDatumWriter<UserActionAvro>(UserActionAvro.getClassSchema()).write(action, encoder);
        encoder.flush();
        return output.toByteArray();
    }
}
