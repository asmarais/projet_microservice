package org.example.achat.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.example.achat.payment.api.dto.InvoiceEligibilityResponse;
import org.example.achat.payment.api.dto.InvoiceTotalResponse;
import org.example.achat.payment.infrastructure.client.InvoiceClient;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "CONFIG_SERVER_IMPORT=optional:configserver:http://localhost:8888",
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:payment_runtime;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "resilience4j.retry.instances.procurementService.max-attempts=3",
        "resilience4j.retry.instances.procurementService.wait-duration=500ms",
        "resilience4j.retry.instances.procurementService.retry-exceptions[0]=feign.FeignException$FeignServerException",
        "resilience4j.retry.instances.procurementService.retry-exceptions[1]=feign.RetryableException",
        "resilience4j.retry.instances.procurementService.ignore-exceptions[0]=feign.FeignException$FeignClientException",
        "resilience4j.ratelimiter.instances.procurementService.limit-for-period=5",
        "resilience4j.ratelimiter.instances.procurementService.limit-refresh-period=1s",
        "resilience4j.ratelimiter.instances.procurementService.timeout-duration=100ms",
        "resilience4j.circuitbreaker.instances.procurementService.sliding-window-type=COUNT_BASED",
        "resilience4j.circuitbreaker.instances.procurementService.sliding-window-size=10",
        "resilience4j.circuitbreaker.instances.procurementService.minimum-number-of-calls=5",
        "resilience4j.circuitbreaker.instances.procurementService.failure-rate-threshold=50",
        "resilience4j.circuitbreaker.instances.procurementService.wait-duration-in-open-state=5s",
        "resilience4j.circuitbreaker.instances.procurementService.permitted-number-of-calls-in-half-open-state=2"
})
class PaymentRuntimeEndpointTest {

    @MockitoBean
    private InvoiceClient invoiceClient;

