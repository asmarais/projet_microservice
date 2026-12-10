package org.example.achat.payment.api;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.example.achat.payment.api.dto.SettlementRequest;
import org.example.achat.payment.api.dto.SettlementResponse;
import org.example.achat.payment.application.SettlementApplicationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/reglements")
@Tag(name = "Settlements", description = "Settlement CRUD and reporting operations")
public class SettlementController {

    private final SettlementApplicationService service;

    public SettlementController(SettlementApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "List all settlements")
    @GetMapping
    public List<SettlementResponse> findAll() {
        return service.findAll();
    }

    @Operation(summary = "Get a settlement by identifier")
    @GetMapping("/{reglementId}")
    public SettlementResponse findById(@PathVariable Long reglementId) {
        return service.findById(reglementId);
    }

    @Operation(summary = "Create a settlement")
    @PostMapping
    public ResponseEntity<SettlementResponse> create(@Valid @RequestBody SettlementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @Operation(summary = "Update a settlement")
    @PutMapping("/{reglementId}")
    public SettlementResponse update(
            @PathVariable Long reglementId,
            @Valid @RequestBody SettlementRequest request) {
        return service.update(reglementId, request);
    }

    @Operation(summary = "Delete a settlement")
    @DeleteMapping("/{reglementId}")
    public ResponseEntity<Void> delete(@PathVariable Long reglementId) {
        service.delete(reglementId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "List settlements of an invoice")
    @GetMapping("/facture/{factureId}")
    public List<SettlementResponse> findByInvoice(@PathVariable Long factureId) {
        return service.findByInvoice(factureId);
    }

    @Operation(summary = "Compute collected revenue for a period")
    @GetMapping("/revenue")
    public float revenue(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return service.getRevenue(startDate, endDate);
    }
}
