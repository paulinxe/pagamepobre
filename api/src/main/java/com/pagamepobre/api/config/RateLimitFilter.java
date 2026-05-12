package com.pagamepobre.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pagamepobre.api.auth.dto.ApiErrorCode;
import com.pagamepobre.api.auth.dto.ApiErrorResponse;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitFilter extends OncePerRequestFilter {

    private enum Tier { AUTH_STRICT, JOIN, WRITE, READ, HEALTH }

    private final RateLimitProperties props;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final ConcurrentHashMap<String, Bucket> BUCKETS = new ConcurrentHashMap<>();

    public static void clearBuckets() {
        BUCKETS.clear();
    }

    public RateLimitFilter(RateLimitProperties props) {
        this.props = props;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        Tier tier = resolveTier(request);
        String ip = extractClientIp(request);
        String bucketKey = ip + ":" + tier.name();

        Bucket bucket = BUCKETS.computeIfAbsent(bucketKey, k -> buildBucket(tier));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1;
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        ApiErrorResponse body = new ApiErrorResponse(
            ApiErrorCode.RATE_LIMIT_EXCEEDED.name(),
            "Too many requests. Please retry after " + retryAfterSeconds + " seconds."
        );
        OBJECT_MAPPER.writeValue(response.getOutputStream(), body);
    }

    private Tier resolveTier(HttpServletRequest req) {
        String method = req.getMethod();
        String uri = req.getRequestURI();

        if ("POST".equals(method) && (uri.equals("/api/v1/register") || uri.equals("/api/v1/refresh"))) {
            return Tier.AUTH_STRICT;
        }
        if ("POST".equals(method) && uri.startsWith("/api/v1/invites/") &&
            (uri.endsWith("/join") || uri.endsWith("/claim"))) {
            return Tier.JOIN;
        }
        if (uri.startsWith("/api/v1/") &&
            ("POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method))) {
            return Tier.WRITE;
        }
        if ("GET".equals(method) && uri.startsWith("/actuator")) {
            return Tier.HEALTH;
        }
        return Tier.READ;
    }

    private Bucket buildBucket(Tier tier) {
        RateLimitProperties.TierConfig cfg = switch (tier) {
            case AUTH_STRICT -> props.authStrict();
            case JOIN        -> props.join();
            case WRITE       -> props.write();
            case READ        -> props.read();
            case HEALTH      -> props.health();
        };
        return Bucket.builder()
            .addLimit(limit -> limit
                .capacity(cfg.capacity())
                .refillGreedy(cfg.refillPerMinute(), Duration.ofMinutes(1)))
            .build();
    }

    private String extractClientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int comma = xff.indexOf(',');
            return (comma >= 0 ? xff.substring(0, comma) : xff).strip();
        }
        return req.getRemoteAddr();
    }
}
