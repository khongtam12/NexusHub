package iuh.fit.identityservice.exception;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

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

    @Test
    void validationErrorsReturnAllFieldMessagesWithoutFallingBackToInvalidKey() throws NoSuchMethodException {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new AuthenticationRequest(), "authenticationRequest");
        binding.addError(new FieldError("authenticationRequest", "email", "INVALID_EMAIL"));
        binding.addError(new FieldError("authenticationRequest", "password", "PASSWORD_REQUIRED"));

        MethodParameter param = new MethodParameter(
                GlobalErrorContractTest.class.getDeclaredMethod("sampleMethod", AuthenticationRequest.class), 0);
        var response = handler.handlingValidation(new MethodArgumentNotValidException(param, binding));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).containsEntry("code", "INVALID_EMAIL");
        assertThat(response.getBody()).containsEntry("message", ErrorCode.INVALID_EMAIL.getMessage());
        assertThat(response.getBody()).containsKey("traceId");
        @SuppressWarnings("unchecked")
        Map<String, String> fieldErrors = (Map<String, String>) response.getBody().get("fieldErrors");
        assertThat(fieldErrors)
                .containsEntry("email", ErrorCode.INVALID_EMAIL.getMessage())
                .containsEntry("password", ErrorCode.PASSWORD_REQUIRED.getMessage());
    }

    @SuppressWarnings("unused")
    private void sampleMethod(AuthenticationRequest request) {
    }
}
