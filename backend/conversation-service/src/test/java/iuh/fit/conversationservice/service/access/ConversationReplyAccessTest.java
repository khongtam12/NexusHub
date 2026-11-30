package iuh.fit.conversationservice.service.access;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.repository.ConversationRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConversationReplyAccessTest {
    private final MemberPermissionResolver members = mock(MemberPermissionResolver.class);
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ConversationVisibility visibility = new ConversationVisibility(members, conversations);

    @Test
    void visibleConversationStillRequiresReplyPermission() throws Exception {
        setAgent("[]", true);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> visibility.requireReplyMember("tenant", "user", "conversation")).getStatusCode());
    }

    @Test
    void memberWithReplyPermissionCannotSendOutsideVisibleConversations() throws Exception {
        setAgent("[\"inbox:reply_conversations\"]", false);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> visibility.requireReplyMember("tenant", "user", "conversation")).getStatusCode());
    }

    @Test
    void returnsServerResolvedMemberIdForAuthorizedConversation() throws Exception {
        setAgent("[\"inbox:reply_conversations\"]", true);
        assertEquals("member", visibility.requireReplyMember("tenant", "user", "conversation"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void replyScopeNoLongerDependsOnChannelType() throws Exception {
        setAgent("[\"inbox:reply_conversations\"]", true);
        Root<Conversation> root = mock(Root.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        when(root.get("assignedAgentId")).thenReturn(mock(Path.class));
        when(conversations.exists(ArgumentMatchers.<Specification<Conversation>>any())).thenAnswer(call -> {
            Specification<Conversation> query = call.getArgument(0);
            query.toPredicate(root, null, cb);
            return true;
        });

        assertEquals("member", visibility.requireReplyMember("tenant", "user", "conversation"));
        verify(root, never()).get("channelType");
    }

    private void setAgent(String granted, boolean visible) throws Exception {
        var permissions = new ObjectMapper().readTree(
                "{\"inbox\":{\"access\":\"SOME\",\"granted\":" + granted + "}}");
        when(members.resolveActive("tenant", "user"))
                .thenReturn(Optional.of(new MemberPermissions("member", "AGENT", permissions)));
        when(conversations.exists(ArgumentMatchers.<Specification<Conversation>>any())).thenReturn(visible);
    }
}
