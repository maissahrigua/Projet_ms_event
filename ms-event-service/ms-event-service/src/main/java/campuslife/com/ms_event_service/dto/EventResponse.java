package campuslife.com.ms_event_service.dto;

import java.time.LocalDateTime;

public record EventResponse(
        Long id,
        String titre,
        String description,
        LocalDateTime dateEvenement,
        String lieu,
        Integer capaciteMax,
        String statut,
        Long categoryId,
        String categoryName
) {}
