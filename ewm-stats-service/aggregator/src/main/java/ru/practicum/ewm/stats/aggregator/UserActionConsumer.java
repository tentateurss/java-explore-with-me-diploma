package ru.practicum.ewm.stats.aggregator;

import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumReader;
import org.apache.avro.specific.SpecificDatumWriter;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

@Component
public class UserActionConsumer {

    private static final String SIMILARITY_TOPIC = "stats.events-similarity.v1";

    private final SimilarityCalculator calculator;
    private final KafkaTemplate<String, byte[]> kafkaTemplate;

    public UserActionConsumer(SimilarityCalculator calculator, KafkaTemplate<String, byte[]> kafkaTemplate) {
        this.calculator = calculator;
        this.kafkaTemplate = kafkaTemplate;
    }

    @KafkaListener(topics = "stats.user-actions.v1")
    public void consume(byte[] payload) throws IOException, ExecutionException, InterruptedException {

        UserActionAvro action = new SpecificDatumReader<UserActionAvro>(UserActionAvro.getClassSchema())
                .read(null, DecoderFactory.get().binaryDecoder(payload, null));

        List<CompletableFuture<?>> deliveries = new ArrayList<>();

        for (EventSimilarityAvro similarity : calculator.update(action)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();

            BinaryEncoder encoder = EncoderFactory.get().binaryEncoder(output, null);

            new SpecificDatumWriter<EventSimilarityAvro>(EventSimilarityAvro.getClassSchema())
                    .write(similarity, encoder);

            encoder.flush();

            String key = similarity.getEventA() + ":" + similarity.getEventB();

            deliveries.add(kafkaTemplate.send(SIMILARITY_TOPIC, key, output.toByteArray()));
        }

        try {
            CompletableFuture.allOf(deliveries.toArray(new CompletableFuture[0])).get();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw error;
        }
    }
}
