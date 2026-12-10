package org.example.achat.user.api;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.example.achat.user.api.dto.OperatorRequest;
import org.example.achat.user.api.dto.OperatorResponse;
import org.example.achat.user.application.OperatorApplicationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/operateurs")
@Tag(name = "Operators", description = "Operator profile CRUD operations")
public class OperatorController {

    private final OperatorApplicationService service;

    public OperatorController(OperatorApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "List all operators")
    @GetMapping
    public List<OperatorResponse> findAll() {
        return service.findAll();
    }

    @Operation(summary = "Get an operator by identifier")
    @GetMapping("/{operateurId}")
    public OperatorResponse findById(@PathVariable Long operateurId) {
        return service.findById(operateurId);
    }

    @Operation(summary = "Create an operator")
    @PostMapping
    public ResponseEntity<OperatorResponse> create(@Valid @RequestBody OperatorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @Operation(summary = "Update an operator")
    @PutMapping("/{operateurId}")
    public OperatorResponse update(
            @PathVariable Long operateurId,
            @Valid @RequestBody OperatorRequest request) {
        return service.update(operateurId, request);
    }

    @Operation(summary = "Delete an operator")
    @DeleteMapping("/{operateurId}")
    public ResponseEntity<Void> delete(@PathVariable Long operateurId) {
        service.delete(operateurId);
        return ResponseEntity.noContent().build();
    }
}
