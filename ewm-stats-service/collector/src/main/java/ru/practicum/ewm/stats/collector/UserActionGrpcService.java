package ru.practicum.ewm.stats.collector;

import com.google.protobuf.Empty;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumWriter;
import org.springframework.kafka.core.KafkaTemplate;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;
import ru.practicum.ewm.stats.proto.UserActionControllerGrpc;
import ru.practicum.ewm.stats.proto.UserActionProto;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;

@GrpcService
public class UserActionGrpcService
        extends UserActionControllerGrpc.UserActionControllerImplBase {

    private static final String TOPIC = "stats.user-actions.v1";

    private final KafkaTemplate<Long, byte[]> kafkaTemplate;

    public UserActionGrpcService(KafkaTemplate<Long, byte[]> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void collectUserAction(UserActionProto request, StreamObserver<Empty> responseObserver) {

        if (request.getUserId() <= 0
                || request.getEventId() <= 0
                || !request.hasTimestamp()) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Недопустимое действие пользователя")
                    .asRuntimeException());
            return;
        }

        ActionTypeAvro type;

        switch (request.getActionType()) {
            case ACTION_VIEW -> type = ActionTypeAvro.VIEW;
            case ACTION_REGISTER -> type = ActionTypeAvro.REGISTER;
            case ACTION_LIKE -> type = ActionTypeAvro.LIKE;
            default -> {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("Неизвестный тип действия")
                        .asRuntimeException());
                return;
            }
        }

        try {
            Instant timestamp = Instant.ofEpochSecond(
                    request.getTimestamp().getSeconds(),
                    request.getTimestamp().getNanos()
            );

            UserActionAvro action = UserActionAvro.newBuilder()
                    .setUserId(request.getUserId())
                    .setEventId(request.getEventId())
                    .setActionType(type)
                    .setTimestamp(timestamp)
                    .build();

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            BinaryEncoder encoder =
                    EncoderFactory.get().binaryEncoder(output, null);

            new SpecificDatumWriter<UserActionAvro>(
                    UserActionAvro.getClassSchema()
            ).write(action, encoder);

            encoder.flush();

            kafkaTemplate.send(
                    TOPIC,
                    request.getUserId(),
                    output.toByteArray()
            ).whenComplete((result, error) -> {
                if (error != null) {
                    responseObserver.onError(Status.UNAVAILABLE
                            .withDescription(" Кафка публикация провалилась")
                            .withCause(error)
                            .asRuntimeException());
                } else {
                    responseObserver.onNext(Empty.getDefaultInstance());
                    responseObserver.onCompleted();
                }
            });
        } catch (IOException | RuntimeException error) {
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Не удалось обработать действие пользователя")
                    .withCause(error)
                    .asRuntimeException());
        }
    }
}
