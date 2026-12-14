package iuh.fit.conversationservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.service.access.ConversationVisibility;
import iuh.fit.conversationservice.service.access.MemberPermissions;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternalCopilotContextTest {
    private final ConversationVisibility visibility = mock(ConversationVisibility.class);
    private final InternalConversationVisibilityController controller = new InternalConversationVisibilityController(visibility);

    @Test
    void excludesContactIdentifierWhenCrmPermissionIsMissing() throws Exception {
        var viewer = viewer("""
                {"copilot":{"access":"INCLUDED_USAGE"},"data_security":{"access":"NONE"}}
                """);
        when(visibility.requireVisibleConversation(viewer, "conversation"))
                .thenReturn(Conversation.builder().channelType("WEB_WIDGET").contactId("private-contact").build());

        var context = controller.copilotContext("conversation", "tenant", "agent");

        assertEquals("WEB_WIDGET", context.channel());
        assertFalse(context.crmAllowed());
        assertNull(context.contactId());
    }

    @Test
    void doesNotReturnContextForAnInvisibleConversation() throws Exception {
        var viewer = viewer("""
                {"copilot":{"access":"ALL"},"data_security":{"access":"ALL"}}
                """);
        when(visibility.requireVisibleConversation(viewer, "conversation"))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> controller.copilotContext("conversation", "tenant", "agent")).getStatusCode());
    }

    @Test
    void disabledCopilotDoesNotLookUpTheConversation() throws Exception {
        viewer("""
                {"copilot":{"access":"OFF"}}
                """);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.copilotContext("conversation", "tenant", "agent")).getStatusCode());
        verify(visibility).viewer("tenant", "agent");
        verifyNoMoreInteractions(visibility);
    }

    private ConversationVisibility.Viewer viewer(String permissions) throws Exception {
        var viewer = new ConversationVisibility.Viewer("tenant", "agent",
                new MemberPermissions("member", "AGENT", new ObjectMapper().readTree(permissions)));
        when(visibility.viewer("tenant", "agent")).thenReturn(viewer);
        return viewer;
    }
}
