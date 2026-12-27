package campuslife.com.ms_event_service.services;

import campuslife.com.ms_event_service.dto.CategoryRequest;
import campuslife.com.ms_event_service.dto.CategoryResponse;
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
public class CategoryService {

    private final EventCategoryRepository categoryRepository;
    private final EventRepository eventRepository;

    public CategoryService(EventCategoryRepository categoryRepository, EventRepository eventRepository) {
        this.categoryRepository = categoryRepository;
        this.eventRepository = eventRepository;
    }

    public List<CategoryResponse> findAll() {
        return categoryRepository.findAll().stream().map(this::toResponse).toList();
    }

    public CategoryResponse findById(Long id) {
        return toResponse(findCategory(id));
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = request.name().trim();
        ensureNameAvailable(name, null);
        return toResponse(categoryRepository.save(new EventCategory(name)));
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        EventCategory category = findCategory(id);
        String name = request.name().trim();
        ensureNameAvailable(name, id);
        category.setName(name);
        return toResponse(category);
    }

    @Transactional
    public void delete(Long id) {
        EventCategory category = findCategory(id);
        if (eventRepository.existsByCategory_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de supprimer une catégorie associée à un événement");
        }
        categoryRepository.delete(category);
    }

    private void ensureNameAvailable(String name, Long currentId) {
        categoryRepository.findByName(name).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Une catégorie portant ce nom existe déjà");
            }
        });
    }

    private EventCategory findCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Catégorie introuvable : " + id));
    }

    private CategoryResponse toResponse(EventCategory category) {
        return new CategoryResponse(category.getId(), category.getName());
    }
}
