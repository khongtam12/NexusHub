package iuh.fit.knowledgeservice.config;

import iuh.fit.knowledgeservice.service.plan.PlanEntitlementGuard;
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
    private static final String PUBLIC_PREFIX = "/api/v1/knowledge/public/";
    private final ObjectProvider<PlanEntitlementGuard> guardProvider;

    public PlanEntitlementWebConfig(ObjectProvider<PlanEntitlementGuard> guardProvider) {
        this.guardProvider = guardProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new KnowledgePlanInterceptor(guardProvider::getObject))
                .addPathPatterns("/api/v1/knowledge/**");
    }

    static record KnowledgePlanInterceptor(Supplier<PlanEntitlementGuard> guardSupplier) implements HandlerInterceptor {
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {

            if (HttpMethod.OPTIONS.matches(request.getMethod())) {
                return true;
            }
            String uri = request.getRequestURI();
            boolean publicHelpCenter = uri.startsWith(PUBLIC_PREFIX)
                    || uri.startsWith("/api/v1/knowledge/helpcenter/");
            String tenantId = publicHelpCenter && uri.startsWith(PUBLIC_PREFIX)
                    ? tenantFromPublicPath(uri)
                    : request.getHeader("X-Tenant-Id");
            if (tenantId == null || tenantId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Tenant-Id is required");
            }
            guardSupplier.get().requireFeature(tenantId,
                    publicHelpCenter ? "PUBLIC_HELP_CENTER" : "KNOWLEDGE_BASE");
            return true;
        }

        private static String tenantFromPublicPath(String uri) {
            String remaining = uri.substring(PUBLIC_PREFIX.length());
            int slash = remaining.indexOf('/');
            return slash >= 0 ? remaining.substring(0, slash) : remaining;
        }
    }
}
