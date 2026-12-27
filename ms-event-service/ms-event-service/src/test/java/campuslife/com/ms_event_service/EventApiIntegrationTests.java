package campuslife.com.ms_event_service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "JWT_SECRET=test-secret-that-is-at-least-32-characters-long")
@AutoConfigureTestRestTemplate
@ActiveProfiles("test")
class EventApiIntegrationTests {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @LocalServerPort
    private int port;
    private boolean authInterceptorAdded;

    @BeforeEach
    void authenticateTestClient() {
        if (!authInterceptorAdded) {
            restTemplate.getRestTemplate().getInterceptors().add((request, body, execution) -> {
                request.getHeaders().setBearerAuth(testAdminToken());
                return execution.execute(request, body);
            });
            authInterceptorAdded = true;
        }
    }

    @Test
    void updatePreservesPersistedStatusAndCancelControlsLifecycle() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long categoryId = null;
        Long eventId = null;

        try {
            ResponseEntity<Map> categoryCreated = restTemplate.postForEntity(
                    "/api/event-categories", Map.of("name", "Status test " + suffix), Map.class);
            assertThat(categoryCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            categoryId = number(categoryCreated.getBody(), "id");

            Map<String, Object> createPayload = eventRequest("Open event " + suffix, categoryId, 20);
            createPayload.remove("statut");
            ResponseEntity<Map> created = restTemplate.postForEntity("/api/events", createPayload, Map.class);
            assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            eventId = number(created.getBody(), "id");
            assertPersistedStatus(eventId, "OUVERT");

            Map<String, Object> updatePayload = eventRequest("Renamed open event " + suffix, categoryId, 20);
            updatePayload.remove("statut");
            assertPutKeepsStatus(eventId, updatePayload, "OUVERT");

            ResponseEntity<Map> canceled = restTemplate.exchange(
                    "/api/events/{id}/cancel", HttpMethod.PATCH, null, Map.class, eventId);
            assertThat(canceled.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(canceled.getBody()).containsEntry("statut", "ANNULE");
            assertPersistedStatus(eventId, "ANNULE");

            updatePayload.put("titre", "Renamed canceled event " + suffix);
            assertPutKeepsStatus(eventId, updatePayload, "ANNULE");

            updatePayload.put("dateEvenement", LocalDateTime.of(2026, 12, 22, 16, 45));
            assertPutKeepsStatus(eventId, updatePayload, "ANNULE");

            updatePayload.put("lieu", "Updated canceled event location");
            assertPutKeepsStatus(eventId, updatePayload, "ANNULE");

            // Even a stale/default status sent by a client cannot reopen an event.
            updatePayload.put("statut", "OUVERT");
            assertPutKeepsStatus(eventId, updatePayload, "ANNULE");

            ResponseEntity<Map> fetched = restTemplate.getForEntity(
                    "/api/events/{id}", Map.class, eventId);
            assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(fetched.getBody()).containsEntry("statut", "ANNULE");
            assertPersistedStatus(eventId, "ANNULE");
        } finally {
            if (eventId != null) {
                restTemplate.delete("/api/events/{id}", eventId);
            }
            if (categoryId != null) {
                restTemplate.delete("/api/event-categories/{id}", categoryId);
            }
        }
    }

    @Test
    void directWritesRequireAdminAuthentication() {
        TestRestTemplate unauthenticated = new TestRestTemplate();
        String url = "http://localhost:" + port + "/api/events";
        ResponseEntity<Map> anonymous = unauthenticated.postForEntity(url, Map.of(), Map.class);
        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        HttpHeaders studentHeaders = new HttpHeaders();
        studentHeaders.setContentType(MediaType.APPLICATION_JSON);
        studentHeaders.setBearerAuth(testToken("STUDENT"));
        ResponseEntity<Map> student = unauthenticated.exchange(url, HttpMethod.POST,
                new HttpEntity<>(Map.of(), studentHeaders), Map.class);
        assertThat(student.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<Void> anonymousDelete = unauthenticated.exchange(
                "http://localhost:" + port + "/api/events/{id}", HttpMethod.DELETE, null, Void.class, 999999L);
        assertThat(anonymousDelete.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        ResponseEntity<Void> studentDelete = unauthenticated.exchange(
                "http://localhost:" + port + "/api/events/{id}", HttpMethod.DELETE,
                new HttpEntity<>(studentHeaders), Void.class, 999999L);
        assertThat(studentDelete.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void eventAndCategoryLifecycleUsesHttpAndPersistsToMysql() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long categoryId = null;
        Long eventId = null;

        try {
            ResponseEntity<Map> categoryCreated = restTemplate.postForEntity(
                    "/api/event-categories", Map.of("name", "Integration " + suffix), Map.class);
            assertThat(categoryCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            categoryId = number(categoryCreated.getBody(), "id");

            ResponseEntity<Map> categoryFetched = restTemplate.getForEntity(
                    "/api/event-categories/{id}", Map.class, categoryId);
            assertThat(categoryFetched.getStatusCode()).isEqualTo(HttpStatus.OK);

            ResponseEntity<List<Map<String, Object>>> allCategories = restTemplate.exchange(
                    "/api/event-categories", HttpMethod.GET, null, new ParameterizedTypeReference<>() {});
            assertThat(allCategories.getStatusCode()).isEqualTo(HttpStatus.OK);

            String categoryName = "Integration Updated " + suffix;
            ResponseEntity<Map> categoryUpdated = restTemplate.exchange(
                    "/api/event-categories/{id}", HttpMethod.PUT,
                    json(Map.of("name", categoryName)), Map.class, categoryId);
            assertThat(categoryUpdated.getStatusCode()).isEqualTo(HttpStatus.OK);

            ResponseEntity<Map> duplicateCategory = restTemplate.postForEntity(
                    "/api/event-categories", Map.of("name", categoryName), Map.class);
            assertThat(duplicateCategory.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

            ResponseEntity<Map> eventCreated = restTemplate.postForEntity(
                    "/api/events", eventRequest("Integration event " + suffix, categoryId, 10), Map.class);
            assertThat(eventCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            eventId = number(eventCreated.getBody(), "id");
            assertThat(eventCreated.getBody()).containsEntry("categoryName", categoryName);
            LocalDateTime createdDate = LocalDateTime.of(2026, 12, 20, 14, 0);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT event_date FROM events WHERE id = ?", LocalDateTime.class, eventId))
                    .isEqualTo(createdDate);

            ResponseEntity<List<Map<String, Object>>> allEvents = restTemplate.exchange(
                    "/api/events", HttpMethod.GET, null, new ParameterizedTypeReference<>() {});
            assertThat(allEvents.getStatusCode()).isEqualTo(HttpStatus.OK);

            ResponseEntity<Map> fetched = restTemplate.getForEntity("/api/events/{id}", Map.class, eventId);
            assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(fetched.getBody()).containsEntry("titre", "Integration event " + suffix);

            LocalDateTime updatedDate = LocalDateTime.of(2026, 12, 21, 9, 30);
            Map<String, Object> updatedRequest = eventRequest("Updated event " + suffix, categoryId, 12);
            updatedRequest.put("dateEvenement", updatedDate);
            ResponseEntity<Map> updated = restTemplate.exchange(
                    "/api/events/{id}", HttpMethod.PUT,
                    json(updatedRequest), Map.class, eventId);
            assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(updated.getBody()).containsEntry("titre", "Updated event " + suffix);
            assertThat(updated.getBody()).containsEntry("categoryName", categoryName);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT event_date FROM events WHERE id = ?", LocalDateTime.class, eventId))
                    .isEqualTo(updatedDate);

            ResponseEntity<List<Map<String, Object>>> filtered = restTemplate.exchange(
                    "/api/events?statut=OUVERT&categoryId={categoryId}", HttpMethod.GET, null,
                    new ParameterizedTypeReference<>() {}, categoryId);
            assertThat(filtered.getStatusCode()).isEqualTo(HttpStatus.OK);
            Long generatedEventId = eventId;
            boolean eventWasFiltered = filtered.getBody().stream()
                    .anyMatch(event -> number(event, "id").equals(generatedEventId));
            assertThat(eventWasFiltered).isTrue();

            ResponseEntity<List<Map<String, Object>>> byStatus = restTemplate.exchange(
                    "/api/events?statut=OUVERT", HttpMethod.GET, null,
                    new ParameterizedTypeReference<>() {});
            assertThat(byStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(byStatus.getBody()).anyMatch(event -> number(event, "id").equals(generatedEventId));

            ResponseEntity<List<Map<String, Object>>> byCategory = restTemplate.exchange(
                    "/api/events?categoryId={categoryId}", HttpMethod.GET, null,
                    new ParameterizedTypeReference<>() {}, categoryId);
            assertThat(byCategory.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(byCategory.getBody()).anyMatch(event -> number(event, "id").equals(generatedEventId));

            ResponseEntity<Map> invalid = restTemplate.postForEntity(
                    "/api/events", eventRequest("Invalid event " + suffix, categoryId, 0), Map.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

            ResponseEntity<Map> missingCategory = restTemplate.postForEntity(
                    "/api/events", eventRequest("Missing category " + suffix, Long.MAX_VALUE, 10), Map.class);
            assertThat(missingCategory.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

            ResponseEntity<Map> missingEvent = restTemplate.getForEntity(
                    "/api/events/{id}", Map.class, Long.MAX_VALUE);
            assertThat(missingEvent.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

            ResponseEntity<Map> categoryInUse = restTemplate.exchange(
                    "/api/event-categories/{id}", HttpMethod.DELETE, null, Map.class, categoryId);
            assertThat(categoryInUse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

            ResponseEntity<Void> deleted = restTemplate.exchange(
                    "/api/events/{id}", HttpMethod.DELETE, null, Void.class, eventId);
            assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            ResponseEntity<Map> deletedEvent = restTemplate.getForEntity(
                    "/api/events/{id}", Map.class, eventId);
            assertThat(deletedEvent.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            eventId = null;

            ResponseEntity<Void> deletedCategory = restTemplate.exchange(
                    "/api/event-categories/{id}", HttpMethod.DELETE, null, Void.class, categoryId);
            assertThat(deletedCategory.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            categoryId = null;
        } finally {
            if (eventId != null) {
                restTemplate.delete("/api/events/{id}", eventId);
            }
            if (categoryId != null) {
                restTemplate.delete("/api/event-categories/{id}", categoryId);
            }
        }
    }

    private HttpEntity<Map<String, Object>> json(Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, headers);
    }

    private Map<String, Object> eventRequest(String title, Long categoryId, int capacity) {
        Map<String, Object> body = new HashMap<>();
        body.put("titre", title);
        body.put("description", "Integration test payload");
        body.put("dateEvenement", LocalDateTime.of(2026, 12, 20, 14, 0));
        body.put("lieu", "Integration test location");
        body.put("capaciteMax", capacity);
        body.put("statut", "OUVERT");
        body.put("categoryId", categoryId);
        return body;
    }

    private Long number(Map<?, ?> body, String key) {
        return ((Number) body.get(key)).longValue();
    }

    private void assertPutKeepsStatus(Long eventId, Map<String, Object> payload, String expectedStatus) {
        ResponseEntity<Map> updated = restTemplate.exchange(
                "/api/events/{id}", HttpMethod.PUT, json(payload), Map.class, eventId);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).containsEntry("statut", expectedStatus);
        assertPersistedStatus(eventId, expectedStatus);

        ResponseEntity<Map> fetched = restTemplate.getForEntity(
                "/api/events/{id}", Map.class, eventId);
        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody()).containsEntry("statut", expectedStatus);
    }

    private void assertPersistedStatus(Long eventId, String expectedStatus) {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT statut FROM events WHERE id = ?", String.class, eventId))
                .isEqualTo(expectedStatus);
    }

    private static String testAdminToken() {
        return testToken("ADMIN");
    }

    private static String testToken(String role) {
        try {
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            String header = encoder.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            long expires = java.time.Instant.now().getEpochSecond() + 3600;
            String payloadJson = "{\"iss\":\"campuslife\",\"sub\":\"test-user\",\"role\":\"" + role + "\",\"exp\":" + expires + "}";
            String payload = encoder.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signingInput = header + "." + payload;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec("test-secret-that-is-at-least-32-characters-long".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return signingInput + "." + encoder.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception error) {
            throw new IllegalStateException("Unable to create test token", error);
        }
    }
}
