package iuh.fit.workspaceservice.controller;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import iuh.fit.workspaceservice.client.AdminActorClient;
import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.client.ChannelDiagnosticsClient;
import iuh.fit.workspaceservice.dto.internal.ActorResponse;
import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.support.FakeAdminAuditClient;
import iuh.fit.workspaceservice.support.FakeChannelDiagnosticsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm tra xuyên suốt TenantAdminAuthenticationFilter (Phase 2) + AdminTenantController
 * (Phase 3/4) trong cùng một request thật, không chỉ từng phần riêng lẻ.
 *
 * Override AdminActorClient (bắt buộc, để kiểm soát vai trò actor theo từng test) và
 * AdminAuditClient (bắt buộc cho PATCH .../status, nếu không sẽ gọi thật vào
 * identity.service.base-url không có ai lắng nghe trong test). MembershipClient KHÔNG
 * override: trỏ vào cổng không ai lắng nghe, lời gọi thật sẽ lỗi và tự đi đúng đường suy giảm
 * mềm của AdminTenantService — kiểm tra bằng thất bại thật thay vì fake giả lập thành công.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminTenantControllerTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";
    private static final FakeAdminActorClient FAKE_ACTOR_CLIENT = new FakeAdminActorClient();
    private static final FakeAdminAuditClient FAKE_AUDIT_CLIENT = new FakeAdminAuditClient();
    private static final FakeChannelDiagnosticsClient FAKE_CHANNEL_CLIENT = new FakeChannelDiagnosticsClient();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TenantRepository tenantRepository;
    @TestBean(methodName = "adminActorClientOverride")
    private AdminActorClient adminActorClient;
    @TestBean(methodName = "adminAuditClientOverride")
    private AdminAuditClient adminAuditClient;
    @TestBean(methodName = "channelDiagnosticsClientOverride")
    private ChannelDiagnosticsClient channelDiagnosticsClient;

    private Tenant tenant;

    static AdminActorClient adminActorClientOverride() {
        return FAKE_ACTOR_CLIENT;
    }

    static AdminAuditClient adminAuditClientOverride() {
        return FAKE_AUDIT_CLIENT;
    }

    static ChannelDiagnosticsClient channelDiagnosticsClientOverride() {
        return FAKE_CHANNEL_CLIENT;
    }

    @BeforeEach
    void setUp() {
        FAKE_AUDIT_CLIENT.throwOnCall = false;
        FAKE_AUDIT_CLIENT.lastRequest = null;
        FAKE_CHANNEL_CLIENT.throwOnCall = false;
        FAKE_CHANNEL_CLIENT.channels = List.of();
        FAKE_CHANNEL_CLIENT.lastTenantId = null;
        tenantRepository.deleteAll();
        tenant = tenantRepository.save(Tenant.builder()
                .name("Acme Support")
                .slug("acme-support-" + UUID.randomUUID())
                .status(TenantStatus.ACTIVE)
                .activeMode(TenantMode.RAG_MODE)
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024)
                .build());
    }

    @Test
    void superAdminCanListTenants() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void supportAdminCanReadTenantDetailWithMembershipServiceDown() throws Exception {
        // MembershipClient không được override -> lời gọi thật sẽ lỗi kết nối; endpoint vẫn
        // phải trả 200 kèm cờ suy giảm, không hỏng cả request.
        mockMvc.perform(get("/api/v1/admin/tenants/{id}", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPPORT_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenant.id").value(tenant.getId()))
                .andExpect(jsonPath("$.data.membersUnavailable").value(true))
                .andExpect(jsonPath("$.data.members").isEmpty());
    }

    @Test
    void bothAdminRolesCanReadStats() throws Exception {
        for (AdminSystemRole role : new AdminSystemRole[] {AdminSystemRole.SUPER_ADMIN, AdminSystemRole.SUPPORT_ADMIN}) {
            mockMvc.perform(get("/api/v1/admin/tenants/stats").header("Authorization", bearerFor(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.byStatus.ACTIVE").value(1));
        }
    }

    @Test
    void statsPathIsNotMistakenForATenantId() throws Exception {
        // Nếu /stats bị hiểu là GET /{tenantId} với tenantId="stats" thì sẽ trả 404 "Tenant not found".
        mockMvc.perform(get("/api/v1/admin/tenants/stats")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenant").doesNotExist());
    }

    @Test
    void plainUserAndMissingTokenAreRejectedFromStats() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants/stats")
                        .header("Authorization", bearerFor(AdminSystemRole.USER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/tenants/stats"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void plainUserIsBlockedFromListingTenants() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants")
                        .header("Authorization", bearerFor(AdminSystemRole.USER)))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownTenantDetailReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants/{id}", "does-not-exist")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN)))
                .andExpect(status().isNotFound());
    }

    @Test
    void bothAdminRolesReadDiagnosticsWhenBothSourcesAreDown() throws Exception {
        FAKE_CHANNEL_CLIENT.throwOnCall = true;

        for (AdminSystemRole role : new AdminSystemRole[] {AdminSystemRole.SUPER_ADMIN, AdminSystemRole.SUPPORT_ADMIN}) {
            mockMvc.perform(get("/api/v1/admin/tenants/{id}/diagnostics", tenant.getId())
                            .header("Authorization", bearerFor(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.channelsUnavailable").value(true))
                    .andExpect(jsonPath("$.data.channels").isEmpty())
                    .andExpect(jsonPath("$.data.mailboxesUnavailable").value(true))
                    .andExpect(jsonPath("$.data.mailboxes").isEmpty());
        }
    }

    @Test
    void diagnosticsDegradesPerSourceIndependently() throws Exception {
        // channel-service trả về dữ liệu thật, notification-service không được override nên lời
        // gọi thật sẽ lỗi kết nối. Một nguồn chết không được kéo nguồn còn lại xuống theo.
        FAKE_CHANNEL_CLIENT.channels = List.of(new ChannelDiagnosticsResponse(
                "chan-1",
                "TELEGRAM",
                "Bot ho tro",
                true,
                null,
                "Webhook bi tu choi",
                Instant.parse("2026-09-20T10:15:30Z")));

        mockMvc.perform(get("/api/v1/admin/tenants/{id}/diagnostics", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPPORT_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.channelsUnavailable").value(false))
                .andExpect(jsonPath("$.data.channels[0].id").value("chan-1"))
                .andExpect(jsonPath("$.data.channels[0].channelType").value("TELEGRAM"))
                .andExpect(jsonPath("$.data.channels[0].active").value(true))
                .andExpect(jsonPath("$.data.channels[0].lastInboundError").value("Webhook bi tu choi"))
                // Khang dinh dang serialize cua Instant la chuoi ISO-8601, khong phai so epoch:
                // frontend parse bang new Date(value) nen sai dang la hien sai gio ma khong bao loi.
                .andExpect(jsonPath("$.data.channels[0].lastInboundErrorAt").value("2026-09-20T10:15:30Z"))
                .andExpect(jsonPath("$.data.mailboxesUnavailable").value(true));

        org.junit.jupiter.api.Assertions.assertEquals(tenant.getId(), FAKE_CHANNEL_CLIENT.lastTenantId);
    }

    @Test
    void unknownTenantDiagnosticsReturnsNotFound() throws Exception {
        // Phải kiểm tồn tại tenant TRƯỚC khi gọi service khác, không trả 200 rỗng cho id bừa.
        mockMvc.perform(get("/api/v1/admin/tenants/{id}/diagnostics", "does-not-exist")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN)))
                .andExpect(status().isNotFound());
    }

    @Test
    void plainUserAndMissingTokenAreRejectedFromDiagnostics() throws Exception {
        mockMvc.perform(get("/api/v1/admin/tenants/{id}/diagnostics", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.USER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/tenants/{id}/diagnostics", tenant.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void superAdminCanSuspendAndReactivateTenant() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/tenants/{id}/status", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"vi pham dieu khoan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));

        // Endpoint nhẹ của Phase 4 (TenantController.getStatus) phải phản ánh đúng thay đổi.
        mockMvc.perform(get("/api/v1/tenant/{id}/status", tenant.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(patch("/api/v1/admin/tenants/{id}/status", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\",\"reason\":\"khieu nai duoc chap nhan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    void supportAdminCannotChangeTenantStatus() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/tenants/{id}/status", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPPORT_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"thu quyen vuot han\"}"))
                .andExpect(status().isForbidden());

        assertUnchangedStatus();
    }

    @Test
    void changeStatusRequiresReason() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/tenants/{id}/status", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());

        assertUnchangedStatus();
    }

    @Test
    void superAdminCanDeleteAndRestoreTenant() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/tenants/{id}", tenant.getId())
                        .param("reason", "yeu cau cua khach hang")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELETING"));

        // Endpoint nhẹ của Phase 4 phải phản ánh đúng — DELETING cũng bị khoá y hệt SUSPENDED.
        mockMvc.perform(get("/api/v1/tenant/{id}/status", tenant.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELETING"));

        mockMvc.perform(post("/api/v1/admin/tenants/{id}/restore", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"khieu nai duoc chap nhan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    void supportAdminCannotDeleteTenant() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/tenants/{id}", tenant.getId())
                        .param("reason", "thu quyen vuot han")
                        .header("Authorization", bearerFor(AdminSystemRole.SUPPORT_ADMIN)))
                .andExpect(status().isForbidden());

        assertUnchangedStatus();
    }

    @Test
    void restoringATenantThatWasNeverDeletedIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/admin/tenants/{id}/restore", tenant.getId())
                        .header("Authorization", bearerFor(AdminSystemRole.SUPER_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"nham lan\"}"))
                .andExpect(status().isConflict());
    }

    private void assertUnchangedStatus() {
        org.assertj.core.api.Assertions.assertThat(
                        tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
    }

    private String bearerFor(AdminSystemRole role) {
        String userId = "probe-" + role.name();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(userId)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", userId)
                .build();
        try {
            JWSObject jwsObject = new JWSObject(new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jwsObject.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return "Bearer " + jwsObject.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }

    private static final class FakeAdminActorClient implements AdminActorClient {
        @Override
        public ApiResponse<ActorResponse> getActor(String userId) {
            AdminSystemRole role = userId.endsWith(AdminSystemRole.SUPER_ADMIN.name())
                    ? AdminSystemRole.SUPER_ADMIN
                    : userId.endsWith(AdminSystemRole.SUPPORT_ADMIN.name())
                            ? AdminSystemRole.SUPPORT_ADMIN
                            : AdminSystemRole.USER;
            return ApiResponse.success(new ActorResponse(userId, userId + "@nexushub.test", role));
        }
    }
}
