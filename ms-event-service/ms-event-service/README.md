# CampusLife — MS Event Service

Microservice Spring Boot de gestion des événements universitaires et de leurs catégories. Les réponses REST utilisent des DTO pour éviter d'exposer les entités JPA.

## Technologies

- Java 21 (Temurin)
- Spring Boot 4.1.2, Spring MVC, Validation et Spring Data JPA
- Hibernate et MySQL 8.4
- Maven Wrapper
- H2 en mémoire pour les tests uniquement

## Architecture

```text
src/main/java/campuslife/com/ms_event_service/
├── controllers/   # Routes REST et codes HTTP
├── dto/           # Objets de requête et de réponse validés
├── entities/      # Event et EventCategory
├── repositories/  # Accès Spring Data JPA
├── services/      # Logique métier et transactions
└── MsEventServiceApplication.java
```

Les erreurs HTTP sont traduites par `controllers/ApiExceptionHandler.java`. Les événements chargent leur catégorie par `@EntityGraph`; le JSON de sortie est produit à partir des DTO.

## Démarrage

Le fichier Compose est dans le dossier parent du module Maven : `C:\Users\HP\CampusLife\ms-event-service\docker-compose.yml`. Depuis ce dossier :

```powershell
docker compose up -d
docker compose ps
```

Cela utilise le service MySQL 8.4 `campuslife-mysql`, le port local 3307 et le volume persistant `mysql_data`. Ne supprimez pas ce volume si vous souhaitez conserver les données. Le port est publié uniquement sur `127.0.0.1`.

Depuis le dossier du module Maven (`C:\Users\HP\CampusLife\ms-event-service\ms-event-service`) :

```powershell
.\mvnw.cmd spring-boot:run
```

Le service écoute sur `http://localhost:8082` et se lie à l’interface locale. Pour la configuration MySQL, `application.yaml` utilise `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME` et `DB_PASSWORD`; les valeurs par défaut correspondent au Compose local (`localhost`, `3307`, `campuslife_events`, `campuslife`, `campuslife_dev`). Hibernate utilise `ddl-auto: update` pour mettre le schéma à jour sans supprimer les lignes existantes; examinez les migrations de schéma avant tout changement structurel.

## API

Toutes les dates sont des dates locales ISO, par exemple `2026-12-20T14:00:00`.

| Méthode | Route | Résultat |
|---|---|---|
| GET | `/api/events` | Liste des événements; filtres facultatifs `statut` et `categoryId` |
| GET | `/api/events/{id}` | Événement par identifiant |
| POST | `/api/events` | Crée un événement (`201 Created`) |
| PUT | `/api/events/{id}` | Modifie un événement (`200 OK`) |
| DELETE | `/api/events/{id}` | Supprime un événement (`204 No Content`) |
| GET | `/api/event-categories` | Liste des catégories |
| GET | `/api/event-categories/{id}` | Catégorie par identifiant |
| POST | `/api/event-categories` | Crée une catégorie (`201 Created`) |
| PUT | `/api/event-categories/{id}` | Renomme une catégorie (`200 OK`) |
| DELETE | `/api/event-categories/{id}` | Supprime une catégorie inutilisée (`204 No Content`) |
| GET | `/actuator/health` | État de santé |

Filtres combinables : `GET /api/events?statut=OUVERT&categoryId=1`.

Exemple de corps pour créer ou modifier un événement :

```json
{
  "titre": "Conference Informatique 2026",
  "description": "Conference sur les nouvelles technologies",
  "dateEvenement": "2026-12-20T14:00:00",
  "lieu": "Universite Sesame",
  "capaciteMax": 150,
  "statut": "OUVERT",
  "categoryId": 1
}
```

Pour une catégorie : `{"name":"Conference"}`. Les réponses d'événement comprennent les champs de l'événement, `categoryId` et `categoryName`.

| Code | Signification |
|---|---|
| 200 | Lecture ou modification réussie |
| 201 | Ressource créée |
| 204 | Suppression réussie |
| 400 | Corps ou champs invalides |
| 404 | Événement ou catégorie introuvable |
| 409 | Nom de catégorie en double ou suppression d'une catégorie encore utilisée |
| 500 | Erreur interne; le détail technique n'est pas envoyé au client |

Swagger/OpenAPI n'est pas installé; cette table et les exemples servent de référence API.

## Tests et vérification

Les tests activent le profil `test`, qui utilise H2 en mémoire et `ddl-auto: create-drop`. Ils n'utilisent pas la base MySQL de développement.

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
```

Exemple PowerShell contre le service en cours :

```powershell
Invoke-RestMethod http://localhost:8082/api/events
Invoke-RestMethod 'http://localhost:8082/api/events?statut=OUVERT&categoryId=1'
Invoke-RestMethod http://localhost:8082/api/event-categories

$body = @{
  titre = 'Conference Informatique 2026'
  description = 'Conference sur les nouvelles technologies'
  dateEvenement = '2026-12-20T14:00:00'
  lieu = 'Universite Sesame'
  capaciteMax = 150
  statut = 'OUVERT'
  categoryId = 1
} | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri http://localhost:8082/api/events `
  -ContentType 'application/json' -Body $body
```

Pour mettre à jour ou supprimer, utilisez `-Method Put` ou `-Method Delete` sur la route avec l'identifiant voulu. Les requêtes POST, PUT et DELETE modifient les données; exécutez-les seulement lorsque vous souhaitez réellement ce changement.
# API compatibilité et résilience

Les routes `/events` et `/events/{id}` sont disponibles en parallèle des anciennes routes `/api/events`. `PATCH /events/{id}/cancel` annule un événement en conservant son enregistrement. `GET /events/{id}/registration-info` expose uniquement les champs nécessaires à Registration. `GET /events/{id}/statistics` agrège les inscriptions par OpenFeign et renvoie `statisticsAvailable=false` sans bloquer l’événement si Registration est indisponible.

La configuration Spring Cloud inclut OpenFeign, Eureka Client, Config Client et Circuit Breaker Resilience4j. Les URLs, délais, Config Server et Eureka se configurent avec `SERVICES_STUDENT_URL`, `SERVICES_REGISTRATION_URL`, `SERVICE_CONNECT_TIMEOUT_MS`, `SERVICE_READ_TIMEOUT_MS`, `CONFIG_SERVER_URL` et `EUREKA_URL`.
