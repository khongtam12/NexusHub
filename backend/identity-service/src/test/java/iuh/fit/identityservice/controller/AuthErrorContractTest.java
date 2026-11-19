package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.exception.GlobalExceptionHandler;
import iuh.fit.identityservice.service.AuthenticationService;
import iuh.fit.identityservice.service.PasswordResetService;
import iuh.fit.identityservice.util.CookieUtil;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthErrorContractTest {
    private final AuthenticationService service = mock(AuthenticationService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new AuthController(service, mock(PasswordResetService.class), mock(CookieUtil.class)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void missingTokenReturnsStructuredUnauthorizedError() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void loginRateLimitRetainsStatusAndReturnsErrorCode() throws Exception {
        when(service.authenticate(any(), any())).thenThrow(new AppException(ErrorCode.TOO_MANY_ATTEMPTS));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"test@example.com\",\"password\":\"test\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void loginRejectsBlankEmailAndPasswordWithFieldErrorsBeforeAuthenticating() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"   \",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").value(ErrorCode.EMAIL_REQUIRED.getMessage()))
                .andExpect(jsonPath("$.fieldErrors.password").value(ErrorCode.PASSWORD_REQUIRED.getMessage()))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        verify(service, never()).authenticate(any(), any());
    }

    @Test
    void loginRejectsMalformedEmailWithFieldErrorBeforeAuthenticating() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"))
                .andExpect(jsonPath("$.message").value(ErrorCode.INVALID_EMAIL.getMessage()))
                .andExpect(jsonPath("$.fieldErrors.email").value(ErrorCode.INVALID_EMAIL.getMessage()))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        verify(service, never()).authenticate(any(), any());
    }

    @Test
    void loginTrimsEmailBeforeAuthenticating() throws Exception {
        when(service.authenticate(any(AuthenticationRequest.class), any()))
                .thenReturn(AuthenticationResponse.builder()
                        .userId("u-1")
                        .token("access")
                        .refreshToken("refresh")
                        .authenticated(true)
                        .build());

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"  agent@nexushub.io  \",\"password\":\"test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authenticated").value(true));

        verify(service).authenticate(argThat(req -> "agent@nexushub.io".equals(req.getEmail())), any());
    }
}
