package ru.practicum.main.service.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import ru.practicum.main.dto.event.EventFullDto;
import ru.practicum.main.dto.event.EventSearchParams;
import ru.practicum.main.dto.event.EventShortDto;
import ru.practicum.main.dto.event.EventStatistics;
import ru.practicum.main.enums.EventState;
import ru.practicum.main.exception.BadRequestException;
import ru.practicum.main.exception.NotFoundException;
import ru.practicum.main.mapper.EventMapper;
import ru.practicum.main.model.Event;
import ru.practicum.main.repository.EventRepository;
import ru.practicum.main.client.RequestCountClient;
import ru.practicum.ewm.stats.proto.RecommendedEventProto;
import ru.practicum.stats.client.AnalyzerClient;
import ru.practicum.stats.client.CollectorClient;
import ru.practicum.ewm.stats.proto.ActionTypeProto;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Service
@Slf4j
@RequiredArgsConstructor
public class PublicEventServiceImpl implements PublicEventService {

    private final EventRepository eventRepository;
    private final ConfirmedRequestCounter confirmedRequestCounter;
    private final CollectorClient collectorClient;
    private final RequestCountClient requestCountClient;
    private final AnalyzerClient analyzerClient;

    @Override
    public List<EventShortDto> getAllEvents(EventSearchParams params) {
        return getFilteredEvents(params, null);
    }

    @Override
    public List<EventShortDto> getEventsByAuthorIds(EventSearchParams params, List<Long> authorIds) {
        if (authorIds == null || authorIds.isEmpty()) {
            return List.of();
        }

        return getFilteredEvents(params, authorIds.stream().distinct().toList());
    }

    private List<EventShortDto> getFilteredEvents(EventSearchParams params, List<Long> authorIds) {

        log.info("PublicEventService: получение событий с параметрами {}.", params);



        if (params.getFrom() == null) {
            params.setFrom(0);
        }

        if (params.getSize() == null) {
            params.setSize(10);
        }

        if (params.getRangeStart() == null && params.getRangeEnd() == null) {
            params.setRangeStart(LocalDateTime.now());
        }


        if (params.getCategories() != null && params.getCategories().isEmpty()) {
            params.setCategories(null);
        }

        PageRequest pageRequest;

        if ("EVENT_DATE".equals(params.getSort())) {
            pageRequest = PageRequest.of(
                    params.getFrom() / params.getSize(),
                    params.getSize(),
                    Sort.by("eventDate").ascending()
            );
        } else {
            pageRequest = PageRequest.of(
                    params.getFrom() / params.getSize(),
                    params.getSize()
            );
        }

        List<Event> events;

        if (authorIds == null) {
            events = eventRepository.findPublishedEvents(
                    params.getCategories() == null ? List.of(-1L) : params.getCategories(),
                    params.getCategories() == null,
                    params.getRangeStart(),
                    params.getRangeEnd(),
                    pageRequest
            );
        } else {
            events = eventRepository.findPublishedEventsByAuthors(
                    authorIds,
                    params.getCategories() == null ? List.of(-1L) : params.getCategories(),
                    params.getCategories() == null,
                    params.getRangeStart(),
                    params.getRangeEnd(),
                    pageRequest
            );
        }

        if (params.getText() != null && !params.getText().isBlank()) {
            String searchText = params.getText().toLowerCase();
            events = events.stream()
                    .filter(event ->
                            event.getAnnotation().toLowerCase().contains(searchText) ||
                                    event.getDescription().toLowerCase().contains(searchText)
                    )
                    .collect(Collectors.toList());
        }

        if (params.getPaid() != null) {
            events = events.stream()
                    .filter(event -> event.getPaid().equals(params.getPaid()))
                    .collect(Collectors.toList());
        }


        Map<Long, EventStatistics> statsMap = getEventStatistics(events);

        List<EventShortDto> result = events.stream()
                .map(event -> EventMapper.toShortDto(event, statsMap.getOrDefault(event.getId(),
                        new EventStatistics(0, 0))))
                .collect(Collectors.toList());

        if ("VIEWS".equals(params.getSort())) {
            result.sort((e1, e2) -> Double.compare(e2.getRating(), e1.getRating()));
        }

        return result;
    }

    @Override
    public void likeEvent(Long eventId, long userId) {
        Event event = eventRepository.findByIdAndState(eventId, EventState.PUBLISHED)
                .orElseThrow(() -> new NotFoundException("Опубликованное мероприятие с id=" + eventId + " не найдено"));

        if (event.getEventDate().isAfter(LocalDateTime.now()) ||
                !requestCountClient.hasConfirmedRequest(userId, eventId)) {
            throw new BadRequestException("Поставить лайк можно только после посещения мероприятия");
        }

        collectorClient.collectUserAction(userId, eventId, ActionTypeProto.ACTION_LIKE, Instant.now());
    }

    @Override
    public List<EventShortDto> getRecommendations(long userId) {
        List<Long> ids = analyzerClient.getRecommendationsForUser(userId, 10)
                .map(RecommendedEventProto::getEventId)
                .toList();

        if (ids.isEmpty()) {
            return List.of();
        }

        Map<Long, Event> events = eventRepository.findAllById(ids).stream()
                .filter(event -> event.getState() == EventState.PUBLISHED)
                .collect(Collectors.toMap(Event::getId, event -> event));

        if (events.isEmpty()) {
            return List.of();
        }

        Map<Long, EventStatistics> stats = getEventStatistics(List.copyOf(events.values()));

        return ids.stream()
                .filter(events::containsKey)
                .map(id -> EventMapper.toShortDto(events.get(id), stats.get(id)))
                .toList();
    }

    @Override
    public EventFullDto getEventById(Long id, long userId) {
        log.info("PublicEventService: получение события по id={}", id);

        Event event = eventRepository.findByIdAndState(id, EventState.PUBLISHED)
                .orElseThrow(() -> new NotFoundException(String.format("Опубликованное событие с id=%d не найдено", id)));

        collectorClient.collectUserAction(userId, id, ActionTypeProto.ACTION_VIEW, Instant.now());

        Map<Long, EventStatistics> statsMap = getEventStatistics(List.of(event));
        EventStatistics stats = statsMap.getOrDefault(id, new EventStatistics(0, 0));

        return EventMapper.toFullDto(event, stats);
    }

    private Map<Long, EventStatistics> getEventStatistics(List<Event> events) {
        if (events == null || events.isEmpty()) {
            return Map.of();
        }
        try {
            List<Long> ids = events.stream().map(Event::getId).toList();
            Map<Long, Long> confirmed = confirmedRequestCounter.countConfirmed(ids);
            Map<Long, Double> ratings = analyzerClient.getInteractionsCount(ids)
                    .collect(Collectors.toMap(RecommendedEventProto::getEventId, RecommendedEventProto::getScore));
            return events.stream().collect(Collectors.toMap(Event::getId,
                    event -> new EventStatistics(confirmed.getOrDefault(event.getId(), 0L),
                            ratings.getOrDefault(event.getId(), 0.0))));
        } catch (Exception e) {
            log.error("Ошибка при получении статистики мероприятий", e);
            return events.stream().collect(Collectors.toMap(Event::getId,
                    event -> new EventStatistics(0L, 0.0)));
        }
    }
}
