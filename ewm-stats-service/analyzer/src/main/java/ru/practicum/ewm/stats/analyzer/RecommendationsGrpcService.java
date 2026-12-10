package ru.practicum.ewm.stats.analyzer;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import ru.practicum.ewm.stats.analyzer.service.RecommendationService;
import ru.practicum.ewm.stats.proto.InteractionsCountRequestProto;
import ru.practicum.ewm.stats.proto.RecommendationsControllerGrpc;
import ru.practicum.ewm.stats.proto.RecommendedEventProto;
import ru.practicum.ewm.stats.proto.SimilarEventsRequestProto;
import ru.practicum.ewm.stats.proto.UserPredictionsRequestProto;

import java.util.List;
import java.util.function.Supplier;

@GrpcService
public class RecommendationsGrpcService extends RecommendationsControllerGrpc.RecommendationsControllerImplBase {

    private final RecommendationService recommendationService;

    public RecommendationsGrpcService(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @Override
    public void getRecommendationsForUser(UserPredictionsRequestProto request,
            StreamObserver<RecommendedEventProto> responseObserver) {

        if (request.getUserId() <= 0 || request.getMaxResults() <= 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Неверный запрос рекомендации")
                    .asRuntimeException());
            return;
        }

        respond(() -> recommendationService.getRecommendationsForUser(
                        request.getUserId(), request.getMaxResults()), responseObserver
        );
    }

    @Override
    public void getSimilarEvents(SimilarEventsRequestProto request,
                                 StreamObserver<RecommendedEventProto> responseObserver) {

        if (request.getEventId() <= 0
                || request.getUserId() <= 0
                || request.getMaxResults() <= 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Недопустимый запрос на аналогичные события")
                    .asRuntimeException());
            return;
        }

        respond(
                () -> recommendationService.getSimilarEvents(
                        request.getEventId(),
                        request.getUserId(),
                        request.getMaxResults()),
                responseObserver
        );
    }

    @Override
    public void getInteractionsCount(InteractionsCountRequestProto request,
                                     StreamObserver<RecommendedEventProto> responseObserver) {

        if (request.getEventIdList().stream().anyMatch(id -> id <= 0)) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Неверный идентификатор события")
                    .asRuntimeException());
            return;
        }

        respond(
                () -> recommendationService.getInteractionsCount(
                        request.getEventIdList()),
                responseObserver
        );
    }

    private void respond(Supplier<List<RecommendedEventProto>> results,
            StreamObserver<RecommendedEventProto> responseObserver) {

        try {
            for (RecommendedEventProto event : results.get()) {
                responseObserver.onNext(event);
            }

            responseObserver.onCompleted();
        } catch (RuntimeException error) {
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Не удалось обработать запрос на рекомендацию")
                    .withCause(error)
                    .asRuntimeException());
        }
    }
}
