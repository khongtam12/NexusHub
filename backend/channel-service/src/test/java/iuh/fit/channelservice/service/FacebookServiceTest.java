package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.facebook.*;
import iuh.fit.channelservice.dto.request.FacebookOAuthStartRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.exception.FacebookApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class FacebookServiceTest {

    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private ContactClient contactClient;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private FacebookApiClient facebookApiClient;
    @Mock
    private FacebookProfileCache facebookProfileCache;
    @Mock
    private MessageClient messageClient;
    @Mock
    private InboundMessageOutboxService inboundMessageOutboxService;
    @Mock
    private InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    @Mock
    private FacebookMediaStorageService facebookMediaStorageService;
    @Mock
    private ChannelDeliveryTracker deliveryTracker;
    @Mock
    private ChannelConversationBindingRepository bindingRepository;

    @InjectMocks
    private FacebookService facebookService;

    @Test
    void verifyWebhookChallengeReturnsChallengeWhenTokenMatches() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));

        String challenge = facebookService.verifyWebhookChallenge("fb-1", "subscribe", "verify-token", "abc123");

        assertThat(challenge).isEqualTo("abc123");
    }

    @Test
    void verifyWebhookChallengeRejectsWrongToken() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));

        assertThatThrownBy(() -> facebookService.verifyWebhookChallenge("fb-1", "subscribe", "wrong", "abc123"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void verifyAppWebhookChallenge_dungTokenAppLevel() {
        ReflectionTestUtils.setField(facebookService, "appWebhookVerifyToken", "app-verify");

        String challenge = facebookService.verifyAppWebhookChallenge("subscribe", "app-verify", "abc123");

        assertThat(challenge).isEqualTo("abc123");
    }

    @Test
    void validateSignatureUsesSha256Hmac() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        String body = "{\"object\":\"page\"}";
        String signature = "sha256=" + facebookService.hmacSha256Hex("app-secret", body);

        assertThat(facebookService.validateSignature("fb-1", body, signature)).isTrue();
        assertThat(facebookService.validateSignature("fb-1", body, "sha256=bad")).isFalse();
    }

    @Test
    void registerPageSubscription_dungTokenVaFieldMacDinh() {
        facebookService.registerPageSubscription(channel());

        verify(facebookApiClient).subscribePage("page-token", "messages,messaging_postbacks,message_reactions");
    }

    @Test
    void startOAuth_taoAuthUrlVaStateDaKy() {
        configureOAuth();

        var response = facebookService.startOAuth("tenant-1", FacebookOAuthStartRequest.builder()
                .targetInboxId("inbox-1")
                .popupOrigin("http://localhost:3000")
                .build());

        assertThat(response.getAuthorizationUrl())
                .contains("https://www.facebook.com/v24.0/dialog/oauth")
                .contains("client_id=app-1")
                .contains("redirect_uri=http://localhost:8080/api/v1/public/facebook/oauth/callback")
                .contains("pages_show_list,pages_messaging,pages_manage_metadata,business_management")
                .contains("response_type=code")
                .contains("auth_type=rerequest");

     OAuthState state = facebookService.verifyOAuthState(response.getState());
        assertThat(state.getTenantId()).isEqualTo("tenant-1");
        assertThat(state.getTargetInboxId()).isEqualTo("inbox-1");
        assertThat(state.getPopupOrigin()).isEqualTo("http://localhost:3000");
    }

    @Test
    void handleInbound_luuMessageVoiChannelMessageIdDeMessageServiceBroadcastRealtime() {
        ReflectionTestUtils.setField(facebookService, "finTicketIngressSecret", "test-key");
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        when(deliveryTracker.claimInboundEvent("fb-1", "mid-1")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation("contact-1", ChannelType.FB_MESSENGER.name(),
                "tenant-1", "fb-1")).thenReturn("conversation-1");
        when(messageClient.saveMessage(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of("id", "message-1"));
        when(facebookProfileCache.getOrFetch("page-token", "page-1", "psid-1")).thenReturn(FacebookUserProfile.builder()
                .id("psid-1")
                .name("Van Chuong")
                .profilePic("https://example.test/avatar.jpg")
                .build());

        facebookService.handleInbound("fb-1", FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder()
                        .id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-1").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120000000L)
                                .message(FacebookMessage.builder()
                                        .mid("mid-1")
                                        .text("Xin chào")
                                        .build())
                                .build()))
                        .build()))
                .build());

        ArgumentCaptor<SaveMessageRequest> msgCaptor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(msgCaptor.capture());
        SaveMessageRequest request = msgCaptor.getValue();

        assertThat(request.getConversationId()).isEqualTo("conversation-1");
        assertThat(request.getTenantId()).isEqualTo("tenant-1");
        assertThat(request.getSenderId()).isEqualTo("contact-1");
        assertThat(request.getSenderType()).isEqualTo("CUSTOMER");
        assertThat(request.getSenderName()).isEqualTo("Van Chuong");
        assertThat(request.getDirection()).isEqualTo("INBOUND");
        assertThat(request.getContent()).isEqualTo("Xin chào");
        assertThat(request.getPayload()).containsEntry("finTicketProof", "PtUsawgV9MzZ5syGOgsRSCfMPo0r7vQr1XLAyBxxNMQ");
        assertThat(request.getChannelMessageId()).isEqualTo("facebook:fb-1:mid-1");
        assertThat(request.getSentAt()).isEqualTo(java.time.Instant.ofEpochMilli(1791120000000L));
        assertThat(request.getPayload())
                .containsEntry("source", "facebook_messenger")
                .containsEntry("channelId", "fb-1")
                .containsEntry("pageId", "page-1")
                .containsEntry("senderPsid", "psid-1")
                .containsEntry("senderName", "Van Chuong")
                .containsEntry("senderAvatar", "https://example.test/avatar.jpg")
                .containsEntry("facebookMid", "mid-1");
    }

    @Test
    void handleInbound_outboxEnabled_usesOutboxAsTheOnlyMessageDedupeBoundary() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        when(inboundOutboxFeatureFlags.isFacebookEnabled()).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation("contact-1", ChannelType.FB_MESSENGER.name(),
                "tenant-1", "fb-1")).thenReturn("conversation-1");

        facebookService.handleInbound("fb-1", FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder().id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-1").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120000000L)
                                .message(FacebookMessage.builder().mid("mid-outbox").text("Hello outbox").build())
                                .build())).build()))
                .build());

        verify(inboundMessageOutboxService).enqueue(org.mockito.ArgumentMatchers.eq("FACEBOOK"),
                org.mockito.ArgumentMatchers.eq("fb-1"),
                org.mockito.ArgumentMatchers.eq("facebook:fb-1:mid-outbox"),
                org.mockito.ArgumentMatchers.any(SaveMessageRequest.class));
        verify(deliveryTracker, never()).claimInboundEvent("fb-1", "mid-outbox");
        verify(messageClient, never()).saveMessage(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void handleInbound_voiceFacebook_duocSaoChepSangStorageTruocKhiLuuMessage() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        when(deliveryTracker.claimInboundEvent("fb-1", "mid-audio")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation("contact-1", ChannelType.FB_MESSENGER.name(),
                "tenant-1", "fb-1")).thenReturn("conversation-1");
        when(messageClient.saveMessage(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of("id", "message-audio"));
        when(facebookMediaStorageService.copyAudio("https://lookaside.fbsbx.com/voice", "tenant-1", "fb-1", "mid-audio"))
                .thenReturn(new FacebookMediaStorageService.StoredMedia("https://cdn.example/voice.ogg",
                        "facebook/tenant-1/fb-1/mid-audio/voice.ogg", "audio/ogg", 1234));

        facebookService.handleInbound("fb-1", FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder().id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-1").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120000000L)
                                .message(FacebookMessage.builder().mid("mid-audio")
                                        .attachments(List.of(FacebookAttachment.builder().type("audio")
                                                .payload(Map.of("url", "https://lookaside.fbsbx.com/voice")).build()))
                                        .build())
                                .build())).build()))
                .build());

        ArgumentCaptor<SaveMessageRequest> captor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(captor.capture());
        Map<String, Object> attachment = captor.getValue().getAttachments().get(0);
        assertThat(attachment).containsEntry("file_url", "https://cdn.example/voice.ogg")
                .containsEntry("storage_key", "facebook/tenant-1/fb-1/mid-audio/voice.ogg")
                .containsEntry("mime_type", "audio/ogg")
                .containsEntry("file_size_byte", 1234L)
                .containsEntry("upload_status", "READY");
        assertThat(((Map<?, ?>) attachment.get("facebook_payload")).get("url")).isNull();
    }

    @Test
    void handleAppInbound_timChannelTheoPageIdVaLuuMessage() {
        when(tenantChannelRepository.findAllFacebookByPageId("page-1")).thenReturn(List.of(channel()));
        when(deliveryTracker.claimInboundEvent("fb-1", "mid-2")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation("contact-1", ChannelType.FB_MESSENGER.name(),
                "tenant-1", "fb-1")).thenReturn("conversation-1");
        when(messageClient.saveMessage(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of("id", "message-2"));

        facebookService.handleAppInbound(FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder()
                        .id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-2").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120001000L)
                                .message(FacebookMessage.builder()
                                        .mid("mid-2")
                                        .text("Hello app webhook")
                                        .build())
                                .build()))
                        .build()))
                .build());

        ArgumentCaptor<SaveMessageRequest> msgCaptor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(msgCaptor.capture());
        assertThat(msgCaptor.getValue().getContent()).isEqualTo("Hello app webhook");
        assertThat(msgCaptor.getValue().getChannelMessageId()).isEqualTo("facebook:fb-1:mid-2");
    }

    @Test
    void sendOutboundText_truyenReplyToMidSangFacebookApi() {
        when(facebookApiClient.sendTextMessage("page-token", "psid-1", "oke", "mid-original"))
                .thenReturn("mid-new");

        String sentMid = facebookService.sendOutboundText(channel(), "psid-1", "oke", 0, null, "mid-original");

        assertThat(sentMid).isEqualTo("mid-new");
        verify(facebookApiClient).sendTextMessage("page-token", "psid-1", "oke", "mid-original");
    }

    @Test
    void privateDeliveryResumesWithoutSigningTheFirstImageOrRepeatingText() {
        var first = MessageAttachmentEvent.builder().id("first").mimeType("image/png").build();
        var second = MessageAttachmentEvent.builder().id("second").mimeType("image/jpeg").build();
        var signed = new java.util.ArrayList<String>();
        var progress = new java.util.ArrayList<String>();
        when(facebookApiClient.sendAttachmentMessage("page-token", "psid-1", "image",
                "https://storage.example/second", false)).thenReturn("mid-second");

        facebookService.sendPrivateOutbound(channel(), "psid-1", "caption", null,
                List.of(first, second), 2, attachment -> {
                    signed.add(attachment.getId());
                    return "https://storage.example/" + attachment.getId();
                }, (count, mid) -> progress.add(count + ":" + mid));

        assertThat(signed).containsExactly("second");
        assertThat(progress).containsExactly("3:mid-second");
        verify(facebookApiClient, never()).sendTextMessage("page-token", "psid-1", "caption", null);
    }

    @Test
    void privateDeliveryDoesNotExposeSignedUrlInProviderError() {
        String url = "https://storage.example/image?signature=test";
        when(facebookApiClient.sendAttachmentMessage("page-token", "psid-1", "image", url, false))
                .thenThrow(new FacebookApiException("Failed to fetch " + url, 100));
        var attachment = MessageAttachmentEvent.builder().id("attachment").mimeType("image/png").build();
        var progress = new java.util.ArrayList<Integer>();

        assertThatThrownBy(() -> facebookService.sendPrivateOutbound(channel(), "psid-1", null, null,
                List.of(attachment), 0, ignored -> url, (count, mid) -> progress.add(count)))
                .isInstanceOf(FacebookApiException.class)
                .hasMessage("Facebook could not deliver private chat attachment.")
                .hasNoCause();
        assertThat(progress).isEmpty();
    }

    @Test
    void messengerRejectsLegacySvgBeforeCallingGraph() {
        var attachment = MessageAttachmentEvent.builder().mimeType("image/svg+xml")
                .fileUrl("https://storage.example/image.svg").build();

        assertThatThrownBy(() -> facebookService.sendOutboundAttachments(channel(), "psid-1",
                List.of(attachment), 0, null)).hasMessageContaining("instead of SVG");
        org.mockito.Mockito.verifyNoInteractions(facebookApiClient);
    }

    @Test
    void handleInbound_apDungFacebookReactionVaoMessageGoc() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        when(inboundOutboxFeatureFlags.isFacebookEnabled()).thenReturn(false);
        when(deliveryTracker.claimInboundEvent("fb-1", "reaction:mid-original:psid-1:react:👍:1791120002000"))
                .thenReturn(true);
        when(messageClient.getMessageByChannelMessageId("tenant-1", "facebook:fb-1:mid-original"))
                .thenReturn(Map.of("data", Map.of("id", "message-1")));
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");
        when(facebookProfileCache.getOrFetch("page-token", "page-1", "psid-1")).thenReturn(FacebookUserProfile.builder()
                .id("psid-1")
                .name("Van Chuong")
                .profilePic("https://example.test/avatar.jpg")
                .build());

        facebookService.handleInbound("fb-1", FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder()
                        .id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-1").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120002000L)
                                .reaction(FacebookReaction.builder()
                                        .mid("mid-original")
                                        .action("react")
                                        .emoji("👍")
                                        .build())
                                .build()))
                        .build()))
                .build());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> reactionCaptor = ArgumentCaptor.forClass(Map.class);
        verify(messageClient).setReaction(org.mockito.ArgumentMatchers.eq("message-1"), reactionCaptor.capture());
        assertThat(reactionCaptor.getValue())
                .containsEntry("emoji", "👍")
                .containsEntry("user_id", "contact-1")
                .containsEntry("user_name", "Van Chuong")
                .containsEntry("user_avatar", "https://example.test/avatar.jpg")
                .containsEntry("action", "react");
    }

    @Test
    void handleInbound_reactionOutboxEnabled_queuesReactionWithoutLookingUpOriginalMessage() {
        when(tenantChannelRepository.findById("fb-1")).thenReturn(Optional.of(channel()));
        when(inboundOutboxFeatureFlags.isFacebookEnabled()).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(org.mockito.ArgumentMatchers.any())).thenReturn("contact-1");

        facebookService.handleInbound("fb-1", FacebookWebhookPayload.builder()
                .object("page")
                .entry(List.of(FacebookEntry.builder().id("page-1")
                        .messaging(List.of(FacebookMessaging.builder()
                                .sender(FacebookParty.builder().id("psid-1").build())
                                .recipient(FacebookParty.builder().id("page-1").build())
                                .timestamp(1791120002000L)
                                .reaction(FacebookReaction.builder().mid("mid-original").action("react").emoji("👍").build())
                                .build())).build()))
                .build());

        verify(inboundMessageOutboxService).enqueueReaction(org.mockito.ArgumentMatchers.eq("FACEBOOK"),
                org.mockito.ArgumentMatchers.eq("fb-1"),
                org.mockito.ArgumentMatchers.startsWith("reaction:mid-original:psid-1:"),
                org.mockito.ArgumentMatchers.any(iuh.fit.channelservice.dto.event.InboundReactionChangedEvent.class));
        verify(messageClient, never()).getMessageByChannelMessageId(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
        verify(deliveryTracker, never()).claimInboundEvent(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    private TenantChannel channel() {
        return TenantChannel.builder()
                .id("fb-1")
                .tenantId("tenant-1")
                .channelType(ChannelType.FB_MESSENGER)
                .isActive(true)
                .config(Map.of(
                        FacebookService.CONFIG_PAGE_ACCESS_TOKEN, "page-token",
                        FacebookService.CONFIG_PAGE_ID, "page-1",
                        FacebookService.CONFIG_APP_SECRET, "app-secret",
                        FacebookService.CONFIG_VERIFY_TOKEN, "verify-token"))
                .build();
    }

    private void configureOAuth() {
        ReflectionTestUtils.setField(facebookService, "oauthAppId", "app-1");
        ReflectionTestUtils.setField(facebookService, "oauthAppSecret", "app-secret");
        ReflectionTestUtils.setField(facebookService, "oauthRedirectUri",
                "http://localhost:8080/api/v1/public/facebook/oauth/callback");
        ReflectionTestUtils.setField(facebookService, "oauthAuthBaseUrl", "https://www.facebook.com");
        ReflectionTestUtils.setField(facebookService, "graphVersion", "v24.0");
        ReflectionTestUtils.setField(facebookService, "oauthScopes",
                "pages_show_list,pages_messaging,pages_manage_metadata");
        ReflectionTestUtils.setField(facebookService, "oauthStateTtlSeconds", 600L);
    }
}
