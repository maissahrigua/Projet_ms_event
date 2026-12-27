package campuslife.com.ms_event_service.services;

import campuslife.com.ms_event_service.dto.EventRequest;
import campuslife.com.ms_event_service.dto.EventResponse;
import campuslife.com.ms_event_service.dto.RegistrationEventInfo;
import campuslife.com.ms_event_service.entities.Event;
import campuslife.com.ms_event_service.entities.EventCategory;
import campuslife.com.ms_event_service.repositories.EventCategoryRepository;
import campuslife.com.ms_event_service.repositories.EventRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class EventService {

    private final EventRepository eventRepository;
    private final EventCategoryRepository categoryRepository;

    public EventService(EventRepository eventRepository, EventCategoryRepository categoryRepository) {
        this.eventRepository = eventRepository;
        this.categoryRepository = categoryRepository;
    }

    public List<EventResponse> findAll(String statut, Long categoryId) {
        List<Event> events;
        if (statut != null && categoryId != null) {
            events = eventRepository.findByStatutAndCategory_Id(statut, categoryId);
        } else if (categoryId != null) {
            events = eventRepository.findByCategory_Id(categoryId);
        } else if (statut != null) {
            events = eventRepository.findByStatut(statut);
        } else {
            events = eventRepository.findAll();
        }
        return events.stream().map(this::toResponse).toList();
    }

    public EventResponse findById(Long id) {
        return toResponse(findEvent(id));
    }

    public List<EventResponse> findByIds(List<Long> ids) {
        return eventRepository.findAllById(ids).stream().map(this::toResponse).toList();
    }

    public RegistrationEventInfo registrationInfo(Long id) {
        Event event = findEvent(id);
        return new RegistrationEventInfo(event.getId(), event.getStatut(), event.getCapaciteMax());
    }

    @Transactional
    public EventResponse cancel(Long id) {
        Event event = findEvent(id);
        event.setStatut("ANNULE");
        return toResponse(event);
    }

    @Transactional
    public EventResponse create(EventRequest request) {
        Event event = new Event();
        applyFields(event, request);
        event.setStatut(request.statut() == null || request.statut().isBlank()
                ? "OUVERT"
                : request.statut().trim());
        return toResponse(eventRepository.save(event));
    }

    @Transactional
    public EventResponse update(Long id, EventRequest request) {
        Event event = findEvent(id);
        // PUT edits event details only. Status is controlled by the lifecycle
        // endpoint (/cancel) and must remain unchanged for both omitted and
        // supplied status values.
        applyFields(event, request);
        return toResponse(event);
    }

    @Transactional
    public void delete(Long id) {
        eventRepository.delete(findEvent(id));
    }

    private void applyFields(Event event, EventRequest request) {
        EventCategory category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Catégorie introuvable : " + request.categoryId()));

        event.setTitre(request.titre().trim());
        event.setDescription(request.description());
        event.setDateEvenement(request.dateEvenement());
        event.setLieu(request.lieu().trim());
        event.setCapaciteMax(request.capaciteMax());
        event.setCategory(category);
    }

    private Event findEvent(Long id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Événement introuvable : " + id));
    }

    private EventResponse toResponse(Event event) {
        EventCategory category = event.getCategory();
        return new EventResponse(
                event.getId(),
                event.getTitre(),
                event.getDescription(),
                event.getDateEvenement(),
                event.getLieu(),
                event.getCapaciteMax(),
                event.getStatut(),
                category.getId(),
                category.getName());
    }
}
