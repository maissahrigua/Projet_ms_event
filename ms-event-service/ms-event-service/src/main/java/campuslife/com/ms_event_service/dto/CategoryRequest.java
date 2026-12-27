package campuslife.com.ms_event_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank(message = "Le nom de la catégorie est obligatoire")
        @Size(max = 100, message = "Le nom de la catégorie ne peut pas dépasser 100 caractères")
        String name
) {}
