package iuh.fit.identityservice.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.service.AdminAuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Trả về 401/403 cho nhánh admin và ghi lại mọi lần bị từ chối. Một nỗ lực gọi
 * endpoint admin trái phép là thông tin đáng giá hơn cả thao tác hợp lệ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminAccessFailureHandler implements AccessDeniedHandler, AuthenticationEntryPoint {

    private final AdminAuditService auditService;
    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        reject(request, response, HttpStatus.FORBIDDEN, "Không đủ quyền truy cập khu vực quản trị");
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        reject(request, response, HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực để truy cập khu vực quản trị");
    }

    private void reject(HttpServletRequest request, HttpServletResponse response,
            HttpStatus status, String message) throws IOException {
        recordDenial(request);

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.builder()
                .status(status.value())
                .message(message)
                .build());
    }

    private void recordDenial(HttpServletRequest request) {
        try {
            auditService.record(AdminAuditLog.builder()
                    .action(AdminAuditAction.ADMIN_ACCESS_DENIED)
                    .targetType("ENDPOINT")
                    .targetId(request.getMethod() + " " + request.getRequestURI())
                    .outcome(AdminAuditOutcome.DENIED)
                    .build(), currentActor());
        } catch (Exception e) {
            log.error("Không ghi được audit cho lần truy cập admin bị từ chối", e);
        }
    }

    private AdminActor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AdminAuthenticationToken adminToken) {
            return adminToken.getPrincipal();
        }
        return new AdminActor(null, null, null);
    }
}
