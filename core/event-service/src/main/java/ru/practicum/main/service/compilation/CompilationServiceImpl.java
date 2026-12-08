package ru.practicum.main.service.compilation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.main.dto.compilation.CompilationDto;
import ru.practicum.main.dto.compilation.NewCompilationDto;
import ru.practicum.main.dto.compilation.UpdateCompilationRequest;
import ru.practicum.main.dto.event.EventStatistics;
import ru.practicum.main.exception.NotFoundException;
import ru.practicum.main.mapper.CompilationMapper;
import ru.practicum.main.model.Compilation;
import ru.practicum.main.model.Event;
import ru.practicum.main.repository.CompilationRepository;
import ru.practicum.main.repository.EventRepository;
import ru.practicum.ewm.stats.proto.RecommendedEventProto;
import ru.practicum.stats.client.AnalyzerClient;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompilationServiceImpl implements CompilationService {

    private final CompilationRepository compilationRepository;
    private final EventRepository eventRepository;
    private final AnalyzerClient analyzerClient;

    @Override
    @Transactional
    public CompilationDto createCompilation(NewCompilationDto dto) {
        log.debug("Creating compilation: title={}", dto.getTitle());

        Set<Event> events = new HashSet<>();
        if (dto.getEvents() != null && !dto.getEvents().isEmpty()) {
            events = new HashSet<>(eventRepository.findAllById(dto.getEvents()));
        }

        Compilation compilation = CompilationMapper.toEntity(dto, events);
        compilation = compilationRepository.save(compilation);

        log.info("Compilation created: id={}, title={}", compilation.getId(), compilation.getTitle());

        Map<Long, EventStatistics> statsMap = getStatisticsForEvents(compilation.getEvents());
        return CompilationMapper.toDto(compilation, statsMap);
    }

    @Override
    @Transactional
    public void deleteCompilation(Long compId) {
        log.debug("Deleting compilation id={}", compId);

        if (!compilationRepository.existsById(compId)) {
            throw new NotFoundException("Compilation with id=" + compId + " not found");
        }

        compilationRepository.deleteById(compId);
        log.info("Compilation deleted: id={}", compId);
    }

    @Override
    @Transactional
    public CompilationDto updateCompilation(Long compId, UpdateCompilationRequest dto) {
        log.debug("Updating compilation id={}", compId);

        Compilation compilation = compilationRepository.findById(compId)
                .orElseThrow(() -> new NotFoundException("Compilation with id=" + compId + " not found"));

        Set<Event> events = null;
        if (dto.getEvents() != null) {
            events = new HashSet<>(eventRepository.findAllById(dto.getEvents()));
        }

        CompilationMapper.updateEntity(dto, events, compilation);
        compilation = compilationRepository.save(compilation);

        log.info("Compilation updated: id={}", compilation.getId());

        Map<Long, EventStatistics> statsMap = getStatisticsForEvents(compilation.getEvents());
        return CompilationMapper.toDto(compilation, statsMap);
    }

    private Map<Long, EventStatistics> getStatisticsForEvents(Set<Event> events) {
        if (events == null || events.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, Double> ratings = analyzerClient.getInteractionsCount(
                    events.stream().map(Event::getId).toList())
                    .collect(Collectors.toMap(RecommendedEventProto::getEventId, RecommendedEventProto::getScore));
            return events.stream().collect(Collectors.toMap(Event::getId,
                    event -> new EventStatistics(0L, ratings.getOrDefault(event.getId(), 0.0))));
        } catch (Exception e) {
            log.error("Ошибка при получении рейтинга мероприятий", e);
            return events.stream().collect(Collectors.toMap(Event::getId,
                    event -> new EventStatistics(0L, 0.0)));
        }
    }

}