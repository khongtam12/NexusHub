package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.service.AuthenticationService;
import iuh.fit.identityservice.service.PasswordResetService;
import iuh.fit.identityservice.util.CookieUtil;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthErrorContractTest {
    private final AuthenticationService service = mock(AuthenticationService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new AuthController(service, mock(PasswordResetService.class), mock(CookieUtil.class))).build();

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
}
