package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.controller.CopilotTicketController.AssignedTickets;
import iuh.fit.conversationservice.controller.CopilotTicketController.Details;
import iuh.fit.conversationservice.repository.CopilotTicketQueryRepository;
import iuh.fit.conversationservice.repository.CopilotTicketQueryRepository.LookupState;
import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CopilotTicketService {
    private static final Set<String> ALLOWED_COPILOT_ACCESS = Set.of("ALL", "INCLUDED_USAGE", "UNLIMITED_USAGE");
    private static final Set<String> ALLOWED_MY_LIST_SCOPES = Set.of(
            "ALL_CONVERSATIONS",
            "ASSIGNED_TO_THEM_ONLY",
            "ASSIGNED_TO_THEIR_TEAMS_ONLY"
    );

    private final MemberPermissionResolver members;
    private final CopilotTicketQueryRepository queryRepository;

    public enum DetailsStatus {
        OK,
        NO_CONTENT,
        FORBIDDEN,
        NOT_FOUND
    }

    public record DetailsOutcome(DetailsStatus status, Details details) {
        public static DetailsOutcome ok(Details details) {
            return new DetailsOutcome(DetailsStatus.OK, details);
        }

        public static DetailsOutcome noContent() {
            return new DetailsOutcome(DetailsStatus.NO_CONTENT, null);
        }

        public static DetailsOutcome forbidden() {
            return new DetailsOutcome(DetailsStatus.FORBIDDEN, null);
        }

        public static DetailsOutcome notFound() {
            return new DetailsOutcome(DetailsStatus.NOT_FOUND, null);
        }
    }

    public Optional<AssignedTickets> getMyAssignedTickets(String tenantId, String userId) {
        var member = members.resolveActive(tenantId, userId).orElse(null);
        if (member == null) {
            return Optional.empty();
        }
        var permissions = member.permissions();
        var inboxAccess = permissions.path("inbox").path("access").asText("");
        if ("NONE".equalsIgnoreCase(inboxAccess) || "OFF".equalsIgnoreCase(inboxAccess)) {
            return Optional.empty();
        }
        var scope = iuh.fit.conversationservice.service.access.ConversationVisibility.scope(member);
        if (!ALLOWED_COPILOT_ACCESS.contains(permissions.path("copilot").path("access").asText(""))
                || !ALLOWED_MY_LIST_SCOPES.contains(scope)) {
            return Optional.empty();
        }
        return Optional.of(queryRepository.findMyAssignedTickets(tenantId, member.memberId(), userId));
    }

    public DetailsOutcome getConversationTicketDetails(String tenantId, String userId, String conversationId) {
        var member = members.resolveActive(tenantId, userId).orElse(null);
        if (member == null) {
            return DetailsOutcome.forbidden();
        }
        var permissions = member.permissions();
        if (!ALLOWED_COPILOT_ACCESS.contains(permissions.path("copilot").path("access").asText(""))) {
            return DetailsOutcome.forbidden();
        }
        String scope = iuh.fit.conversationservice.service.access.ConversationVisibility.scope(member);
        var lookup = queryRepository.findConversationTicketDetails(
                tenantId, conversationId, member.memberId(), userId, scope
        );
        if (lookup.state() == LookupState.NOT_FOUND) {
            return DetailsOutcome.notFound();
        }
        if (lookup.state() == LookupState.NO_TICKET) {
            return DetailsOutcome.noContent();
        }
        return DetailsOutcome.ok(lookup.details());
    }
}

