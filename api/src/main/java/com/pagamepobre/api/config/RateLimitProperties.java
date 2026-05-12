package com.pagamepobre.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
    TierConfig authStrict,
    TierConfig join,
    TierConfig write,
    TierConfig read,
    TierConfig health
) {
    public record TierConfig(int capacity, int refillPerMinute) {}
}
