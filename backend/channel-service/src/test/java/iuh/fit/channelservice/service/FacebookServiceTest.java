package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.request.FacebookOAuthStartRequest;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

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
    private MessageClient messageClient;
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

        verify(facebookApiClient).subscribePage("page-token", "messages,messaging_postbacks");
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

        FacebookService.OAuthState state = facebookService.verifyOAuthState(response.getState());
        assertThat(state.getTenantId()).isEqualTo("tenant-1");
        assertThat(state.getTargetInboxId()).isEqualTo("inbox-1");
        assertThat(state.getPopupOrigin()).isEqualTo("http://localhost:3000");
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
