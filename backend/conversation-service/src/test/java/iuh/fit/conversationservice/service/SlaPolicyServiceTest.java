package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.SlaPolicyRequest;
import iuh.fit.conversationservice.dto.response.SlaPolicyResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.SlaPolicy;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.SlaPolicyRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SlaPolicyServiceTest {

    private static final String TENANT = "tenant-1";

    @Mock
    private SlaPolicyRepository policyRepository;
    @Mock
    private TeamInboxRepository teamInboxRepository;
    @Mock
    private PlanEntitlementGuard planEntitlementGuard;
    @Spy
    private SlaMapper mapper = new SlaMapper();
    @InjectMocks
    private SlaPolicyService service;

    @BeforeEach
    void setUp() {
        when(teamInboxRepository.getReferenceById(org.mockito.ArgumentMatchers.anyString())).thenAnswer(inv -> new TeamInbox(inv.<String>getArgument(0)));
        when(policyRepository.save(any(SlaPolicy.class))).thenAnswer(inv -> inv.getArgument(0));
        when(policyRepository.existsDuplicateName(any(), any(), any())).thenReturn(false);
        when(policyRepository.findInboxesTakenByOtherPolicies(any(), any(), any())).thenReturn(List.of());
        when(policyRepository.findByTenantIdAndDefaultPolicyTrue(TENANT)).thenReturn(List.of());
        when(teamInboxRepository.findByTenantIdAndIsArchivedFalse(TENANT))
                .thenReturn(List.of(new TeamInbox("inbox-a"), new TeamInbox("inbox-b")));
    }

    private static SlaPolicyRequest request(String name, Integer frt, Integer nrt, Integer ttr, Boolean isDefault, String... inboxIds) {
        SlaPolicyRequest request = new SlaPolicyRequest();
        request.setName(name);
        request.setFirstResponseMinutes(frt);
        request.setNextResponseMinutes(nrt);
        request.setResolutionMinutes(ttr);
        request.setDefaultPolicy(isDefault);
        request.setInboxIds(new ArrayList<>(List.of(inboxIds)));
        return request;
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    @Test
    void createInboxPolicy() {
        SlaPolicyRequest request = request("  Hỗ trợ VIP ", 60, 30, 480, false, "inbox-a", " ", "inbox-a");
        request.setBusinessHoursOnly(true);

        SlaPolicyResponse res = service.create(TENANT, "admin-1", request);

        assertThat(res.getName()).isEqualTo("Hỗ trợ VIP");
        assertThat(res.isDefaultPolicy()).isFalse();
        verify(planEntitlementGuard).requireFeature(TENANT, "SLA_POLICIES");
        assertThat(res.isBusinessHoursOnly()).isTrue();
        assertThat(res.isActive()).isTrue();
        assertThat(res.getInboxIds()).containsExactly("inbox-a");
        assertThat(res.getCreatedBy()).isEqualTo("admin-1");
    }

    @Test
    void defaultPolicyIgnoresInboxesAndUnsetsPreviousDefault() {
        SlaPolicy previous = SlaPolicy.builder().id("old").tenantId(TENANT).name("Old").defaultPolicy(true).build();
        when(policyRepository.findByTenantIdAndDefaultPolicyTrue(TENANT)).thenReturn(List.of(previous));

        SlaPolicyResponse res = service.create(TENANT, "admin-1", request("Mặc định", 120, null, null, true, "inbox-a"));

        assertThat(res.isDefaultPolicy()).isTrue();
        assertThat(res.getInboxIds()).isEmpty();
        assertThat(previous.isDefaultPolicy()).isFalse();
    }

    @Test
    void updatingTheDefaultPolicyKeepsItDefault() {
        SlaPolicy existing = SlaPolicy.builder().id("p1").tenantId(TENANT).name("Mặc định").defaultPolicy(true)
                .inboxes(new LinkedHashSet<>()).build();
        when(policyRepository.findByIdAndTenantId("p1", TENANT)).thenReturn(Optional.of(existing));
        when(policyRepository.findByTenantIdAndDefaultPolicyTrue(TENANT)).thenReturn(List.of(existing));

        SlaPolicyRequest request = request("Mặc định", 90, null, null, true);
        request.setActive(false);
        SlaPolicyResponse res = service.update(TENANT, "admin-2", "p1", request);

        assertThat(res.isDefaultPolicy()).isTrue();
        assertThat(res.isActive()).isFalse();
        assertThat(res.getFirstResponseMinutes()).isEqualTo(90);
        assertThat(res.getUpdatedBy()).isEqualTo("admin-2");
        verify(policyRepository).existsDuplicateName(TENANT, "Mặc định", "p1");
    }

    @Test
    void rejectsPolicyWithoutTargets() {
        assertError(() -> service.create(TENANT, "u", request("X", null, null, null, true)), ErrorCode.SLA_POLICY_EMPTY);
    }

    @Test
    void rejectsOutOfRangeTargets() {
        assertError(() -> service.create(TENANT, "u", request("X", 0, null, null, true)), ErrorCode.SLA_POLICY_INVALID_TARGET);
        assertError(() -> service.create(TENANT, "u", request("X", null, SlaPolicyService.MAX_TARGET_MINUTES + 1, null, true)),
                ErrorCode.SLA_POLICY_INVALID_TARGET);
    }

    @Test
    void rejectsNameProblems() {
        assertError(() -> service.create(TENANT, "u", request("  ", 60, null, null, true)), ErrorCode.SLA_POLICY_NAME_REQUIRED);
        assertError(() -> service.create(TENANT, "u", request("x".repeat(101), 60, null, null, true)), ErrorCode.SLA_POLICY_NAME_TOO_LONG);
        when(policyRepository.existsDuplicateName(TENANT, "Trùng", null)).thenReturn(true);
        assertError(() -> service.create(TENANT, "u", request("Trùng", 60, null, null, true)), ErrorCode.SLA_POLICY_NAME_DUPLICATED);
    }

    @Test
    void nonDefaultPolicyNeedsAtLeastOneInbox() {
        assertError(() -> service.create(TENANT, "u", request("X", 60, null, null, false)), ErrorCode.SLA_POLICY_SCOPE_REQUIRED);
    }

    @Test
    void rejectsInboxOfOtherTenantOrAlreadyTaken() {
        assertError(() -> service.create(TENANT, "u", request("X", 60, null, null, false, "foreign")), ErrorCode.SLA_POLICY_INVALID_INBOX);

        when(policyRepository.findInboxesTakenByOtherPolicies(eq(TENANT), any(), isNull())).thenReturn(List.of("inbox-b"));
        assertError(() -> service.create(TENANT, "u", request("Y", 60, null, null, false, "inbox-b")), ErrorCode.SLA_POLICY_INBOX_TAKEN);
    }

    @Test
    void updateKeepsArchivedInboxAlreadyInPolicy() {
        SlaPolicy existing = SlaPolicy.builder().id("p1").tenantId(TENANT).name("VIP")
                .inboxes(new LinkedHashSet<>(Set.of(new TeamInbox("inbox-archived")))).build();
        when(policyRepository.findByIdAndTenantId("p1", TENANT)).thenReturn(Optional.of(existing));

        SlaPolicyResponse res = service.update(TENANT, "admin-1", "p1",
                request("VIP mới", 30, null, null, false, "inbox-archived", "inbox-a"));

        assertThat(res.getName()).isEqualTo("VIP mới");
        assertThat(res.getInboxIds()).containsExactlyInAnyOrder("inbox-archived", "inbox-a");
    }

    @Test
    void updateRejectsArchivedInboxNotYetInPolicy() {
        SlaPolicy existing = SlaPolicy.builder().id("p1").tenantId(TENANT).name("VIP")
                .inboxes(new LinkedHashSet<>(Set.of(new TeamInbox("inbox-a")))).build();
        when(policyRepository.findByIdAndTenantId("p1", TENANT)).thenReturn(Optional.of(existing));

        assertError(() -> service.update(TENANT, "admin-1", "p1",
                request("VIP", 30, null, null, false, "inbox-a", "inbox-archived")), ErrorCode.SLA_POLICY_INVALID_INBOX);
    }

    @Test
    void getAndDeleteOfMissingPolicyAreNotFound() {
        when(policyRepository.findByIdAndTenantId("nope", TENANT)).thenReturn(Optional.empty());
        assertError(() -> service.get(TENANT, "nope"), ErrorCode.SLA_POLICY_NOT_FOUND);
        assertError(() -> service.delete(TENANT, "nope"), ErrorCode.SLA_POLICY_NOT_FOUND);
        verify(policyRepository, never()).delete(any());
    }
}
