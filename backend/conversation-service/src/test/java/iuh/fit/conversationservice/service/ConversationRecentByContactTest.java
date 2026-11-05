package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationRecentByContactTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CONTACT_ID = "contact-1";
    private static final String CONVERSATION_ID = "conversation-1";

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ContactServiceClient contactServiceClient;
    @Spy
    private ConversationMapper conversationMapper = new ConversationMapper();

    @InjectMocks
    private ConversationService conversationService;

    private Conversation conversation(String id, String contactId) {
        return Conversation.builder()
                .id(id)
                .tenantId(TENANT_ID)
                .contactId(contactId)
                .status(ConversationStatus.RESOLVED)
                .build();
    }

    private void currentConversationHasContact(String contactId) {
        when(conversationRepository.findByIdAndTenantId(CONVERSATION_ID, TENANT_ID))
                .thenReturn(Optional.of(conversation(CONVERSATION_ID, contactId)));
    }

    @Test
    void looksUpOtherConversationsOfTheSameContactInsideTheTenant() {
        currentConversationHasContact(CONTACT_ID);
        Page<Conversation> recent = new PageImpl<>(
                List.of(conversation("conversation-2", CONTACT_ID)), PageRequest.of(0, 1), 3);
        when(conversationRepository.findRecentByContact(eq(TENANT_ID), eq(CONTACT_ID), eq(CONVERSATION_ID), any()))
                .thenReturn(recent);

        ConversationPageResponse response = conversationService.getRecentConversations(
                CONVERSATION_ID, TENANT_ID, 0, 1);

        assertThat(response.getConversations()).extracting("id").containsExactly("conversation-2");
        assertThat(response.isHasMore()).isTrue();
        assertThat(response.getTotalElements()).isEqualTo(3);
    }

    @Test
    void rejectsConversationOutsideTheTenant() {
        when(conversationRepository.findByIdAndTenantId(CONVERSATION_ID, TENANT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> conversationService.getRecentConversations(CONVERSATION_ID, TENANT_ID, 0, 5))
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.CONVERSATION_NOT_EXISTED));
        verify(conversationRepository, never()).findRecentByContact(any(), any(), any(), any());
    }

    @Test
    void conversationWithoutContactReturnsAnEmptyPage() {
        currentConversationHasContact(null);

        ConversationPageResponse response = conversationService.getRecentConversations(
                CONVERSATION_ID, TENANT_ID, 0, 5);

        assertThat(response.getConversations()).isEmpty();
        assertThat(response.isHasMore()).isFalse();
        verify(conversationRepository, never()).findRecentByContact(any(), any(), any(), any());
    }

    @Test
    void capsThePageSize() {
        currentConversationHasContact(CONTACT_ID);
        when(conversationRepository.findRecentByContact(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        conversationService.getRecentConversations(CONVERSATION_ID, TENANT_ID, 0, 500);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(conversationRepository).findRecentByContact(any(), any(), any(), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
    }
}
