package campuslife.com.ms_event_service.clients;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RegistrationClientFallback implements RegistrationClient {
    @Override
    public RegistrationSummary summary(Long eventId, String authorization) {
        return null;
    }

    @Override
    public List<RegistrationSummary> summaries(List<Long> eventIds, String authorization) {
        return null;
    }
}
