package iuh.fit.identityservice.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalErrorContractTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void preservesClientStatusWithoutExposingExceptionReason() {
        var response = handler.handlingResponseStatus(new ResponseStatusException(HttpStatus.NOT_FOUND, "SQLSTATE secret"));
        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(response.getBody()).containsEntry("code", "REQUEST_REJECTED").containsKey("traceId");
        assertThat(response.getBody().get("message")).doesNotContain("SQLSTATE", "secret");
    }

    @Test
    void serviceErrorDoesNotExposeExceptionReason() {
        var response = handler.handlingResponseStatus(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "internal host"));
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).containsEntry("code", "INTERNAL_ERROR");
        assertThat(response.getBody().get("message")).doesNotContain("internal host");
    }
}
