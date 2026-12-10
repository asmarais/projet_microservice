package org.example.achat.payment.api;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.example.achat.payment.application.SettlementApplicationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/internal/v1/settlements")
@Tag(name = "Internal settlements", description = "Service-to-service settlement queries")
public class InternalSettlementController {

    private final SettlementApplicationService service;

    public InternalSettlementController(SettlementApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "Get collected revenue for a period (internal)")
    @GetMapping("/revenue")
    public float revenue(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return service.getRevenue(startDate, endDate);
    }
}
