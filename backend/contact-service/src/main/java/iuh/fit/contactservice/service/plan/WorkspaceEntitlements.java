package iuh.fit.contactservice.service.plan;

import java.util.Map;

public record WorkspaceEntitlements(String planCode, int planVersion, Map<String, Boolean> features) {
}
