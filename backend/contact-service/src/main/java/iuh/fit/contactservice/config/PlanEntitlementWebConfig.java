package iuh.fit.contactservice.config;

import iuh.fit.contactservice.service.plan.PlanEntitlementGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.function.Supplier;

@Configuration
public class PlanEntitlementWebConfig implements WebMvcConfigurer {
    private final ObjectProvider<PlanEntitlementGuard> guardProvider;

    public PlanEntitlementWebConfig(ObjectProvider<PlanEntitlementGuard> guardProvider) {
        this.guardProvider = guardProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ContactPlanInterceptor(guardProvider::getObject))
                .addPathPatterns("/api/v1/contacts/**", "/api/v1/companies/**", "/api/v1/segments/**")
                .excludePathPatterns("/api/v1/contacts/public/**", "/api/v1/contacts/batch",
                        "/api/v1/contacts/lookup", "/api/v1/contacts/get-or-create-email");
    }

    static record ContactPlanInterceptor(Supplier<PlanEntitlementGuard> guardSupplier) implements HandlerInterceptor {
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (HttpMethod.OPTIONS.matches(request.getMethod())) {
                return true;
            }
            String tenantId = request.getHeader("X-Tenant-Id");
            if (tenantId == null || tenantId.isBlank())
                tenantId = request.getParameter("tenantId");
            if (tenantId == null || tenantId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Tenant-Id is required");
            }
            guardSupplier.get().requireContactManagement(tenantId);
            return true;
        }
    }
}
