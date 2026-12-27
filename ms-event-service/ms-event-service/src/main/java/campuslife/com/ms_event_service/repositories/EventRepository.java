package campuslife.com.ms_event_service.repositories;

import campuslife.com.ms_event_service.entities.Event;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long> {

    @Override
    @EntityGraph(attributePaths = "category")
    List<Event> findAll();

    @Override
    @EntityGraph(attributePaths = "category")
    Optional<Event> findById(Long id);

    @Override
    @EntityGraph(attributePaths = "category")
    List<Event> findAllById(Iterable<Long> ids);

    @EntityGraph(attributePaths = "category")
    List<Event> findByStatut(String statut);

    @EntityGraph(attributePaths = "category")
    List<Event> findByCategory_Id(Long categoryId);

    @EntityGraph(attributePaths = "category")
    List<Event> findByStatutAndCategory_Id(String statut, Long categoryId);

    boolean existsByCategory_Id(Long categoryId);
}
