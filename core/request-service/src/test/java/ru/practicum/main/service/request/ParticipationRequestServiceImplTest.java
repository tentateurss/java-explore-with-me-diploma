package ru.practicum.main.service.request;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.practicum.main.client.RequestEventClient;
import ru.practicum.main.client.RequestUserClient;
import ru.practicum.main.dto.event.EventRequestInfoDto;
import ru.practicum.main.dto.request.EventRequestStatusUpdateRequest;
import ru.practicum.main.dto.user.UserDto;
import ru.practicum.main.enums.RequestStatus;
import ru.practicum.main.exception.ConflictException;
import ru.practicum.main.exception.NotFoundException;
import ru.practicum.main.model.ParticipationRequest;
import ru.practicum.main.repository.ParticipationRequestRepository;
import ru.practicum.ewm.stats.proto.ActionTypeProto;
import ru.practicum.stats.client.CollectorClient;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParticipationRequestServiceImplTest {

    @Mock
    private RequestUserClient requestUserClient;

    @Mock
    private RequestEventClient requestEventClient;

    @Mock
    private ParticipationRequestRepository requestRepository;

    @Mock
    private CollectorClient collectorClient;

    @InjectMocks
    private ParticipationRequestServiceImpl requestService;

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"CONFIRMED", "REJECTED"})
    void shouldRejectStatusChangeForRequestFromAnotherEvent(RequestStatus newStatus) {
        Long authorId = 4L;
        Long eventId = 1L;
        Long anotherEventId = 2L;
        Long requestId = 4L;

        UserDto author = new UserDto(
                authorId,
                "Test author",
                "test-author@example.com"
        );

        when(requestUserClient.getUsersByIds(List.of(authorId)))
                .thenReturn(List.of(author));

        when(requestEventClient.getRequestInfo(eventId))
                .thenReturn(new EventRequestInfoDto(
                        eventId,
                        authorId,
                        "PUBLISHED",
                        10,
                        true
                ));

        when(requestRepository.countByEventIdAndStatus(
                eventId,
                RequestStatus.CONFIRMED
        )).thenReturn(0L);

        ParticipationRequest request = new ParticipationRequest();
        request.setId(requestId);
        request.setEventId(anotherEventId);
        request.setRequestorId(7L);
        request.setStatus(RequestStatus.PENDING);

        when(requestRepository.findAllById(any()))
                .thenReturn(List.of(request));

        EventRequestStatusUpdateRequest updateRequest =
                new EventRequestStatusUpdateRequest(
                        Set.of(requestId),
                        newStatus
                );

        assertThrows(
                NotFoundException.class,
                () -> requestService.changeRequestStatus(
                        authorId,
                        eventId,
                        updateRequest
                )
        );

        assertEquals(RequestStatus.PENDING, request.getStatus());
        assertEquals(anotherEventId, request.getEventId());

        verify(requestRepository, never()).saveAll(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSendRegistrationToCollectorAfterCreatingRequest(boolean moderation) {
        Long userId = 7L;
        Long eventId = 1L;

        when(requestEventClient.getRequestInfo(eventId))
                .thenReturn(new EventRequestInfoDto(eventId, 4L, "PUBLISHED", 10, moderation));
        when(requestUserClient.getUsersByIds(List.of(userId)))
                .thenReturn(List.of(new UserDto(userId, "Участник", "participant@example.com")));
        when(requestRepository.save(any(ParticipationRequest.class))).thenAnswer(invocation -> {
            ParticipationRequest request = invocation.getArgument(0);
            request.setId(5L);
            return request;
        });

        Instant before = Instant.now();
        requestService.createRequest(userId, eventId);
        Instant after = Instant.now();

        ArgumentCaptor<ParticipationRequest> requestCaptor = ArgumentCaptor.forClass(ParticipationRequest.class);
        verify(requestRepository).save(requestCaptor.capture());
        assertEquals(moderation ? RequestStatus.PENDING : RequestStatus.CONFIRMED,
                requestCaptor.getValue().getStatus());

        ArgumentCaptor<Instant> timestampCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(collectorClient).collectUserAction(
                eq(userId.longValue()), eq(eventId.longValue()),
                eq(ActionTypeProto.ACTION_REGISTER), timestampCaptor.capture());
        assertFalse(timestampCaptor.getValue().isBefore(before));
        assertFalse(timestampCaptor.getValue().isAfter(after));
    }

    @Test
    void shouldNotSendRegistrationIfRequestAlreadyExists() {
        Long userId = 7L;
        Long eventId = 1L;

        when(requestEventClient.getRequestInfo(eventId))
                .thenReturn(new EventRequestInfoDto(eventId, 4L, "PUBLISHED", 10, true));
        when(requestRepository.existsByRequestorIdAndEventId(userId, eventId))
                .thenReturn(true);

        assertThrows(ConflictException.class, () -> requestService.createRequest(userId, eventId));

        verifyNoInteractions(collectorClient);
        verify(requestRepository, never()).save(any());
    }
}
