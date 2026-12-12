package iuh.fit.knowledgeservice.config;

import iuh.fit.knowledgeservice.service.plan.PlanEntitlementGuard;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Configuration
public class PlanEntitlementWebConfig implements WebMvcConfigurer {
    private static final String PUBLIC_PREFIX = "/api/v1/knowledge/public/";
    private static final String INTERNAL_PREFIX = "/api/v1/knowledge/internal/";
    private static final Set<String> CLEANUP_ADMIN_ROLES = Set.of("OWNER", "ADMIN", "SUPER_ADMIN", "SYSTEM_ADMIN");

    private static final Pattern CONTENT_ITEM_PATH = Pattern.compile("^/api/v1/knowledge/contents/[^/]+$");
    private static final Pattern CONTENT_FILE_READ_PATH = Pattern.compile(
            "^/api/v1/knowledge/contents/[^/]+/(original-file|original-file-url|pdf-url|versions)$");
    private static final Pattern SOURCE_ITEM_PATH = Pattern.compile("^/api/v1/knowledge/sources/[^/]+$");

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
            // Internal service-to-service endpoints (e.g. billing usage check) are protected separately.
            if (uri.startsWith(INTERNAL_PREFIX)) {
                return true;
            }

            boolean publicHelpCenter = uri.startsWith(PUBLIC_PREFIX)
                    || uri.startsWith("/api/v1/knowledge/helpcenter/");
            String tenantId = publicHelpCenter && uri.startsWith(PUBLIC_PREFIX)
                    ? tenantFromPublicPath(uri)
                    : request.getHeader("X-Tenant-Id");
            if (tenantId == null || tenantId.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Tenant-Id is required");
            }

            if (publicHelpCenter) {
                guardSupplier.get().requireFeature(tenantId, "PUBLIC_HELP_CENTER");
                return true;
            }

            if (isAllowlistedCleanupRoute(request.getMethod(), uri)) {
                boolean expiredRecovery = guardSupplier.get().checkCleanupRouteAccess(tenantId);
                if (expiredRecovery) {
                    requireCleanupAdminRole(request.getHeader("X-User-Role"));
                }
                return true;
            }

            guardSupplier.get().requireFeature(tenantId, "KNOWLEDGE_BASE");
            return true;
        }

        static boolean isAllowlistedCleanupRoute(String method, String uri) {
            if (method == null || uri == null) {
                return false;
            }
            if ("GET".equalsIgnoreCase(method)) {
                return uri.equals("/api/v1/knowledge/sources")
                        || uri.equals("/api/v1/knowledge/sources/paged")
                        || uri.equals("/api/v1/knowledge/contents")
                        || uri.equals("/api/v1/knowledge/contents/search")
                        || uri.equals("/api/v1/knowledge/stats/storage-usage")
                        || uri.equals("/api/v1/knowledge/stats/content-counts")
                        || uri.equals("/api/v1/knowledge/folders")
                        || uri.equals("/api/v1/knowledge/saved-views")
                        || uri.equals("/api/v1/knowledge/tags")
                        || uri.equals("/api/v1/knowledge/gap-suggestions/count")
                        || uri.equals("/api/v1/knowledge/gap-suggestions/count")
                        || CONTENT_ITEM_PATH.matcher(uri).matches()
                        || CONTENT_FILE_READ_PATH.matcher(uri).matches();
            }
            if ("DELETE".equalsIgnoreCase(method)) {
                return SOURCE_ITEM_PATH.matcher(uri).matches()
                        || CONTENT_ITEM_PATH.matcher(uri).matches();
            }
            return false;
        }

        private static void requireCleanupAdminRole(String roleHeader) {
            String normalized = roleHeader == null ? "" : roleHeader.trim().toUpperCase(Locale.ROOT);
            if (!CLEANUP_ADMIN_ROLES.contains(normalized)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "SUBSCRIPTION_EXPIRED: Only workspace owners or admins can inspect or clean up knowledge while expired.");
            }
        }

        private static String tenantFromPublicPath(String uri) {
            String remaining = uri.substring(PUBLIC_PREFIX.length());
            int slash = remaining.indexOf('/');
            return slash >= 0 ? remaining.substring(0, slash) : remaining;
        }
    }
}
