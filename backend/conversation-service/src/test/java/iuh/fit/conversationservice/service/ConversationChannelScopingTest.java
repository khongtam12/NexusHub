package iuh.fit.conversationservice.service;

import feign.FeignException;
import iuh.fit.conversationservice.client.FinRoutingClient;
import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import iuh.fit.conversationservice.strategy.AssignmentStrategy;
import iuh.fit.conversationservice.strategy.AssignmentStrategyFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Cuộc hội thoại phải được tra theo đúng kênh chứ không phải chỉ theo contact.
 *
 * Contact được khoá theo (tenant, channelType, guestId) nên cùng một người nhắn
 * cho hai bot Telegram của cùng tenant sẽ ra cùng một contact; ngoài ra
 * identifyContact còn gộp contact của widget và của Telegram về làm một. Nếu tra
 * theo mỗi contactId thì tin nhắn rơi vào cuộc hội thoại của kênh khác, và câu
 * trả lời của agent bị gửi ra sai kênh - hoặc không gửi được ra ngoài.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationChannelScopingTest {

    private static final String CONTACT_ID = "contact-1";
    private static final String TENANT_ID = "tenant-1";
    private static final String TELEGRAM_BOT_A = "channel-bot-a";
    private static final String TELEGRAM_BOT_B = "channel-bot-b";
    private static final String WIDGET_CHANNEL = "channel-widget";

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private FinRoutingClient finRoutingClient;
    @Mock
    private AssignmentStrategyFactory assignmentStrategyFactory;
    @Mock
    private TeamInboxRepository teamInboxRepository;
    @Mock
    private TeamInboxChannelMappingRepository teamInboxChannelMappingRepository;
    @Mock
    private ConversationTransitionRecorder transitionRecorder;

    @InjectMocks
    private ConversationService conversationService;

    private Conversation conversation(String id, String channelId, String channelType) {
        return Conversation.builder()
                .id(id)
                .tenantId(TENANT_ID)
                .contactId(CONTACT_ID)
                .channelId(channelId)
                .channelType(channelType)
                .status(ConversationStatus.BOT_HANDLED)
                .unreadCount(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private void noConversationFound() {
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(any(), any()))
                .thenReturn(Optional.empty());
        when(conversationRepository.findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(any(),
                any())).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(invocation -> {
            Conversation saved = invocation.getArgument(0);
            saved.setId("conversation-moi");
            return saved;
        });
    }

    @Test
    void tinNhanTelegramKhongRoiVaoCuocHoiThoaiCuaWidget() {
        // Contact đã có hội thoại widget (mới nhất), nay nhắn qua Telegram.
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(CONTACT_ID, TELEGRAM_BOT_A))
                .thenReturn(Optional.empty());
        when(conversationRepository.findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "TELEGRAM")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(invocation -> {
            Conversation saved = invocation.getArgument(0);
            saved.setId("conversation-telegram");
            return saved;
        });

        String id = conversationService.getOrCreateActiveConversation(CONTACT_ID, "TELEGRAM", TENANT_ID,
                TELEGRAM_BOT_A);

        assertThat(id).isEqualTo("conversation-telegram");
        // Không được dùng tới truy vấn cũ (chỉ theo contactId) nữa.
        verify(conversationRepository, never()).findFirstByContactIdOrderByCreatedAtDesc(any());

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(captor.capture());
        assertThat(captor.getValue().getChannelId()).isEqualTo(TELEGRAM_BOT_A);
        assertThat(captor.getValue().getChannelType()).isEqualTo("TELEGRAM");
    }

    @Test
    void haiBotTelegramCuaCungTenantThiTachHaiCuocHoiThoai() {
        // Bot A đã có hội thoại; cùng người đó nhắn cho bot B.
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(CONTACT_ID, TELEGRAM_BOT_B))
                .thenReturn(Optional.empty());
        when(conversationRepository.findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "TELEGRAM")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(invocation -> {
            Conversation saved = invocation.getArgument(0);
            saved.setId("conversation-bot-b");
            return saved;
        });

        String id = conversationService.getOrCreateActiveConversation(CONTACT_ID, "TELEGRAM", TENANT_ID,
                TELEGRAM_BOT_B);

        assertThat(id).isEqualTo("conversation-bot-b");
        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(captor.capture());
        assertThat(captor.getValue().getChannelId()).isEqualTo(TELEGRAM_BOT_B);
    }

    @Test
    void cungMotKenhThiVanTaiDungCuocHoiThoaiCu() {
        Conversation existing = conversation("conversation-cu", TELEGRAM_BOT_A, "TELEGRAM");
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(CONTACT_ID, TELEGRAM_BOT_A))
                .thenReturn(Optional.of(existing));

        String id = conversationService.getOrCreateActiveConversation(CONTACT_ID, "TELEGRAM", TENANT_ID,
                TELEGRAM_BOT_A);

        assertThat(id).isEqualTo("conversation-cu");
        verifyNoInteractions(finRoutingClient, assignmentStrategyFactory);
    }

    @Test
    void liveWidgetStartsWithFinEvenWhenInboxUsesBalanced() {
        noConversationFound();
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue(TENANT_ID))
                .thenReturn(Optional.of(balancedInbox()));
        when(finRoutingClient.initialRouting(TENANT_ID, "WEB_WIDGET", WIDGET_CHANNEL))
                .thenReturn(new FinRoutingClient.InitialRouting(true));

        conversationService.getOrCreateActiveConversation(CONTACT_ID, "WEB_WIDGET", TENANT_ID, WIDGET_CHANNEL);

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(ConversationStatus.BOT_HANDLED);
        assertThat(captor.getValue().getAssignedAgentId()).isNull();
        verifyNoInteractions(assignmentStrategyFactory);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nonLiveOrUnavailableFinKeepsHumanAssignment(boolean routingUnavailable) {
        noConversationFound();
        TeamInbox inbox = balancedInbox();
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue(TENANT_ID)).thenReturn(Optional.of(inbox));
        var routingCall = when(finRoutingClient.initialRouting(TENANT_ID, "WEB_WIDGET", WIDGET_CHANNEL));
        if (routingUnavailable) {
            routingCall.thenThrow(mock(FeignException.class));
        } else {
            routingCall.thenReturn(new FinRoutingClient.InitialRouting(false));
        }
        AssignmentStrategy strategy = mock(AssignmentStrategy.class);
        when(assignmentStrategyFactory.getStrategy(AssignmentMethod.BALANCED)).thenReturn(strategy);
        when(strategy.selectAgent(any(), any())).thenAnswer(call -> {
            Conversation pending = call.getArgument(1);
            assertThat(pending.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
            return Optional.of("member-1");
        });

        conversationService.getOrCreateActiveConversation(CONTACT_ID, "WEB_WIDGET", TENANT_ID, WIDGET_CHANNEL);

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(strategy).selectAgent(org.mockito.ArgumentMatchers.eq(inbox), captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(captor.getValue().getAssignedAgentId()).isEqualTo("member-1");
    }

    private TeamInbox balancedInbox() {
        return TeamInbox.builder().id("inbox-1").tenantId(TENANT_ID).name("Support")
                .assignmentMethod(AssignmentMethod.BALANCED).build();
    }

    /**
     * Toàn bộ dữ liệu hiện có đều có channel_id NULL. Nếu lọc thẳng theo channelId
     * thì mọi khách widget đang chat sẽ bị mở hội thoại mới ở tin nhắn kế tiếp.
     */
    @Test
    void hoiThoaiCuChuaCoChannelIdThiVanTaiDungVaDuocDienChannelId() {
        Conversation legacy = conversation("conversation-legacy", null, "WEB_WIDGET");
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(CONTACT_ID, WIDGET_CHANNEL))
                .thenReturn(Optional.empty());
        when(conversationRepository.findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "WEB_WIDGET")).thenReturn(Optional.of(legacy));

        String id = conversationService.getOrCreateActiveConversation(CONTACT_ID, "WEB_WIDGET", TENANT_ID,
                WIDGET_CHANNEL);

        assertThat(id).isEqualTo("conversation-legacy");
        assertThat(legacy.getChannelId()).isEqualTo(WIDGET_CHANNEL);
        verify(conversationRepository).save(legacy);
    }

    /**
     * Hội thoại cũ chưa có channel_id nhưng thuộc loại kênh khác thì không được
     * dùng lại - đây chính là ca widget/Telegram lẫn vào nhau sau khi merge contact.
     */
    @Test
    void hoiThoaiCuKhacLoaiKenhThiKhongDuocTaiDung() {
        when(conversationRepository.findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(CONTACT_ID, TELEGRAM_BOT_A))
                .thenReturn(Optional.empty());
        // Truy vấn fallback đã lọc theo channelType nên hội thoại widget không lọt vào.
        when(conversationRepository.findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "TELEGRAM")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(invocation -> {
            Conversation saved = invocation.getArgument(0);
            saved.setId("conversation-telegram-moi");
            return saved;
        });

        String id = conversationService.getOrCreateActiveConversation(CONTACT_ID, "TELEGRAM", TENANT_ID,
                TELEGRAM_BOT_A);

        assertThat(id).isEqualTo("conversation-telegram-moi");
        verify(conversationRepository).findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "TELEGRAM");
    }

    @Test
    void khongTruyenChannelIdThiChiTraTheoLoaiKenh() {
        noConversationFound();

        conversationService.getOrCreateActiveConversation(CONTACT_ID, "WEB_WIDGET", TENANT_ID, null);

        // channelId rỗng thì bỏ qua truy vấn khớp chính xác, tránh sinh câu SQL
        // "channel_id = null" không bao giờ khớp.
        verify(conversationRepository, never())
                .findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(any(), any());
        verify(conversationRepository).findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                CONTACT_ID, "WEB_WIDGET");
    }

    @Test
    void khongTruyenChannelTypeThiMacDinhWebWidget() {
        noConversationFound();
        TeamInbox inbox = TeamInbox.builder().id("inbox-1").name("General").build();
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue(TENANT_ID)).thenReturn(Optional.of(inbox));

        conversationService.getOrCreateActiveConversation(CONTACT_ID, null, TENANT_ID, null);

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(captor.capture());
        assertThat(captor.getValue().getChannelType()).isEqualTo("WEB_WIDGET");
    }
}