    @Autowired
    private Environment environment;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RateLimiterRegistry rateLimiterRegistry;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void settlementEndpointsRespondOverEmbeddedServer() throws Exception {
        when(invoiceClient.getPaymentEligibility(9L))
                .thenReturn(new InvoiceEligibilityResponse(9L, true, null));
        when(invoiceClient.getInvoiceTotal("2026-06-01", "2026-06-30"))
                .thenReturn(new InvoiceTotalResponse(25.0f));

        HttpResponse<String> created = request("POST", "/reglements",
                "{\"montantPaye\":12.5,\"montantRestant\":2.5,\"payee\":false,"
                        + "\"dateReglement\":\"2026-06-05\",\"factureId\":9}");
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode settlement = objectMapper.readTree(created.body());
        long settlementId = settlement.get("idReglement").asLong();

        assertThat(request("GET", "/reglements", null).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/reglements/" + settlementId, null).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/reglements/facture/9", null).statusCode()).isEqualTo(200);
        assertThat(request("PUT", "/reglements/" + settlementId,
                "{\"montantPaye\":13.5,\"montantRestant\":1.5,\"payee\":true,"
                        + "\"dateReglement\":\"2026-06-06\",\"factureId\":9}").statusCode()).isEqualTo(200);
        assertThat(request("GET", "/reglements/revenue?startDate=2026-06-01&endDate=2026-06-30", null)
                .statusCode()).isEqualTo(200);
        assertThat(request("GET",
                "/internal/v1/settlements/revenue?startDate=2026-06-01&endDate=2026-06-30", null)
                .statusCode()).isEqualTo(200);
        HttpResponse<String> recoveryRate = request(
                "GET", "/facture/pourcentageRecouvrement/2026-06-01/2026-06-30", null);
        assertThat(recoveryRate.statusCode()).isEqualTo(200);
        assertThat(Float.parseFloat(recoveryRate.body())).isBetween(53.9f, 54.1f);
        assertThat(request("DELETE", "/reglements/" + settlementId, null).statusCode()).isEqualTo(204);
    }

    @Test
    void rejectsArchivedInvoiceAndUnavailableProcurement() throws Exception {
        when(invoiceClient.getPaymentEligibility(10L))
                .thenReturn(new InvoiceEligibilityResponse(10L, false, "INVOICE_ARCHIVED"));
        HttpResponse<String> archived = request("POST", "/reglements",
                "{\"montantPaye\":1,\"montantRestant\":0,\"payee\":true,"
                        + "\"dateReglement\":\"2026-06-05\",\"factureId\":10}");
        assertThat(archived.statusCode()).isEqualTo(409);

        when(invoiceClient.getPaymentEligibility(12L)).thenThrow(feign.FeignException.errorStatus(
                "InvoiceClient#getPaymentEligibility",
                feign.Response.builder()
                        .status(404)
                        .request(feign.Request.create(
                                feign.Request.HttpMethod.GET,
                                "/internal/v1/invoices/12/payment-eligibility",
                                java.util.Map.of(),
                                null,
                                java.nio.charset.StandardCharsets.UTF_8,
                                null))
                        .headers(java.util.Map.of())
                        .build()));
        HttpResponse<String> missing = request("POST", "/reglements",
                "{\"montantPaye\":1,\"montantRestant\":0,\"payee\":true,"
                        + "\"dateReglement\":\"2026-06-05\",\"factureId\":12}");
        assertThat(missing.statusCode()).isEqualTo(404);
        verify(invoiceClient, times(1)).getPaymentEligibility(12L);

        when(invoiceClient.getPaymentEligibility(11L)).thenThrow(feign.FeignException.errorStatus(
                "InvoiceClient#getPaymentEligibility",
                feign.Response.builder()
                        .status(503)
                        .request(feign.Request.create(
                                feign.Request.HttpMethod.GET,
                                "/internal/v1/invoices/11/payment-eligibility",
                                java.util.Map.of(),
                                null,
                                java.nio.charset.StandardCharsets.UTF_8,
                                null))
                        .headers(java.util.Map.of())
                        .build()));
        HttpResponse<String> unavailable = request("POST", "/reglements",
                "{\"montantPaye\":1,\"montantRestant\":0,\"payee\":true,"
                        + "\"dateReglement\":\"2026-06-05\",\"factureId\":11}");
        assertThat(unavailable.statusCode()).isEqualTo(503);
        verify(invoiceClient, times(3)).getPaymentEligibility(11L);
    }

    @Test
    void mapsOpenCircuitToUnavailableWithoutCallingProcurement() throws Exception {
        var circuitBreaker = circuitBreakerRegistry.circuitBreaker("procurementService");
        circuitBreaker.transitionToOpenState();
        try {
            HttpResponse<String> response = request("POST", "/reglements",
                    "{\"montantPaye\":1,\"montantRestant\":0,\"payee\":true,"
                            + "\"dateReglement\":\"2026-06-05\",\"factureId\":13}");
            assertThat(response.statusCode()).isEqualTo(503);
            verify(invoiceClient, times(0)).getPaymentEligibility(13L);
        } finally {
            circuitBreaker.transitionToClosedState();
        }
    }

    @Test
    void mapsRateLimitRejectionToUnavailableWithoutCallingProcurement() throws Exception {
        // Replace the shared limiter with one whose single permit is consumed for
        // an hour. This avoids racing the one-second window used in production.
        RateLimiterConfig blockingConfig = RateLimiterConfig.custom()
                .limitForPeriod(1)
                .limitRefreshPeriod(Duration.ofHours(1))
                .timeoutDuration(Duration.ofMillis(100))
                .build();
        rateLimiterRegistry.remove("procurementService");
        RateLimiter blockingLimiter =
                rateLimiterRegistry.rateLimiter("procurementService", blockingConfig);
        assertThat(blockingLimiter.acquirePermission()).isTrue();
        try {
            HttpResponse<String> response = request("POST", "/reglements",
                    "{\"montantPaye\":1,\"montantRestant\":0,\"payee\":true,"
                            + "\"dateReglement\":\"2026-06-05\",\"factureId\":14}");
            assertThat(response.statusCode()).isEqualTo(503);
            verify(invoiceClient, times(0)).getPaymentEligibility(14L);
        } finally {
            // Drop the blocking instance so the configured limiter is recreated
            // for the remaining tests.
            rateLimiterRegistry.remove("procurementService");
        }
    }

    private HttpResponse<String> request(String method, String path, String body) throws Exception {
        int port = Integer.parseInt(environment.getProperty("local.server.port"));
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path));
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
