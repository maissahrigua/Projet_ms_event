package campuslife.com.ms_event_service.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "ms-registration-service", url = "${services.registration.url:http://localhost:8000}",
        fallback = RegistrationClientFallback.class)
public interface RegistrationClient {
    @GetMapping("/registrations/event/{eventId}/summary")
    RegistrationSummary summary(@PathVariable("eventId") Long eventId,
                                @RequestHeader("Authorization") String authorization);

    @GetMapping("/registrations/events/summary")
    List<RegistrationSummary> summaries(@RequestParam("eventIds") List<Long> eventIds,
                                        @RequestHeader("Authorization") String authorization);

    record RegistrationSummary(Long eventId, long participants, long reserved) {}
}
