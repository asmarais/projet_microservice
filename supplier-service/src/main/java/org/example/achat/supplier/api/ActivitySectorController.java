package org.example.achat.supplier.api;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.example.achat.supplier.api.dto.ActivitySectorRequest;
import org.example.achat.supplier.api.dto.ActivitySectorResponse;
import org.example.achat.supplier.application.SupplierApplicationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/secteurs-activite")
@Tag(name = "Activity sectors", description = "Activity sector CRUD operations")
public class ActivitySectorController {

    private final SupplierApplicationService service;

    public ActivitySectorController(SupplierApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "List all activity sectors")
    @GetMapping
    public List<ActivitySectorResponse> findAll() {
        return service.findAllSectors();
    }

    @Operation(summary = "Get an activity sector by identifier")
    @GetMapping("/{secteurActiviteId}")
    public ActivitySectorResponse findById(@PathVariable Long secteurActiviteId) {
        return service.findSector(secteurActiviteId);
    }

    @Operation(summary = "Create an activity sector")
    @PostMapping
    public ResponseEntity<ActivitySectorResponse> create(
            @Valid @RequestBody ActivitySectorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createSector(request));
    }

    @Operation(summary = "Update an activity sector")
    @PutMapping("/{secteurActiviteId}")
    public ActivitySectorResponse update(
            @PathVariable Long secteurActiviteId,
            @Valid @RequestBody ActivitySectorRequest request) {
        return service.updateSector(secteurActiviteId, request);
    }

    @Operation(summary = "Delete an activity sector")
    @DeleteMapping("/{secteurActiviteId}")
    public ResponseEntity<Void> delete(@PathVariable Long secteurActiviteId) {
        service.deleteSector(secteurActiviteId);
        return ResponseEntity.noContent().build();
    }
}
