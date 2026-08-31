package iuh.fit.taxonomyservice.controller;

import iuh.fit.taxonomyservice.dto.request.CreateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.request.UpdateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.service.AttributeDefinitionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/attribute-definitions")
public class AttributeDefinitionController {
    private final AttributeDefinitionService attributeDefinitionService;

    public AttributeDefinitionController(AttributeDefinitionService attributeDefinitionService) {
        this.attributeDefinitionService = attributeDefinitionService;
    }

    @PostMapping
    public ResponseEntity<AttributeDefinitionResponse> createAttributeDefinition(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody CreateAttributeDefinitionRequest request) {
        return ResponseEntity.ok(attributeDefinitionService.createAttributeDefinition(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<List<AttributeDefinitionResponse>> listAttributeDefinitions(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam EntityType entityType,
            @RequestParam(defaultValue = "false") boolean includeArchived) {
        return ResponseEntity.ok(attributeDefinitionService.listAttributeDefinitions(tenantId, entityType, includeArchived));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<AttributeDefinitionResponse> updateAttributeDefinition(
            @RequestHeader("X-Tenant-Id") String tenantId, @PathVariable String id,
            @RequestBody UpdateAttributeDefinitionRequest request) {
        AttributeDefinitionResponse response = attributeDefinitionService.updateAttributeDefinition(tenantId, id, request);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAttributeDefinition(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        boolean deleted = attributeDefinitionService.deleteAttributeDefinition(tenantId, id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
