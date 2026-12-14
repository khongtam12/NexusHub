package iuh.fit.conversationservice.service.access;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationMention;
import iuh.fit.conversationservice.model.TeamInboxMember;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import jakarta.persistence.criteria.CommonAbstractCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

/** Row visibility, independent of the permissions needed to perform actions. */
@Component
@RequiredArgsConstructor
public class ConversationVisibility {
    private final MemberPermissionResolver members;
    private final ConversationRepository conversations;

    public static String scope(MemberPermissions member) {
        return member.permissions().path("conversation_access").path("access").asText("");
    }

    public record Viewer(String tenant, String user, MemberPermissions member) {
        public Specification<Conversation> assignedToViewer() {
            return (c, q, cb) -> c.get("assignedAgentId").in(member.memberId(), user);
        }

        public Specification<Conversation> visible() {
            return this::allowed;
        }

        public Specification<ConversationMention> mentions() {
            return (m, q, cb) -> cb.and(cb.equal(m.get("tenantId"), tenant), cb.isTrue(m.get("internal")),
                    m.get("mentionedAgentId").in(member.memberId(), user), allowed(m.join("conversation"), q, cb));
        }

        private Predicate allowed(Path<Conversation> c, CommonAbstractCriteria q, CriteriaBuilder cb) {
            var assigned = c.get("assignedAgentId").in(member.memberId(), user);
            return cb.and(cb.equal(c.get("tenantId"), tenant), switch (scope(member)) {
                case "ALL_CONVERSATIONS" -> cb.conjunction();
                case "ASSIGNED_TO_THEM_ONLY" -> assigned;
                case "ASSIGNED_TO_THEIR_TEAMS_ONLY" -> {
                    var sub = q.subquery(Integer.class);
                    var team = sub.from(TeamInboxMember.class);
                    sub.select(cb.literal(1)).where(cb.equal(team.get("tenantId"), tenant),
                            cb.equal(team.get("memberId"), member.memberId()), cb.equal(team.get("inbox"), c.get("inbox")));
                    yield cb.or(assigned, cb.exists(sub));
                }
                case "MENTIONS_OR_URL_ONLY" -> {
                    var sub = q.subquery(Integer.class);
                    var mention = sub.from(ConversationMention.class);
                    sub.select(cb.literal(1)).where(cb.equal(mention.get("tenantId"), tenant),
                            cb.isTrue(mention.get("internal")),
                            cb.equal(mention.get("conversation"), c),
                            mention.get("mentionedAgentId").in(member.memberId(), user));
                    yield cb.exists(sub);
                }
                default -> cb.disjunction();
            });
        }
    }

    public Viewer viewer(String tenant, String user) {
        return new Viewer(tenant, user, members.resolveActive(tenant, user)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN)));
    }

    public void requireVisible(String tenant, String user, String id) {
        requireVisible(viewer(tenant, user), id);
    }

    public Conversation requireVisibleConversation(Viewer viewer, String id) {
        return conversations.findOne(viewer.visible().and((c, q, cb) -> cb.equal(c.get("id"), id)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /**
     * Member allowed to reply in a conversation, used by message-service before it issues a private upload
     * grant. Every channel qualifies (plan D3): channel-service decides at delivery time whether a channel
     * can send a private file, and internal notes never leave the workspace.
     */
    public String requireReplyMember(String tenant, String user, String id) {
        Viewer viewer = viewer(tenant, user);
        requireVisible(viewer, id);
        if (!viewer.member().allows("inbox", "inbox:reply_conversations")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return viewer.member().memberId();
    }

    private void requireVisible(Viewer viewer, String id) {
        if (!conversations.exists(viewer.visible().and((c, q, cb) -> cb.equal(c.get("id"), id)))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
