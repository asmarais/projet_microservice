package org.example.achat.supplier.api;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.example.achat.supplier.api.dto.SupplierRequest;
import org.example.achat.supplier.api.dto.SupplierResponse;
import org.example.achat.supplier.application.SupplierApplicationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/fournisseurs")
@Tag(name = "Suppliers", description = "Supplier CRUD operations")
public class SupplierController {

    private final SupplierApplicationService service;

    public SupplierController(SupplierApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "List all suppliers")
    @GetMapping
    public List<SupplierResponse> findAll() {
        return service.findAllSuppliers();
    }

    @Operation(summary = "Get a supplier by identifier")
    @GetMapping("/{fournisseurId}")
    public SupplierResponse findById(@PathVariable Long fournisseurId) {
        return service.findSupplier(fournisseurId);
    }

    @Operation(summary = "Create a supplier")
    @PostMapping
    public ResponseEntity<SupplierResponse> create(@Valid @RequestBody SupplierRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createSupplier(request));
    }

    @Operation(summary = "Update a supplier")
    @PutMapping("/{fournisseurId}")
    public SupplierResponse update(
            @PathVariable Long fournisseurId,
            @Valid @RequestBody SupplierRequest request) {
        return service.updateSupplier(fournisseurId, request);
    }

    @Operation(summary = "Delete a supplier")
    @DeleteMapping("/{fournisseurId}")
    public ResponseEntity<Void> delete(@PathVariable Long fournisseurId) {
        service.deleteSupplier(fournisseurId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Assign an activity sector to a supplier")
    @PutMapping("/{fournisseurId}/secteurs-activite/{secteurActiviteId}")
    public SupplierResponse assignSector(
            @PathVariable Long fournisseurId,
            @PathVariable Long secteurActiviteId) {
        return service.assignSector(fournisseurId, secteurActiviteId);
    }
}
