package org.example.achat.inventory.infrastructure.resilience;

import feign.FeignException;
import feign.Request;
import feign.Response;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemoteCallExecutorTest {

    @Test
    void returnsSuccessfulRemoteCall() {
        RemoteCallExecutor executor = executor(retryConfig(), CircuitBreakerConfig.ofDefaults(), limiterConfig());

        assertThat(executor.execute("remote", () -> "response")).isEqualTo("response");
    }

    @Test
    void retriesServerFailuresThreeTimesWithConfiguredDelay() {
        RemoteCallExecutor executor = executor(retryConfig(), CircuitBreakerConfig.ofDefaults(), limiterConfig());
        List<Long> attemptTimes = new ArrayList<>();

        assertThatThrownBy(() -> executor.execute("remote", () -> {
            attemptTimes.add(System.nanoTime());
            throw serverFailure();
        })).isInstanceOf(FeignException.class);

        assertThat(attemptTimes).hasSize(3);
        for (int i = 1; i < attemptTimes.size(); i++) {
            long intervalMillis = TimeUnit.NANOSECONDS.toMillis(attemptTimes.get(i) - attemptTimes.get(i - 1));
            assertThat(intervalMillis).isBetween(450L, 1500L);
        }
    }

    @Test
    void rejectsCallsAfterFiveRequestsInOneRefreshPeriod() {
        RemoteCallExecutor executor = executor(retryConfig(), CircuitBreakerConfig.ofDefaults(), limiterConfig());

        for (int i = 0; i < 5; i++) {
            assertThat(executor.execute("remote", () -> "response")).isEqualTo("response");
        }

        assertThatThrownBy(() -> executor.execute("remote", () -> "unexpected"))
                .isInstanceOf(RequestNotPermitted.class);
    }

    @Test
    void doesNotRetryBusinessErrors() {
        RemoteCallExecutor executor = executor(retryConfig(), CircuitBreakerConfig.ofDefaults(), limiterConfig());
        int[] attempts = {0};

        assertThatThrownBy(() -> executor.execute("remote", () -> {
            attempts[0]++;
            throw feignFailure(400);
        })).isInstanceOf(FeignException.class);

        assertThat(attempts[0]).isEqualTo(1);
    }

    @Test
    void invokesFallbackOnceAfterTerminalFailure() {
        RemoteCallExecutor executor = executor(retryConfig(), CircuitBreakerConfig.ofDefaults(), limiterConfig());
        int[] attempts = {0};
        int[] fallbacks = {0};

        assertThatThrownBy(() -> executor.execute(
                "remote",
                () -> {
                    attempts[0]++;
                    throw serverFailure();
                },
                failure -> {
                    fallbacks[0]++;
                    throw new IllegalStateException("fallback used", failure);
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("fallback used")
                .hasCauseInstanceOf(FeignException.class);

        assertThat(attempts[0]).isEqualTo(3);
        assertThat(fallbacks[0]).isEqualTo(1);
    }

    @Test
    void opensCircuitAndAllowsSuccessfulCallAfterOpenWait() throws InterruptedException {
        RetryConfig noRetry = RetryConfig.custom().maxAttempts(1).build();
        CircuitBreakerConfig circuitConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(2)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofMillis(100))
                .permittedNumberOfCallsInHalfOpenState(1)
                .recordExceptions(IllegalStateException.class)
                .build();
        CircuitBreakerRegistry circuitRegistry = CircuitBreakerRegistry.of(circuitConfig);
        RemoteCallExecutor executor = new RemoteCallExecutor(
                circuitRegistry,
                RateLimiterRegistry.of(RateLimiterConfig.custom()
                        .limitForPeriod(10)
                        .limitRefreshPeriod(Duration.ofSeconds(1))
                        .timeoutDuration(Duration.ZERO)
                        .build()),
                RetryRegistry.of(noRetry));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> executor.execute("remote", () -> {
                throw new IllegalStateException("downstream failure");
            })).isInstanceOf(IllegalStateException.class);
        }
        assertThat(circuitRegistry.circuitBreaker("remote").getState().name()).isEqualTo("OPEN");
        assertThatThrownBy(() -> executor.execute("remote", () -> "unexpected"))
                .isInstanceOf(CallNotPermittedException.class);

        Thread.sleep(150);
        assertThat(executor.execute("remote", () -> "recovered")).isEqualTo("recovered");
        assertThat(circuitRegistry.circuitBreaker("remote").getState().name()).isEqualTo("CLOSED");
    }

    private static RemoteCallExecutor executor(
            RetryConfig retryConfig,
            CircuitBreakerConfig circuitBreakerConfig,
            RateLimiterConfig rateLimiterConfig) {
        return new RemoteCallExecutor(
                CircuitBreakerRegistry.of(circuitBreakerConfig),
                RateLimiterRegistry.of(rateLimiterConfig),
                RetryRegistry.of(retryConfig));
    }

    private static RetryConfig retryConfig() {
        return RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(500))
                .retryExceptions(FeignException.FeignServerException.class)
                .ignoreExceptions(FeignException.FeignClientException.class)
                .build();
    }

    private static RateLimiterConfig limiterConfig() {
        return RateLimiterConfig.custom()
                .limitForPeriod(5)
                .limitRefreshPeriod(Duration.ofSeconds(1))
                .timeoutDuration(Duration.ofMillis(100))
                .build();
    }

    private static FeignException serverFailure() {
        return feignFailure(503);
    }

    private static FeignException feignFailure(int status) {
        Request request = Request.create(
                Request.HttpMethod.GET,
                "http://service/resource",
                Map.of(),
                null,
                StandardCharsets.UTF_8,
                null);
        Response response = Response.builder()
                .status(status)
                .request(request)
                .headers(Map.of())
                .build();
        return FeignException.errorStatus("remoteCall", response);
    }
}
