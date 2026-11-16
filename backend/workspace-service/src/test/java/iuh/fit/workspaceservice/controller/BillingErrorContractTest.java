package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BillingErrorContractTest {
    @RestController
    static class FailingController {
        @GetMapping("/test-provider-error")
        public void providerError() {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "APIPAY_CHECKOUT_FAILED: secret upstream host");
        }
        @GetMapping("/test-other-error")
        public void unexpectedServiceError() {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "SQLSTATE secret database");
        }
    }

    @Test
    void providerCodeIsPreservedButDetailsAreHidden() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/test-provider-error"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("APIPAY_CHECKOUT_FAILED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(content().string(not(containsString("secret upstream host"))));
        mvc.perform(get("/test-other-error"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("SQLSTATE"))));
    }
}
