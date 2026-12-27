package campuslife.com.ms_event_service.repositories;

import campuslife.com.ms_event_service.entities.EventCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface EventCategoryRepository
        extends JpaRepository<EventCategory, Long> {

    Optional<EventCategory> findByName(String name);

    boolean existsByName(String name);
}
