package campuslife.com.ms_event_service;

import campuslife.com.ms_event_service.clients.RegistrationClient;
import campuslife.com.ms_event_service.controllers.EventController;
import campuslife.com.ms_event_service.dto.EventResponse;
import campuslife.com.ms_event_service.services.EventService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventStatisticsBatchTests {
    @Test
    void requestsOneRegistrationSummaryForAllEventsAndKeepsCapacityMath() {
        EventService events = mock(EventService.class);
        RegistrationClient registrations = mock(RegistrationClient.class);
        EventResponse first = event(8L, 30);
        EventResponse second = event(9L, 2);
        when(events.findByIds(List.of(8L, 9L))).thenReturn(List.of(first, second));
        when(registrations.summaries(List.of(8L, 9L), "Bearer test")).thenReturn(List.of(
                new RegistrationClient.RegistrationSummary(8L, 2, 3),
                new RegistrationClient.RegistrationSummary(9L, 1, 2)));

        var result = new EventController(events, registrations)
                .statisticsBatch(List.of(8L, 9L), "Bearer test");

        assertThat(result).hasSize(2);
        assertThat(result.get(0).participants()).isEqualTo(2);
        assertThat(result.get(0).placesRestantes()).isEqualTo(27);
        assertThat(result.get(0).statisticsAvailable()).isTrue();
        assertThat(result.get(1).participants()).isEqualTo(1);
        assertThat(result.get(1).placesRestantes()).isZero();
        verify(registrations).summaries(List.of(8L, 9L), "Bearer test");
    }

    private EventResponse event(Long id, int capacity) {
        return new EventResponse(id, "Test", null, LocalDateTime.of(2027, 6, 15, 14, 0),
                "Campus", capacity, "OUVERT", 1L, "Conference");
    }
}
