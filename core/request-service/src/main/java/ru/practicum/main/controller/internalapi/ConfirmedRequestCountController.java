package ru.practicum.main.controller.internalapi;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.practicum.main.service.event.ConfirmedRequestCounter;
import ru.practicum.main.repository.ParticipationRequestRepository;
import ru.practicum.main.enums.RequestStatus;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/requests")
@RequiredArgsConstructor
public class ConfirmedRequestCountController {

    private final ConfirmedRequestCounter confirmedRequestCounter;
    private final ParticipationRequestRepository requestRepository;

    @GetMapping("/confirmed-counts")
    public Map<Long, Long> getConfirmedCounts(
            @RequestParam("eventIds") List<Long> eventIds) {

        return confirmedRequestCounter.countConfirmed(eventIds);
    }

    @GetMapping("/confirmed")
    public boolean hasConfirmedRequest(@RequestParam("userId") Long userId,
                                       @RequestParam("eventId") Long eventId) {
        return requestRepository.existsByRequestorIdAndEventIdAndStatus(userId, eventId, RequestStatus.CONFIRMED);
    }
}
