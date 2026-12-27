package campuslife.com.ms_event_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record EventRequest(
        @NotBlank(message = "Le titre est obligatoire")
        @Size(max = 150, message = "Le titre ne peut pas dépasser 150 caractères")
        String titre,

        String description,

        @NotNull(message = "La date de l'événement est obligatoire")
        LocalDateTime dateEvenement,

        @NotBlank(message = "Le lieu est obligatoire")
        @Size(max = 255, message = "Le lieu ne peut pas dépasser 255 caractères")
        String lieu,

        @NotNull(message = "La capacité maximale est obligatoire")
        @Positive(message = "La capacité maximale doit être supérieure à zéro")
        Integer capaciteMax,

        @Size(max = 30, message = "Le statut ne peut pas dépasser 30 caractères")
        String statut,

        @NotNull(message = "L'identifiant de catégorie est obligatoire")
        @Positive(message = "L'identifiant de catégorie doit être positif")
        Long categoryId
) {}
