package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.MacroActionDto;
import iuh.fit.conversationservice.dto.request.MacroRequest;
import iuh.fit.conversationservice.dto.response.MacroResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.MacroMapper;
import iuh.fit.conversationservice.model.Macro;
import iuh.fit.conversationservice.model.MacroActionType;
import iuh.fit.conversationservice.model.MacroVisibility;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.MacroRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
class MacroServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";
    private static final String OTHER_USER = "user-2";
    private static final String INBOX_A = "inbox-a";
    private static final String INBOX_B = "inbox-b";

    @Mock
    private MacroRepository macroRepository;
    @Mock
    private TeamInboxRepository teamInboxRepository;
    @Spy
    private MacroVariableService variableService = new MacroVariableService();
    @Spy
    private MacroMapper mapper = new MacroMapper();

    @InjectMocks
    private MacroService service;

    @BeforeEach
    void setUp() {
        when(teamInboxRepository.getReferenceById(org.mockito.ArgumentMatchers.anyString())).thenAnswer(inv -> new TeamInbox(inv.<String>getArgument(0)));
        when(teamInboxRepository.findByTenantIdAndIsArchivedFalse(TENANT))
                .thenReturn(List.of(inbox(INBOX_A), inbox(INBOX_B)));
        when(macroRepository.save(any(Macro.class))).thenAnswer(inv -> inv.getArgument(0));
        when(macroRepository.existsDuplicateName(any(), any(), any(), any(), any())).thenReturn(false);
    }

    // ------------------------------------------------------------------ create

    @Nested
    class Create {

        @Test
        void sharedMacroKeepsInboxScopeAndHasNoOwner() {
            MacroResponse res = service.createShared(TENANT, USER,
                    request("Refund", "Chào {{customer_name|bạn}}", List.of(), List.of(INBOX_A, " ", INBOX_A)));

            assertThat(res.getVisibility()).isEqualTo(MacroVisibility.SHARED);
            assertThat(res.getOwnerId()).isNull();
            assertThat(res.getInboxIds()).containsExactly(INBOX_A);
            assertThat(res.getCreatedBy()).isEqualTo(USER);
        }

        @Test
        void personalMacroIgnoresInboxScopeAndIsOwnedByCaller() {
            MacroResponse res = service.createPersonal(TENANT, USER,
                    request("Hi", "Hello", List.of(), List.of(INBOX_A)));

            assertThat(res.getVisibility()).isEqualTo(MacroVisibility.PERSONAL);
            assertThat(res.getOwnerId()).isEqualTo(USER);
            assertThat(res.getInboxIds()).isEmpty();
        }

        @Test
        void normalizesNameAndBody() {
            MacroResponse res = service.createShared(TENANT, USER,
                    request("  Greeting  ", "  Line 1\r\nLine 2  \n", List.of(), List.of()));

            assertThat(res.getName()).isEqualTo("Greeting");
            assertThat(res.getBody()).isEqualTo("Line 1\nLine 2");
        }

        @Test
        void rejectsInboxOutsideTenant() {
            assertError(() -> service.createShared(TENANT, USER,
                            request("X", "body", List.of(), List.of("inbox-of-other-tenant"))),
                    ErrorCode.MACRO_INVALID_INBOX);
        }

        @Test
        void rejectsBlankName() {
            assertError(() -> service.createShared(TENANT, USER, request("   ", "body", List.of(), List.of())),
                    ErrorCode.MACRO_NAME_REQUIRED);
        }

        @Test
        void rejectsTooLongName() {
            assertError(() -> service.createShared(TENANT, USER,
                            request("x".repeat(MacroService.MAX_NAME_LENGTH + 1), "body", List.of(), List.of())),
                    ErrorCode.MACRO_NAME_TOO_LONG);
        }

        @Test
        void rejectsTooLongBody() {
            assertError(() -> service.createShared(TENANT, USER,
                            request("X", "x".repeat(MacroService.MAX_BODY_LENGTH + 1), List.of(), List.of())),
                    ErrorCode.MACRO_BODY_TOO_LONG);
        }

        @Test
        void rejectsMacroWithoutBodyAndActions() {
            assertError(() -> service.createShared(TENANT, USER, request("X", "   ", List.of(), List.of())),
                    ErrorCode.MACRO_EMPTY);
        }

        @Test
        void allowsActionOnlyMacro() {
            MacroResponse res = service.createShared(TENANT, USER,
                    request("Close", null, List.of(action(MacroActionType.SET_STATUS, "status", "RESOLVED")), List.of()));

            assertThat(res.getBody()).isNull();
            assertThat(res.getActions()).hasSize(1);
        }

        @Test
        void rejectsUnknownVariable() {
            assertError(() -> service.createShared(TENANT, USER, request("X", "{{order_id}}", List.of(), List.of())),
                    ErrorCode.MACRO_INVALID_VARIABLE);
        }

        @Test
        void rejectsDuplicateNameInSameScope() {
            when(macroRepository.existsDuplicateName(TENANT, MacroVisibility.PERSONAL, USER, "Hi", null))
                    .thenReturn(true);

            assertError(() -> service.createPersonal(TENANT, USER, request("Hi", "body", List.of(), List.of())),
                    ErrorCode.MACRO_NAME_DUPLICATED);
        }
    }

    // ------------------------------------------------------------------ actions

    @Nested
    class Actions {

        @Test
        void keepsOnlyRelevantParams() {
            MacroActionDto assign = MacroActionDto.builder()
                    .type(MacroActionType.ASSIGN_TEAM_INBOX)
                    .params(new HashMap<>(Map.of("inboxId", INBOX_B, "junk", "x")))
                    .build();

            MacroResponse res = service.createShared(TENANT, USER, request("X", "b", List.of(assign), List.of()));

            assertThat(res.getActions().get(0).getParams()).containsOnly(Map.entry("inboxId", INBOX_B));
        }

        @Test
        void blankAgentIdMeansUnassign() {
            MacroResponse res = service.createShared(TENANT, USER,
                    request("X", "b", List.of(action(MacroActionType.ASSIGN_TEAMMATE, "agentId", "  ")), List.of()));

            assertThat(res.getActions().get(0).getParams()).isEmpty();
        }

        @Test
        void rejectsAssignInboxOutsideTenant() {
            assertError(() -> service.createShared(TENANT, USER, request("X", "b",
                            List.of(action(MacroActionType.ASSIGN_TEAM_INBOX, "inboxId", "foreign")), List.of())),
                    ErrorCode.MACRO_INVALID_INBOX);
        }

        @Test
        void rejectsStatusOtherThanResolved() {
            assertError(() -> service.createShared(TENANT, USER, request("X", "b",
                            List.of(action(MacroActionType.SET_STATUS, "status", "PENDING_AGENT")), List.of())),
                    ErrorCode.MACRO_INVALID_ACTION);
        }

        @Test
        void rejectsRepeatedSingleUseAction() {
            assertError(() -> service.createShared(TENANT, USER, request("X", "b", List.of(
                            action(MacroActionType.ASSIGN_TEAMMATE, "agentId", "a1"),
                            action(MacroActionType.ASSIGN_TEAMMATE, "agentId", "a2")), List.of())),
                    ErrorCode.MACRO_INVALID_ACTION);
        }

        @Test
        void allowsSeveralDistinctTagsButNotDuplicates() {
            MacroResponse ok = service.createShared(TENANT, USER, request("X", "b", List.of(
                    action(MacroActionType.ADD_TAG, "tagId", "t1"),
                    action(MacroActionType.ADD_TAG, "tagId", "t2")), List.of()));
            assertThat(ok.getActions()).hasSize(2);

            assertError(() -> service.createShared(TENANT, USER, request("Y", "b", List.of(
                            action(MacroActionType.ADD_TAG, "tagId", "t1"),
                            action(MacroActionType.ADD_TAG, "tagId", "t1")), List.of())),
                    ErrorCode.MACRO_INVALID_ACTION);
        }

        @Test
        void rejectsMissingType() {
            assertError(() -> service.createShared(TENANT, USER,
                            request("X", "b", List.of(new MacroActionDto()), List.of())),
                    ErrorCode.MACRO_INVALID_ACTION);
        }

        @Test
        void rejectsTooManyActions() {
            List<MacroActionDto> actions = new ArrayList<>();
            for (int i = 0; i <= MacroService.MAX_ACTIONS; i++) {
                actions.add(action(MacroActionType.ADD_TAG, "tagId", "t" + i));
            }
            assertError(() -> service.createShared(TENANT, USER, request("X", "b", actions, List.of())),
                    ErrorCode.MACRO_INVALID_ACTION);
        }
    }

    // ------------------------------------------------------------------ list & scope

    @Nested
    class ListAndScope {

        private final Macro sharedAll = macro("s-all", "Alpha", MacroVisibility.SHARED, null, Set.of());
        private final Macro sharedA = macro("s-a", "Beta", MacroVisibility.SHARED, null, Set.of(INBOX_A));
        private final Macro sharedB = macro("s-b", "Gamma", MacroVisibility.SHARED, null, Set.of(INBOX_B));
        private final Macro mine = macro("p-1", "Delta", MacroVisibility.PERSONAL, USER, Set.of());

        @BeforeEach
        void stubAccessible() {
            when(macroRepository.findAccessible(TENANT, USER)).thenReturn(List.of(sharedAll, sharedA, sharedB, mine));
        }

        @Test
        void unscopedReturnsEverythingAccessible() {
            assertThat(ids(service.list(TENANT, USER, false, null, null, null)))
                    .containsExactly("s-all", "s-a", "s-b", "p-1");
        }

        @Test
        void scopedToInboxKeepsUnrestrictedMatchingAndPersonal() {
            assertThat(ids(service.list(TENANT, USER, true, INBOX_A, null, null)))
                    .containsExactly("s-all", "s-a", "p-1");
        }

        @Test
        void scopedWithoutInboxKeepsOnlyUnrestrictedAndPersonal() {
            assertThat(ids(service.list(TENANT, USER, true, "  ", null, null)))
                    .containsExactly("s-all", "p-1");
        }

        @Test
        void filtersByVisibilityAndSearch() {
            assertThat(ids(service.list(TENANT, USER, false, null, MacroVisibility.SHARED, null)))
                    .containsExactly("s-all", "s-a", "s-b");
            assertThat(ids(service.list(TENANT, USER, false, null, null, "  gAm ")))
                    .containsExactly("s-b");
        }
    }

    // ------------------------------------------------------------------ access control

    @Nested
    class Access {

        @Test
        void cannotReadSomeoneElsesPersonalMacro() {
            stubFind(macro("p-x", "Theirs", MacroVisibility.PERSONAL, OTHER_USER, Set.of()));

            assertError(() -> service.get(TENANT, USER, "p-x"), ErrorCode.MACRO_NOT_FOUND);
        }

        @Test
        void cannotUpdateSomeoneElsesPersonalMacro() {
            stubFind(macro("p-x", "Theirs", MacroVisibility.PERSONAL, OTHER_USER, Set.of()));

            assertError(() -> service.updatePersonal(TENANT, USER, "p-x", request("X", "b", List.of(), List.of())),
                    ErrorCode.MACRO_NOT_FOUND);
            verify(macroRepository, never()).save(any());
        }

        @Test
        void sharedEndpointCannotTouchPersonalMacroAndViceVersa() {
            stubFind(macro("p-1", "Mine", MacroVisibility.PERSONAL, USER, Set.of()));
            assertError(() -> service.deleteShared(TENANT, USER, "p-1"), ErrorCode.MACRO_NOT_FOUND);

            stubFind(macro("s-1", "Shared", MacroVisibility.SHARED, null, Set.of()));
            assertError(() -> service.deletePersonal(TENANT, USER, "s-1"), ErrorCode.MACRO_NOT_FOUND);
            verify(macroRepository, never()).delete(any());
        }

        @Test
        void anyMemberCanUpdateSharedMacroGatewayHandlesPermission() {
            Macro shared = macro("s-1", "Old", MacroVisibility.SHARED, null, new HashSet<>(Set.of(INBOX_A)));
            stubFind(shared);

            MacroResponse res = service.updateShared(TENANT, OTHER_USER, "s-1",
                    request("New", "b", List.of(), List.of(INBOX_B)));

            assertThat(res.getName()).isEqualTo("New");
            assertThat(res.getInboxIds()).containsExactly(INBOX_B);
            assertThat(res.getUpdatedBy()).isEqualTo(OTHER_USER);
            verify(macroRepository).existsDuplicateName(TENANT, MacroVisibility.SHARED, null, "New", "s-1");
        }

        @Test
        void updateKeepsArchivedInboxesAlreadyReferencedByMacro() {
            Macro shared = macro("s-1", "Old", MacroVisibility.SHARED, null, new HashSet<>(Set.of("inbox-archived")));
            shared.setActions(new ArrayList<>(List.of(
                    action(MacroActionType.ASSIGN_TEAM_INBOX, "inboxId", "inbox-archived-2"))));
            stubFind(shared);

            MacroResponse res = service.updateShared(TENANT, USER, "s-1", request("New", "b",
                    List.of(action(MacroActionType.ASSIGN_TEAM_INBOX, "inboxId", "inbox-archived-2")),
                    List.of("inbox-archived", INBOX_A)));

            assertThat(res.getInboxIds()).containsExactlyInAnyOrder("inbox-archived", INBOX_A);
            assertThat(res.getActions()).singleElement()
                    .satisfies(a -> assertThat(a.getParams()).containsEntry("inboxId", "inbox-archived-2"));
        }

        @Test
        void updateRejectsArchivedInboxNotYetReferencedByMacro() {
            stubFind(macro("s-1", "Old", MacroVisibility.SHARED, null, new HashSet<>(Set.of(INBOX_A))));

            assertError(() -> service.updateShared(TENANT, USER, "s-1",
                    request("New", "b", List.of(), List.of(INBOX_A, "inbox-archived"))), ErrorCode.MACRO_INVALID_INBOX);
            assertError(() -> service.updateShared(TENANT, USER, "s-1", request("New", "b",
                    List.of(action(MacroActionType.ASSIGN_TEAM_INBOX, "inboxId", "inbox-archived")), List.of())),
                    ErrorCode.MACRO_INVALID_INBOX);
        }

        @Test
        void missingMacroIsNotFound() {
            when(macroRepository.findByIdAndTenantId("nope", TENANT)).thenReturn(Optional.empty());

            assertError(() -> service.get(TENANT, USER, "nope"), ErrorCode.MACRO_NOT_FOUND);
        }

        @Test
        void recordUsageIncrementsAccessibleMacro() {
            stubFind(macro("s-1", "Shared", MacroVisibility.SHARED, null, Set.of()));

            service.recordUsage(TENANT, USER, "s-1");

            ArgumentCaptor<String> id = ArgumentCaptor.forClass(String.class);
            verify(macroRepository).incrementUsage(id.capture(), any());
            assertThat(id.getValue()).isEqualTo("s-1");
        }
    }

    // ------------------------------------------------------------------ helpers

    private void stubFind(Macro macro) {
        when(macroRepository.findByIdAndTenantId(macro.getId(), TENANT)).thenReturn(Optional.of(macro));
    }

    private static MacroRequest request(String name, String body, List<MacroActionDto> actions, List<String> inboxIds) {
        MacroRequest request = new MacroRequest();
        request.setName(name);
        request.setBody(body);
        request.setActions(new ArrayList<>(actions));
        request.setInboxIds(new ArrayList<>(inboxIds));
        return request;
    }

    private static MacroActionDto action(MacroActionType type, String key, String value) {
        Map<String, String> params = new HashMap<>();
        params.put(key, value);
        return MacroActionDto.builder().type(type).params(params).build();
    }

    private static Macro macro(String id, String name, MacroVisibility visibility, String ownerId, Set<String> inboxIds) {
        return Macro.builder()
                .id(id)
                .tenantId(TENANT)
                .name(name)
                .body("body")
                .visibility(visibility)
                .ownerId(ownerId)
                .inboxes(new LinkedHashSet<>(inboxIds.stream().map(TeamInbox::new).toList()))
                .build();
    }

    private static TeamInbox inbox(String id) {
        TeamInbox inbox = new TeamInbox();
        inbox.setId(id);
        inbox.setTenantId(TENANT);
        return inbox;
    }

    private static List<String> ids(List<MacroResponse> responses) {
        return responses.stream().map(MacroResponse::getId).toList();
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
