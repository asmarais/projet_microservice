package org.example.achat.procurement.infrastructure.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.stereotype.Component;

import java.util.function.Function;
import java.util.function.Supplier;

@Component
public class RemoteCallExecutor {

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RateLimiterRegistry rateLimiterRegistry;
    private final RetryRegistry retryRegistry;

    public RemoteCallExecutor(
            CircuitBreakerRegistry circuitBreakerRegistry,
            RateLimiterRegistry rateLimiterRegistry,
            RetryRegistry retryRegistry) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.rateLimiterRegistry = rateLimiterRegistry;
        this.retryRegistry = retryRegistry;
    }

    public <T> T execute(String dependency, Supplier<T> remoteCall) {
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(dependency);
        Retry retry = retryRegistry.retry(dependency);
        RateLimiter rateLimiter = rateLimiterRegistry.rateLimiter(dependency);
        Supplier<T> rateLimitedCall = RateLimiter.decorateSupplier(rateLimiter, remoteCall);
        Supplier<T> retriedCall = Retry.decorateSupplier(retry, rateLimitedCall);
        return CircuitBreaker.decorateSupplier(circuitBreaker, retriedCall).get();
    }

    /**
     * Executes a protected call and delegates terminal failures to an explicit fallback.
     * The fallback is invoked once, after retry/circuit-breaker/rate-limiter policy handling.
     */
    public <T> T execute(String dependency, Supplier<T> remoteCall, Function<Throwable, T> fallback) {
        try {
            return execute(dependency, remoteCall);
        } catch (RuntimeException failure) {
            return fallback.apply(failure);
        }
    }
}
