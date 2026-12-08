package ru.practicum.main.service.event;

import ru.practicum.main.dto.event.EventFullDto;
import ru.practicum.main.dto.event.EventSearchParams;
import ru.practicum.main.dto.event.EventShortDto;

import java.util.List;

public interface PublicEventService {

    List<EventShortDto> getAllEvents(EventSearchParams params);

    List<EventShortDto> getEventsByAuthorIds(EventSearchParams params, List<Long> authorIds);

    List<EventShortDto> getRecommendations(long userId);

    void likeEvent(Long eventId, long userId);

    EventFullDto getEventById(Long id, long userId);
}