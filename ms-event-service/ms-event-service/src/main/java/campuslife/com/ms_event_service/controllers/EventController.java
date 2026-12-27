package campuslife.com.ms_event_service.controllers;

import campuslife.com.ms_event_service.dto.EventRequest;
import campuslife.com.ms_event_service.dto.EventResponse;
import campuslife.com.ms_event_service.dto.EventStatisticsResponse;
import campuslife.com.ms_event_service.clients.RegistrationClient;
import campuslife.com.ms_event_service.services.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping({"/api/events", "/events"})
public class EventController {

    private final EventService eventService;
    private final RegistrationClient registrationClient;

    public EventController(EventService eventService, RegistrationClient registrationClient) {
        this.eventService = eventService;
        this.registrationClient = registrationClient;
    }

    @GetMapping
    public List<EventResponse> getAll(
            @RequestParam(required = false) String statut,
            @RequestParam(required = false) Long categoryId) {
        return eventService.findAll(statut, categoryId);
    }

    @GetMapping("/{id}")
    public EventResponse getById(@PathVariable Long id) {
        return eventService.findById(id);
    }

    @GetMapping("/{id}/statistics")
    public EventStatisticsResponse statistics(@PathVariable Long id,
                                              @RequestHeader("Authorization") String authorization) {
        EventResponse event = eventService.findById(id);
        try {
            RegistrationClient.RegistrationSummary summary = registrationClient.summary(id, authorization);
            if (summary == null) {
                return new EventStatisticsResponse(event, null, null, false);
            }
            return new EventStatisticsResponse(event, summary.participants(),
                    Math.max(0, event.capaciteMax() - summary.reserved()), true);
        } catch (RuntimeException ignored) {
            return new EventStatisticsResponse(event, null, null, false);
        }
    }

    @GetMapping("/statistics")
    public List<EventStatisticsResponse> statisticsBatch(@RequestParam List<Long> eventIds,
                                                         @RequestHeader("Authorization") String authorization) {
        if (eventIds.isEmpty() || eventIds.size() > 100) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Between 1 and 100 event IDs are required");
        }
        List<EventResponse> events = eventService.findByIds(eventIds);
        if (events.isEmpty()) return List.of();
        List<Long> foundIds = events.stream().map(EventResponse::id).toList();
        Map<Long, RegistrationClient.RegistrationSummary> loadedSummaries;
        try {
            List<RegistrationClient.RegistrationSummary> response = registrationClient.summaries(foundIds, authorization);
            loadedSummaries = response == null ? Map.of() : response.stream().collect(Collectors.toMap(
                    RegistrationClient.RegistrationSummary::eventId, Function.identity(), (first, ignored) -> first));
        } catch (RuntimeException ignored) {
            loadedSummaries = Map.of();
        }
        final Map<Long, RegistrationClient.RegistrationSummary> summaries = loadedSummaries;
        return events.stream().map(event -> {
            var summary = summaries.get(event.id());
            if (summary == null) return new EventStatisticsResponse(event, null, null, false);
            return new EventStatisticsResponse(event, summary.participants(),
                    Math.max(0, event.capaciteMax() - summary.reserved()), true);
        }).toList();
    }

    /** Registration service contract: stable event fields without JPA entities. */
    @GetMapping("/{id}/registration-info")
    public campuslife.com.ms_event_service.dto.RegistrationEventInfo registrationInfo(@PathVariable Long id) {
        return eventService.registrationInfo(id);
    }

    @PatchMapping("/{id}/cancel")
    public EventResponse cancel(@PathVariable Long id) {
        return eventService.cancel(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse create(@Valid @RequestBody EventRequest request) {
        return eventService.create(request);
    }

    @PutMapping("/{id}")
    public EventResponse update(
            @PathVariable Long id,
            @Valid @RequestBody EventRequest request) {
        return eventService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        eventService.delete(id);
    }
}
