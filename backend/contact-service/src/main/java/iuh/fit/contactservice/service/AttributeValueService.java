package iuh.fit.contactservice.service;

import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.response.AttributeDefinitionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Validate + merge custom attribute value cho ca Contact va Company - dung chung
 * vi logic hoan toan giong nhau, chi khac entityType truyen vao taxonomy-service.
 */
@Component
@RequiredArgsConstructor
public class AttributeValueService {
    private final TaxonomyServiceClient taxonomyServiceClient;

    public void applyUpdates(String tenantId, String entityType,
            Map<String, Object> current, Map<String, Object> incoming) {
        List<AttributeDefinitionResponse> definitions =
                taxonomyServiceClient.listAttributeDefinitions(tenantId, entityType, false);
        Map<String, AttributeDefinitionResponse> byKey = definitions.stream()
                .collect(Collectors.toMap(AttributeDefinitionResponse::getKey, d -> d));

        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, Object> entry : incoming.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                current.remove(key);
                continue;
            }
            AttributeDefinitionResponse def = byKey.get(key);
            if (def == null) {
                errors.add("Unknown attribute key: " + key);
                continue;
            }
            if (!matchesDataType(value, def.getDataType())) {
                errors.add("Attribute '" + key + "' expects " + def.getDataType() + " but got: " + value);
                continue;
            }
            current.put(key, value);
        }
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        }
    }

    private boolean matchesDataType(Object value, String dataType) {
        return switch (dataType) {
            case "STRING" -> value instanceof String;
            case "NUMBER" -> value instanceof Number;
            case "BOOLEAN" -> value instanceof Boolean;
            case "DATE" -> value instanceof String s && isValidIsoDate(s);
            default -> false;
        };
    }

    private boolean isValidIsoDate(String s) {
        try {
            LocalDate.parse(s);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
