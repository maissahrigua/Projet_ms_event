package campuslife.com.ms_event_service.dto;

public record EventStatisticsResponse(EventResponse event, Long participants, Long placesRestantes,
                                      boolean statisticsAvailable) {}
