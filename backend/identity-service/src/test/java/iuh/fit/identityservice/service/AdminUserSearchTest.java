package iuh.fit.identityservice.service;

import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.dto.response.AdminUserDetailResponse;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.TenantMembershipResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import({AdminUserService.class, AdminAuditService.class, BCryptPasswordEncoder.class})
@ActiveProfiles("test")
class AdminUserSearchTest {

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10, Sort.by("email"));

    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private UserRepository userRepository;
    @MockBean
    private MembershipClient membershipClient;
    @MockBean
    private TokenRevocationService tokenRevocationService;
    @MockBean
    private PasswordResetService passwordResetService;

    @BeforeEach
    void setUp() {
        save("alice@nexushub.test", "Alice", "Nguyen", UserStatus.ACTIVE, SystemRole.USER);
        save("bob@nexushub.test", "Bob", "Tran", UserStatus.SUSPENDED, SystemRole.USER);
        save("carol@other.test", "Carol", "Le", UserStatus.ACTIVE, SystemRole.SUPPORT_ADMIN);
        save("dave@other.test", null, null, UserStatus.PENDING_VERIFICATION, SystemRole.SUPER_ADMIN);
    }

    @Test
    void listsEveryUserWhenNoFilterGiven() {
        assertThat(adminUserService.search(null, null, null, FIRST_PAGE).getTotalElements())
                .isEqualTo(4);
    }

    @Test
    void searchesByEmailFragmentCaseInsensitively() {
        Page<AdminUserResponse> result = adminUserService.search("NEXUSHUB", null, null, FIRST_PAGE);

        assertThat(result.getContent()).extracting(AdminUserResponse::email)
                .containsExactly("alice@nexushub.test", "bob@nexushub.test");
    }

    @Test
    void searchesByFirstOrLastName() {
        assertThat(adminUserService.search("tran", null, null, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("bob@nexushub.test");
        assertThat(adminUserService.search("carol", null, null, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("carol@other.test");
    }

    @Test
    void searchDoesNotBreakOnUsersWithoutName() {
        // dave không có firstName/lastName — điều kiện OR không được loại bỏ bản ghi null.
        assertThat(adminUserService.search("dave", null, null, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("dave@other.test");
    }

    @Test
    void filtersByStatusAndSystemRole() {
        assertThat(adminUserService.search(null, UserStatus.SUSPENDED, null, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("bob@nexushub.test");
        assertThat(adminUserService.search(null, null, SystemRole.SUPPORT_ADMIN, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("carol@other.test");
    }

    @Test
    void combinesQueryWithFilters() {
        assertThat(adminUserService.search("other", UserStatus.ACTIVE, null, FIRST_PAGE).getContent())
                .extracting(AdminUserResponse::email).containsExactly("carol@other.test");
    }

    @Test
    void paginates() {
        Page<AdminUserResponse> firstPage = adminUserService.search(
                null, null, null, PageRequest.of(0, 3, Sort.by("email")));

        assertThat(firstPage.getTotalElements()).isEqualTo(4);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(firstPage.getContent()).hasSize(3);
    }

    @Test
    void neverExposesPassword() {
        AdminUserResponse response = adminUserService.search("alice", null, null, FIRST_PAGE)
                .getContent().get(0);

        assertThat(response.toString()).doesNotContain("hashed");
    }

    @Test
    void stampsCreatedAndUpdatedAtOnInsert() {
        AdminUserResponse alice = adminUserService.search("alice", null, null, FIRST_PAGE)
                .getContent().get(0);

        assertThat(alice.createdAt()).isNotNull();
        assertThat(alice.updatedAt()).isNotNull();
    }

    @Test
    void getByIdReturnsUser() {
        String id = userRepository.findUserByEmail("alice@nexushub.test").orElseThrow().getId();

        assertThat(adminUserService.getById(id).user().email()).isEqualTo("alice@nexushub.test");
    }

    @Test
    void getByIdDegradesGracefullyWhenMembershipServiceFails() {
        String id = userRepository.findUserByEmail("alice@nexushub.test").orElseThrow().getId();
        when(membershipClient.getMembershipsByUserId(id))
                .thenThrow(new RuntimeException("membership-service down"));

        AdminUserDetailResponse detail = adminUserService.getById(id);

        assertThat(detail.user().email()).isEqualTo("alice@nexushub.test");
        assertThat(detail.memberships()).isEmpty();
        assertThat(detail.membershipsUnavailable()).isTrue();
    }

    @Test
    void getByIdReturnsMembershipsWhenAvailable() {
        String id = userRepository.findUserByEmail("alice@nexushub.test").orElseThrow().getId();
        when(membershipClient.getMembershipsByUserId(id)).thenReturn(List.of(
                new TenantMembershipResponse("m1", "tenant-1", "OWNER", "ACTIVE", null)));

        AdminUserDetailResponse detail = adminUserService.getById(id);

        assertThat(detail.membershipsUnavailable()).isFalse();
        assertThat(detail.memberships()).extracting(TenantMembershipResponse::tenantId)
                .containsExactly("tenant-1");
    }

    @Test
    void getByIdHandlesUserWithoutMemberships() {
        String id = userRepository.findUserByEmail("alice@nexushub.test").orElseThrow().getId();
        when(membershipClient.getMembershipsByUserId(id)).thenReturn(List.of());

        AdminUserDetailResponse detail = adminUserService.getById(id);

        assertThat(detail.memberships()).isEmpty();
        assertThat(detail.membershipsUnavailable()).isFalse();
    }

    @Test
    void getByIdRejectsUnknownUser() {
        assertThatThrownBy(() -> adminUserService.getById("khong-ton-tai"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_EXISTED);
    }

    private void save(String email, String firstName, String lastName,
            UserStatus status, SystemRole role) {
        userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .firstName(firstName)
                .lastName(lastName)
                .status(status)
                .systemRole(role)
                .build());
    }
}
