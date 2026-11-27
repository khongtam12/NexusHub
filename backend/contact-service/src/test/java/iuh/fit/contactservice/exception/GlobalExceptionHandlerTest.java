package iuh.fit.contactservice.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unavailablePlanHidesInternalReasonAndKeepsCode() {
        var response = handler.handleExpected(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "PLAN_ENTITLEMENTS_UNAVAILABLE: workspace-service returned 503"));
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).containsEntry("code", "PLAN_ENTITLEMENTS_UNAVAILABLE")
                .containsKey("traceId");
        assertThat(response.getBody().get("message")).doesNotContain("workspace-service");
    }

    @Test
    void planUpgradeKeepsBusinessCode() {
        var response = handler.handleExpected(new ResponseStatusException(HttpStatus.FORBIDDEN,
                "PLAN_UPGRADE_REQUIRED: CONTACT_MANAGEMENT is not included in plan ESSENTIAL"));
        assertThat(response.getBody()).containsEntry("code", "PLAN_UPGRADE_REQUIRED");
    }
}
