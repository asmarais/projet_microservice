package org.example.achat.procurement.application;

import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExternalReferenceFallbacksTest {

    @Test
    void mapsNotFoundToMissingReference() {
        assertThatThrownBy(() -> ExternalReferenceFallbacks.referenceFallback(
                "product", "Produit", 404L, feignFailure(404)))
                .isInstanceOf(ExternalReferenceNotFoundException.class)
                .hasMessage("Produit not found with id: 404");
    }

    @Test
    void mapsOtherBusinessErrorsToRejectionWithoutRetry() {
        assertThatThrownBy(() -> ExternalReferenceFallbacks.referenceFallback(
                "supplier", "Fournisseur", 7L, feignFailure(400)))
                .isInstanceOf(ExternalReferenceRejectedException.class)
                .hasMessage("supplier service rejected the Fournisseur reference with id: 7")
                .hasCauseInstanceOf(FeignException.class);
    }

    @Test
    void mapsOutagesAndPolicyFailuresToUnavailable() {
        assertThatThrownBy(() -> ExternalReferenceFallbacks.referenceFallback(
                "user", "Operateur", 3L, feignFailure(503)))
                .isInstanceOf(DependencyUnavailableException.class)
                .hasMessage("user service is unavailable");

        assertThatThrownBy(() -> ExternalReferenceFallbacks.referenceFallback(
                "user", "Operateur", 3L, new IllegalStateException("open circuit")))
                .isInstanceOf(DependencyUnavailableException.class)
                .hasMessage("user service is unavailable");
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
