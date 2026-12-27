package campuslife.com.ms_event_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

/** Enforces administrator authorization for writes, including direct service calls. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class WriteAccessFilter extends OncePerRequestFilter {
    private final ObjectMapper mapper;
    private final String secret;

    public WriteAccessFilter(ObjectMapper mapper, @Value("${JWT_SECRET:}") String secret) {
        this.mapper = mapper;
        this.secret = secret;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return request.getMethod().equals("OPTIONS") || path.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            String authorization = request.getHeader("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                reject(response, 401, "Authentication required");
                return;
            }
            Map<String, Object> claims = verify(authorization.substring(7));
            if (!"ADMIN".equals(claims.get("role"))
                    && !request.getMethod().equals("GET") && !request.getMethod().equals("HEAD")) {
                reject(response, 403, "Administrator role required");
                return;
            }
        } catch (Exception invalid) {
            reject(response, 401, "Invalid or expired access token");
            return;
        }
        chain.doFilter(request, response);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> verify(String token) throws Exception {
        String[] parts = token.split("\\.");
        if (parts.length != 3 || secret.length() < 32) throw new IllegalArgumentException();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        if (!MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(parts[2]))) throw new IllegalArgumentException();
        Map<String, Object> header = mapper.readValue(Base64.getUrlDecoder().decode(parts[0]), Map.class);
        Map<String, Object> claims = mapper.readValue(Base64.getUrlDecoder().decode(parts[1]), Map.class);
        if (!"HS256".equals(header.get("alg")) || !"campuslife".equals(claims.get("iss"))
                || !(claims.get("exp") instanceof Number exp) || exp.longValue() <= Instant.now().getEpochSecond()
                || claims.get("sub") == null || !Set.of("ADMIN", "STUDENT").contains(claims.get("role"))) {
            throw new IllegalArgumentException();
        }
        return claims;
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(), Map.of("statusCode", status, "message", message));
    }
}
