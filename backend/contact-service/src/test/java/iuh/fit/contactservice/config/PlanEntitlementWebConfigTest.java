package iuh.fit.contactservice.config;

import iuh.fit.contactservice.service.plan.PlanEntitlementGuard;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class PlanEntitlementWebConfigTest {

    @Test
    void optionsPreflightDoesNotRequireTenantOrCallEntitlementService() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        var interceptor = new PlanEntitlementWebConfig.ContactPlanInterceptor(() -> guard);
        var request = new MockHttpServletRequest("OPTIONS", "/api/v1/contacts");

        boolean allowed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

        assertThat(allowed).isTrue();
        verifyNoInteractions(guard);
    }
}
