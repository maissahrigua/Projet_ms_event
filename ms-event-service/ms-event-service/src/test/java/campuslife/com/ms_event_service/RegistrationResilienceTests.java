package campuslife.com.ms_event_service;

import campuslife.com.ms_event_service.clients.RegistrationClient;
import campuslife.com.ms_event_service.controllers.EventController;
import campuslife.com.ms_event_service.entities.Event;
import campuslife.com.ms_event_service.entities.EventCategory;
import campuslife.com.ms_event_service.repositories.EventRepository;
import campuslife.com.ms_event_service.repositories.EventCategoryRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.cloud.openfeign.client.config.default.connectTimeout=300",
        "spring.cloud.openfeign.client.config.default.readTimeout=300",
        "resilience4j.circuitbreaker.configs.default.slidingWindowSize=4",
        "resilience4j.circuitbreaker.configs.default.minimumNumberOfCalls=4",
        "resilience4j.circuitbreaker.configs.default.failureRateThreshold=50",
        "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=5s",
        "resilience4j.timelimiter.configs.default.timeoutDuration=10s"
})
@ActiveProfiles("test")
class RegistrationResilienceTests {
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicInteger mode = new AtomicInteger();
    private static final java.util.concurrent.ExecutorService executor = Executors.newCachedThreadPool();
    private static HttpServer server;

    @DynamicPropertySource
    static void registrationEndpoint(DynamicPropertyRegistry properties) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            try {
                if (mode.get() == 0) Thread.sleep(8000);
                int status = mode.get() == 2 ? 200 : 503;
                byte[] body = (status == 200
                        ? "{\"eventId\":8,\"participants\":0,\"reserved\":0}"
                        : "{}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            } catch (java.io.IOException ignored) {
                // A timed-out client can close the connection first.
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        properties.add("services.registration.url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Autowired
    private RegistrationClient client;

    @Autowired
    private EventController controller;

    @Autowired
    private EventRepository events;

    @Autowired
    private EventCategoryRepository categories;

    @Test
    void timeoutFallbackOpenCircuitAndRecover() throws Exception {
        // Warm up Feign before measuring the delayed response.
        mode.set(2);
        assertThat(client.summary(8L, "Bearer test").participants()).isZero();
        calls.set(0);
        mode.set(0);
        long start = System.nanoTime();
        assertThat(client.summary(8L, "Bearer test")).isNull();
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(4500);
        mode.set(1);
        assertThat(client.summary(8L, "Bearer test")).isNull();
        assertThat(client.summary(8L, "Bearer test")).isNull();
        int beforeOpenCall = calls.get();
        assertThat(beforeOpenCall).isEqualTo(3);
        assertThat(client.summary(8L, "Bearer test")).isNull();
        assertThat(calls.get()).isEqualTo(beforeOpenCall);
        mode.set(2);
        Thread.sleep(5300);
        assertThat(client.summary(8L, "Bearer test").participants()).isZero();

        Event event = new Event();
        event.setTitre("Resilience test");
        event.setLieu("Test campus");
        event.setDateEvenement(LocalDateTime.of(2026, 12, 23, 12, 0));
        event.setCapaciteMax(2);
        event.setCategory(categories.save(new EventCategory("Resilience test")));
        Long id = events.save(event).getId();
        mode.set(1);
        assertThat(controller.getById(id).titre()).isEqualTo("Resilience test");
        var statistics = controller.statistics(id, "Bearer test");
        assertThat(statistics.event().id()).isEqualTo(id);
        assertThat(statistics.statisticsAvailable()).isFalse();
        assertThat(statistics.participants()).isNull();
        assertThat(statistics.placesRestantes()).isNull();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) server.stop(0);
        executor.shutdownNow();
    }
}
