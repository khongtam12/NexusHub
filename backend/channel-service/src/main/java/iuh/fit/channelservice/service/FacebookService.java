package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.facebook.*;
import iuh.fit.channelservice.exception.FacebookApiException;
import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.event.InboundReactionChangedEvent;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthStartRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.FacebookConnectionResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthStartResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthPageSelectionResponse;
import iuh.fit.channelservice.dto.facebook.FacebookOAuthPendingSelection;
import iuh.fit.channelservice.util.SecretCipher;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.FailureClassifier;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
@Slf4j
public class FacebookService {

    public static final String CONFIG_PAGE_ACCESS_TOKEN = "pageAccessToken";
    public static final String CONFIG_PAGE_ID = "pageId";
    public static final String CONFIG_APP_SECRET = "appSecret";
    public static final String CONFIG_VERIFY_TOKEN = "verifyToken";
    public static final String CONFIG_CONNECTED_AT = "connectedAt";
    public static final String CONFIG_SUBSCRIBED_FIELDS = "subscribedFields";
    public static final String CONFIG_LAST_INBOUND_ERROR = "lastInboundError";
    public static final String CONFIG_LAST_INBOUND_ERROR_AT = "lastInboundErrorAt";

    private static final String UNSUPPORTED_CONTENT_PLACEHOLDER = "[Unsupported Facebook message type]";
    private static final String DEFAULT_GUEST_NAME = "Facebook User";
    private static final int MAX_STORED_ERROR_LENGTH = 500;
    private static final int MAX_FACEBOOK_TEXT_LENGTH = 2000;
    private static final String DEFAULT_SUBSCRIBED_FIELDS = "messages,messaging_postbacks,message_reactions";
    private static final String DEFAULT_OAUTH_SCOPES =
            "pages_show_list,pages_messaging,pages_manage_metadata,business_management";

    private final TenantChannelRepository tenantChannelRepository;
    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final FacebookApiClient facebookApiClient;
    private final FacebookProfileCache facebookProfileCache;
    private final StringRedisTemplate redisTemplate;
    private final SecretCipher secretCipher;
    private final MessageClient messageClient;
    private final InboundMessageOutboxService inboundMessageOutboxService;
    private final InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    private final FacebookMediaStorageService facebookMediaStorageService;
    private final ChannelDeliveryTracker deliveryTracker;
    private final ChannelConversationBindingRepository bindingRepository;
    private final WebhookRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private static final int MAX_BODY_BYTES = 64 * 1024;

    @Value("${FIN_TICKET_INGRESS_SECRET:}")
    private String finTicketIngressSecret;

    @Value("${facebook.webhook.public-base-url:}")
    private String webhookPublicBaseUrl;
    @Value("${facebook.webhook.verify-token:}")
    private String appWebhookVerifyToken;
    @Value("${facebook.oauth.app-id:}")
    private String oauthAppId;
    @Value("${facebook.oauth.app-secret:}")
    private String oauthAppSecret;
    @Value("${facebook.oauth.redirect-uri:}")
    private String oauthRedirectUri;
    @Value("${facebook.oauth.auth-base-url:https://www.facebook.com}")
    private String oauthAuthBaseUrl;
    @Value("${facebook.graph.version:v24.0}")
    private String graphVersion;
    @Value("${facebook.oauth.scopes:" + DEFAULT_OAUTH_SCOPES + "}")
    private String oauthScopes;
    @Value("${facebook.oauth.state-ttl-seconds:600}")
    private long oauthStateTtlSeconds;

    public FacebookOAuthStartResponse startOAuth(String tenantId, FacebookOAuthStartRequest request) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("Missing tenant for Facebook OAuth.");
        }
        requireOAuthConfig();
        String state = signState(tenantId, request != null ? request.getTargetInboxId() : null,
                request != null ? request.getChannelId() : null,
                request != null ? request.getPopupOrigin() : null);
        String authorizationUrl = UriComponentsBuilder
                .fromUriString(trimTrailingSlash(oauthAuthBaseUrl) + "/" + trimSlashes(graphVersion) + "/dialog/oauth")
                .queryParam("client_id", oauthAppId)
                .queryParam("redirect_uri", oauthRedirectUri)
                .queryParam("state", state)
                .queryParam("scope", effectiveOAuthScopes())
                .queryParam("response_type", "code")
                .queryParam("auth_type", "rerequest")
                .build()
                .toUriString();
        return FacebookOAuthStartResponse.builder()
                .authorizationUrl(authorizationUrl)
                .state(state)
                .build();
    }

    public OAuthState verifyOAuthState(String state) {
        requireOAuthConfig();
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("Missing Facebook OAuth state.");
        }
        String[] parts = state.split("\\.", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid Facebook OAuth state.");
        }

        byte[] payloadBytes = decodeBase64Url(parts[0]);
        String expectedSignature = hmacSha256Base64Url(oauthAppSecret, parts[0]);
        if (!MessageDigest.isEqual(expectedSignature.getBytes(StandardCharsets.UTF_8),
                parts[1].getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid Facebook OAuth state signature.");
        }

        try {
            String payload = new String(payloadBytes, StandardCharsets.UTF_8);
            String[] fields = payload.split("\n", -1);
            if (fields.length != 4 && fields.length != 5) {
                throw new IllegalArgumentException("Invalid Facebook OAuth state payload.");
            }
            OAuthState parsed = new OAuthState();
            parsed.setTenantId(blankToNull(fields[0]));
            parsed.setTargetInboxId(blankToNull(fields[1]));
            // Four fields are accepted for OAuth windows opened just before this deployment.
            boolean legacyState = fields.length == 4;
            parsed.setChannelId(legacyState ? null : blankToNull(fields[2]));
            parsed.setPopupOrigin(blankToNull(fields[legacyState ? 2 : 3]));
            parsed.setIssuedAt(Long.parseLong(fields[legacyState ? 3 : 4]));
            long issuedAt = parsed.getIssuedAt() != null ? parsed.getIssuedAt() : 0L;
            if (issuedAt <= 0 || Instant.now().getEpochSecond() - issuedAt > oauthStateTtlSeconds) {
                throw new IllegalArgumentException("Facebook OAuth state expired.");
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid Facebook OAuth state payload.", ex);
        }
    }

    public FacebookOAuthPageSelectionResponse prepareOAuthPageSelection(String code, OAuthState state) {
        requireOAuthConfig();
        String userAccessToken = facebookApiClient.exchangeCodeForUserAccessToken(
                oauthAppId, oauthAppSecret, oauthRedirectUri, code);
        List<FacebookPageAccount> pages = facebookApiClient.getManagedPages(userAccessToken);
        if (pages.isEmpty()) {
            throw new IllegalStateException("No Facebook Page was granted to this app.");
        }
        String selectionToken = UUID.randomUUID().toString();
        try {
            String json = objectMapper.writeValueAsString(FacebookOAuthPendingSelection.builder().state(state).pages(pages).build());
            redisTemplate.opsForValue().set("facebook:oauth:selection:" + selectionToken, secretCipher.encrypt(json),
                    java.time.Duration.ofSeconds(oauthStateTtlSeconds));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not store Facebook Page selection.", ex);
        }
        return FacebookOAuthPageSelectionResponse.builder().selectionToken(selectionToken)
                .pages(pages.stream().map(page -> FacebookOAuthPageSelectionResponse.Page.builder()
                        .id(page.getId()).name(page.getName())
                        .connectionStatus(pageConnectionStatus(state.getTenantId(), page.getId()))
                        .reason(pageConnectionReason(state.getTenantId(), page.getId()))
                        .build()).toList()).build();
    }

    private String pageConnectionStatus(String tenantId, String pageId) {
        List<TenantChannel> connected = tenantChannelRepository.findAllFacebookByPageId(pageId);
        if (connected.isEmpty()) return "AVAILABLE";
        return connected.stream().anyMatch(channel -> tenantId.equals(channel.getTenantId()))
                ? "CONNECTED_IN_CURRENT_WORKSPACE" : "CONNECTED_IN_OTHER_WORKSPACE";
    }

    private String pageConnectionReason(String tenantId, String pageId) {
        return switch (pageConnectionStatus(tenantId, pageId)) {
            case "CONNECTED_IN_CURRENT_WORKSPACE" -> "This Page is already connected in this workspace.";
            case "CONNECTED_IN_OTHER_WORKSPACE" -> "This Page is already connected to another workspace.";
            default -> null;
        };
    }

    public FacebookOAuthPendingSelection consumeOAuthPageSelection(String selectionToken, String pageId) {
        if (selectionToken == null || selectionToken.isBlank() || pageId == null || pageId.isBlank())
            throw new IllegalArgumentException("Missing Facebook Page selection.");
        String key = "facebook:oauth:selection:" + selectionToken;
        String stored = redisTemplate.opsForValue().getAndDelete(key);
        if (stored == null) throw new IllegalArgumentException("Facebook Page selection expired. Please try again.");
        try {
            FacebookOAuthPendingSelection pending = objectMapper.readValue(secretCipher.decrypt(stored), FacebookOAuthPendingSelection.class);
            if (pending.getPages() == null || pending.getPages().stream().noneMatch(p -> pageId.equals(p.getId())))
                throw new IllegalArgumentException("Selected Facebook Page was not granted to this app.");
            return pending;
        } catch (IllegalArgumentException ex) { throw ex;
        } catch (Exception ex) { throw new IllegalArgumentException("Invalid Facebook Page selection.", ex); }
    }

    public String serverAppSecret() {
        requireOAuthConfig();
        return oauthAppSecret;
    }

    public String verifyWebhookChallenge(String channelId, String mode, String verifyToken, String challenge) {
        TenantChannel channel = requireFacebookChannel(channelId);
        String expected = configValue(channel, CONFIG_VERIFY_TOKEN);
        if (!"subscribe".equals(mode) || expected == null || verifyToken == null
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                        verifyToken.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Facebook webhook verify token does not match.");
        }
        return challenge;
    }

    public String verifyAppWebhookChallenge(String mode, String verifyToken, String challenge) {
        if (!"subscribe".equals(mode) || appWebhookVerifyToken == null || appWebhookVerifyToken.isBlank()
                || verifyToken == null
                || !MessageDigest.isEqual(appWebhookVerifyToken.getBytes(StandardCharsets.UTF_8),
                        verifyToken.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Facebook app webhook verify token does not match.");
        }
        return challenge;
    }

    public boolean validateSignature(String channelId, String rawBody, String signatureHeader) {
        TenantChannel channel = requireFacebookChannel(channelId);
        String appSecret = configValue(channel, CONFIG_APP_SECRET);
        if (appSecret == null || appSecret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }

        String expected = "sha256=" + hmacSha256Hex(appSecret, rawBody != null ? rawBody : "");
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8));
    }

    public boolean validateAppSignature(String rawBody, String signatureHeader) {
        if (oauthAppSecret == null || oauthAppSecret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }

        String expected = "sha256=" + hmacSha256Hex(oauthAppSecret, rawBody != null ? rawBody : "");
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8));
    }

    String hmacSha256Hex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot compute Facebook webhook signature.", ex);
        }
    }

    private String signState(String tenantId, String targetInboxId, String channelId, String popupOrigin) {
        try {
            String payload = safeStateField(tenantId) + "\n"
                    + safeStateField(targetInboxId) + "\n"
                    + safeStateField(channelId) + "\n"
                    + safeStateField(popupOrigin != null && !popupOrigin.isBlank() ? popupOrigin : "*") + "\n"
                    + Instant.now().getEpochSecond();
            String encodedPayload = encodeBase64Url(payload.getBytes(StandardCharsets.UTF_8));
            return encodedPayload + "." + hmacSha256Base64Url(oauthAppSecret, encodedPayload);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot create Facebook OAuth state.", ex);
        }
    }

    private String hmacSha256Base64Url(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return encodeBase64Url(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot compute Facebook OAuth state signature.", ex);
        }
    }

    public void handleInbound(String channelId, FacebookWebhookPayload payload) {
        TenantChannel channel = requireFacebookChannel(channelId);
        if (!channel.isActive()) {
            throw new IllegalStateException("Facebook channel is paused.");
        }
        if (payload == null || payload.getEntry() == null || !"page".equalsIgnoreCase(payload.getObject())) {
            log.debug("Ignoring unsupported Facebook webhook payload for channelId={}", channelId);
            return;
        }

        String pageId = configValue(channel, CONFIG_PAGE_ID);
        for (FacebookEntry entry : payload.getEntry()) {
            if (entry == null || entry.getMessaging() == null) {
                continue;
            }
            if (pageId != null && entry.getId() != null && !pageId.equals(entry.getId())) {
                log.warn("Ignoring Facebook entry for a different page. channelId={} expectedPageId={} entryPageId={}",
                        channelId, pageId, entry.getId());
                continue;
            }
            persistMessagingEvents(channel, channelId, pageId, entry.getMessaging());
        }
    }

    public void handleAppInbound(FacebookWebhookPayload payload) {
        if (payload == null || payload.getEntry() == null || !"page".equalsIgnoreCase(payload.getObject())) {
            log.debug("Ignoring unsupported Facebook app webhook payload");
            return;
        }

        for (FacebookEntry entry : payload.getEntry()) {
            if (entry == null || entry.getId() == null || entry.getId().isBlank() || entry.getMessaging() == null) {
                continue;
            }
            List<TenantChannel> channels = tenantChannelRepository.findAllFacebookByPageId(entry.getId());
            if (channels.isEmpty()) {
                log.warn("Ignoring Facebook webhook for unconnected pageId={}", entry.getId());
                continue;
            }
            if (channels.size() != 1) {
                log.error("Rejecting ambiguous Facebook webhook pageId={} channelCount={}; repair duplicate Page connections",
                        entry.getId(), channels.size());
                continue;
            }
            TenantChannel channel = channels.get(0);
            if (!channel.isActive()) {
                throw new IllegalStateException("Facebook channel is paused: " + channel.getId());
            }
            persistMessagingEvents(channel, channel.getId(), entry.getId(), entry.getMessaging());
        }
    }

    private void persistMessagingEvents(TenantChannel channel, String channelId, String pageId,
            List<FacebookMessaging> events) {
        for (FacebookMessaging event : events) {
            if (isInboundCustomerReaction(event, pageId)) {
                String externalEventId = reactionEventId(event);
                FacebookReaction reaction = event.getReaction();
                log.info("Received Facebook reaction channelId={} pageId={} senderPsid={} mid={} action={} emoji={}",
                        channelId, pageId, event.getSender().getId(), reaction.getMid(), reaction.getAction(),
                        reaction.getEmoji());
                boolean outboxEnabled = inboundOutboxFeatureFlags.isFacebookEnabled();
                if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channelId, externalEventId)) {
                    continue;
                }

                try {
                    persistInboundReaction(channel, channelId, pageId, externalEventId, event);
                } catch (RuntimeException ex) {
                    if (!outboxEnabled) {
                        deliveryTracker.releaseInboundEvent(channelId, externalEventId);
                    }
                    throw ex;
                }
                continue;
            }

            if (!isInboundCustomerMessage(event, pageId)) {
                continue;
            }

            FacebookMessage message = event.getMessage();
            String externalEventId = message.getMid();
            if (externalEventId == null || externalEventId.isBlank()) {
                externalEventId = event.getTimestamp() + ":" + event.getSender().getId();
            }

            // The outbox unique key is the durable deduplication boundary. Keeping a second
            // delivery-tracker claim here creates an avoidable loss window: if persisting the
            // outbox fails and releasing the claim also fails, a Facebook retry is discarded.
            // Keep the legacy tracker only while the direct Message Service fallback is enabled.
            boolean outboxEnabled = inboundOutboxFeatureFlags.isFacebookEnabled();
            if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channelId, externalEventId)) {
                continue;
            }

            try {
                persistInboundMessage(channel, channelId, pageId, event);
            } catch (RuntimeException ex) {
                if (!outboxEnabled) {
                    deliveryTracker.releaseInboundEvent(channelId, externalEventId);
                }
                throw ex;
            }
        }
    }

    private boolean isInboundCustomerMessage(FacebookMessaging event, String pageId) {
        if (event == null || event.getSender() == null || event.getSender().getId() == null) {
            return false;
        }
        FacebookMessage message = event.getMessage();
        if (message == null) {
            return false;
        }
        if (Boolean.TRUE.equals(message.getIsEcho())) {
            return false;
        }
        return pageId == null || !pageId.equals(event.getSender().getId());
    }

    private boolean isInboundCustomerReaction(FacebookMessaging event, String pageId) {
        if (event == null || event.getSender() == null || event.getSender().getId() == null) {
            return false;
        }
        FacebookReaction reaction = event.getReaction();
        if (reaction == null || reaction.getMid() == null || reaction.getMid().isBlank()) {
            return false;
        }
        return pageId == null || !pageId.equals(event.getSender().getId());
    }

    private String reactionEventId(FacebookMessaging event) {
        FacebookReaction reaction = event.getReaction();
        return "reaction:" + reaction.getMid() + ":" + event.getSender().getId() + ":"
                + firstNonBlank(reaction.getAction(), "react") + ":" + firstNonBlank(reaction.getEmoji(), "")
                + ":" + (event.getTimestamp() != null ? event.getTimestamp() : 0L);
    }

    private void persistInboundMessage(TenantChannel channel, String channelId, String pageId, FacebookMessaging event) {
        String senderId = event.getSender().getId();
        String guestId = "fb:" + firstNonBlank(pageId, "unknown") + ":" + senderId;
        FacebookUserProfile profile = fetchUserProfile(channel, senderId);
        String senderName = firstNonBlank(profile != null ? profile.displayName() : null, DEFAULT_GUEST_NAME);
        String senderAvatar = profile != null ? profile.getProfilePic() : null;

        Map<String, Object> contactAttributes = new HashMap<>();
        contactAttributes.put("facebookPsid", senderId);
        contactAttributes.put("facebookPageId", firstNonBlank(pageId, ""));
        if (profile != null) {
            if (profile.getFirstName() != null) contactAttributes.put("facebookFirstName", profile.getFirstName());
            if (profile.getLastName() != null) contactAttributes.put("facebookLastName", profile.getLastName());
            if (profile.getId() != null) contactAttributes.put("facebookProfileId", profile.getId());
            if (senderAvatar != null) contactAttributes.put("facebookProfilePic", senderAvatar);
        }

        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(guestId)
                .name(senderName)
                .channelType(ChannelType.FB_MESSENGER.name())
                .avatarUrl(senderAvatar)
                .customAttributes(contactAttributes)
                .build();
        String contactId = contactClient.getOrCreateGuestContact(contactReq);

        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                ChannelType.FB_MESSENGER.name(),
                channel.getTenantId(),
                channel.getId());

        bindingRepository.upsert(conversationId, channel.getId(), senderId, senderId);

        FacebookMessage facebookMessage = event.getMessage();
        String channelMessageId = facebookMessage != null && facebookMessage.getMid() != null
                && !facebookMessage.getMid().isBlank()
                        ? "facebook:" + channel.getId() + ":" + facebookMessage.getMid()
                        : "facebook:" + channel.getId() + ":" + event.getTimestamp() + ":" + senderId;
        Map<String, Object> payload = new HashMap<>();
        payload.put("source", "facebook_messenger");
        String content = resolveContent(event.getMessage());
        if (finTicketIngressSecret != null && !finTicketIngressSecret.isBlank() && content != null) {
            // Bind the verified Meta webhook to this contact, conversation and exact text.
            String claim = String.join("\n", "fin-ticket-v1", channel.getTenantId(), channel.getId(),
                    conversationId, contactId, channelMessageId, content);
            payload.put("finTicketProof", hmacSha256Base64Url(finTicketIngressSecret, claim));
        }
        payload.put("channelId", channel.getId());
        payload.put("pageId", firstNonBlank(pageId, ""));
        payload.put("senderPsid", senderId);
        payload.put("senderName", senderName);
        if (senderAvatar != null) payload.put("senderAvatar", senderAvatar);
        payload.put("facebookMid", facebookMessage != null ? firstNonBlank(facebookMessage.getMid(), "") : "");
        payload.put("facebookTimestamp", event.getTimestamp() != null ? event.getTimestamp() : 0L);
        if (facebookMessage != null && facebookMessage.getReplyTo() != null
                && facebookMessage.getReplyTo().getMid() != null && !facebookMessage.getReplyTo().getMid().isBlank()) {
            payload.put("facebookReplyToMid", facebookMessage.getReplyTo().getMid());
            payload.put("facebookReplyToChannelMessageId",
                    "facebook:" + channel.getId() + ":" + facebookMessage.getReplyTo().getMid());
        }

        List<Map<String, Object>> attachments = toMessageAttachments(channel, facebookMessage);
        if (!attachments.isEmpty()) {
            payload.put("facebookAttachments", attachments);
        }

        SaveMessageRequest msgReq = SaveMessageRequest.builder()
                .conversationId(conversationId)
                .tenantId(channel.getTenantId())
                .senderId(contactId)
                .senderName(senderName)
                .senderType("CUSTOMER")
                .direction("INBOUND")
                .messageType(!attachments.isEmpty() ? "MEDIA" : "TEXT")
                .content(content)
                .channelMessageId(channelMessageId)
                .sentAt(event.getTimestamp() != null
                        ? Instant.ofEpochMilli(event.getTimestamp())
                        : Instant.now())
                .payload(payload)
                .reply(null)
                .attachments(attachments)
                .build();
        boolean queued;
        if (inboundOutboxFeatureFlags.isFacebookEnabled()) {
            queued = inboundMessageOutboxService.enqueue("FACEBOOK", channelId, channelMessageId, msgReq);
        } else {
            messageClient.saveMessage(msgReq);
            queued = true;
        }
        log.info("Queued Facebook inbound message channelId={} pageId={} senderPsid={} guestId={} contactId={} conversationId={} queued={} mid={}",
                channelId, pageId, senderId, guestId, contactId, conversationId, queued,
                facebookMessage != null ? facebookMessage.getMid() : null);
        clearInboundFailure(channel);
    }

    private void persistInboundReaction(TenantChannel channel, String channelId, String pageId,
            String externalEventId, FacebookMessaging event) {
        FacebookReaction reaction = event.getReaction();
        String targetChannelMessageId = "facebook:" + channel.getId() + ":" + reaction.getMid();

        String senderId = event.getSender().getId();
        String guestId = "fb:" + firstNonBlank(pageId, "unknown") + ":" + senderId;
        FacebookUserProfile profile = fetchUserProfile(channel, senderId);
        String senderName = firstNonBlank(profile != null ? profile.displayName() : null, DEFAULT_GUEST_NAME);
        String senderAvatar = profile != null ? profile.getProfilePic() : null;

        Map<String, Object> contactAttributes = new HashMap<>();
        contactAttributes.put("facebookPsid", senderId);
        contactAttributes.put("facebookPageId", firstNonBlank(pageId, ""));
        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(guestId)
                .name(senderName)
                .channelType(ChannelType.FB_MESSENGER.name())
                .avatarUrl(senderAvatar)
                .customAttributes(contactAttributes)
                .build();
        String contactId = contactClient.getOrCreateGuestContact(contactReq);

        if (inboundOutboxFeatureFlags.isFacebookEnabled()) {
            inboundMessageOutboxService.enqueueReaction("FACEBOOK", channelId, externalEventId,
                    InboundReactionChangedEvent.builder()
                            .tenantId(channel.getTenantId())
                            .targetChannelMessageId(targetChannelMessageId)
                            .userId(contactId)
                            .userName(senderName)
                            .userAvatar(senderAvatar)
                            .emoji(firstNonBlank(reaction.getEmoji(), "👍"))
                            .action(firstNonBlank(reaction.getAction(), "react"))
                            .build());
        } else {
            Map<String, Object> originalMessage = findMessageByChannelMessageId(channel.getTenantId(), targetChannelMessageId);
            String originalMessageId = extractString(originalMessage, "id");
            if (originalMessageId == null) {
                throw new IllegalStateException("Original Facebook message was not found for reaction");
            }
            Map<String, Object> reactionReq = new HashMap<>();
            reactionReq.put("emoji", firstNonBlank(reaction.getEmoji(), "👍"));
            reactionReq.put("user_id", contactId);
            reactionReq.put("user_name", senderName);
            if (senderAvatar != null) reactionReq.put("user_avatar", senderAvatar);
            reactionReq.put("action", firstNonBlank(reaction.getAction(), "react"));
            messageClient.setReaction(originalMessageId, reactionReq);
        }

        log.info("Queued Facebook reaction channelId={} pageId={} senderPsid={} mid={} action={} emoji={}",
                channelId, pageId, senderId, reaction.getMid(), reaction.getAction(),
                reaction.getEmoji());
        clearInboundFailure(channel);
    }

    private FacebookUserProfile fetchUserProfile(TenantChannel channel, String senderId) {
        try {
            String pageAccessToken = requirePageAccessToken(channel);
            FacebookUserProfile profile = facebookProfileCache.getOrFetch(pageAccessToken,
                    configValue(channel, CONFIG_PAGE_ID), senderId);
            // Facebook may withhold the name but still return a usable profile picture.
            if (hasProfileData(profile)) {
                return profile;
            }
            log.info("Facebook returned no usable profile data channelId={} senderPsid={}",
                    channel.getId(), senderId);
        } catch (FacebookApiException ex) {
            log.warn("Facebook profile lookup failed channelId={} senderPsid={} errorCode={} retryAfterSeconds={} reason={}",
                    channel.getId(), senderId, ex.getErrorCode(), ex.getRetryAfterSeconds(), ex.getMessage());
        } catch (Exception ex) {
            log.warn("Could not fetch Facebook user profile channelId={} senderPsid={}: {}",
                    channel.getId(), senderId, ex.getMessage());
        }
        return null;
    }

    private boolean hasProfileData(FacebookUserProfile profile) {
        return profile != null && ((profile.displayName() != null && !profile.displayName().isBlank())
                || (profile.getProfilePic() != null && !profile.getProfilePic().isBlank()));
    }

    private String resolveContent(FacebookMessage message) {
        if (message == null) {
            return UNSUPPORTED_CONTENT_PLACEHOLDER;
        }
        if (message.getText() != null && !message.getText().isBlank()) {
            return message.getText();
        }
        if (message.getAttachments() != null && !message.getAttachments().isEmpty()) {
            String type = firstNonBlank(message.getAttachments().get(0).getType(), "attachment");
            return "[Facebook " + type + " attachment]";
        }
        return UNSUPPORTED_CONTENT_PLACEHOLDER;
    }

    private List<Map<String, Object>> toMessageAttachments(TenantChannel channel, FacebookMessage message) {
        if (message == null || message.getAttachments() == null || message.getAttachments().isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> attachments = new ArrayList<>();
        for (int i = 0; i < message.getAttachments().size(); i++) {
            FacebookAttachment attachment = message.getAttachments().get(i);
            if (attachment == null) {
                continue;
            }
            Map<String, Object> payload = attachment.getPayload() != null
                    ? new LinkedHashMap<>(attachment.getPayload()) : new LinkedHashMap<>();
            String type = firstNonBlank(attachment.getType(), "file");
            String url = stringValue(payload.get("url"));
            Map<String, Object> mapped = new LinkedHashMap<>();
            mapped.put("id", "fb:" + firstNonBlank(message.getMid(), "unknown") + ":" + i);
            mapped.put("file_name", facebookAttachmentFileName(type, i));
            mapped.put("file_url", firstNonBlank(url, ""));
            mapped.put("mime_type", facebookAttachmentMimeType(type));
            mapped.put("file_size_byte", 0L);
            mapped.put("storage_key", "");
            mapped.put("content_id", firstNonBlank(stringValue(payload.get("sticker_id")), ""));
            mapped.put("disposition", "attachment");
            mapped.put("inline", false);
            mapped.put("facebook_type", type);
            mapped.put("attachment_kind", facebookAttachmentKind(type));
            mapped.put("facebook_payload", payload);
            if ("audio".equalsIgnoreCase(type) && url != null && !url.isBlank()) {
                try {
                    FacebookMediaStorageService.StoredMedia stored = facebookMediaStorageService.copyAudio(url,
                            channel.getTenantId(), channel.getId(), firstNonBlank(message.getMid(), "unknown"));
                    mapped.put("file_url", stored.fileUrl());
                    mapped.put("storage_key", stored.storageKey());
                    mapped.put("mime_type", stored.mimeType());
                    mapped.put("file_size_byte", stored.size());
                    mapped.put("upload_status", "READY");
                    payload.remove("url");
                } catch (RuntimeException ex) {
                    mapped.put("upload_status", "FAILED");
                    mapped.put("upload_error", "Không thể lưu âm thanh từ Facebook.");
                    mapped.put("file_url", "");
                    payload.remove("url");
                    log.warn("Could not persist Facebook audio channelId={} mid={}: {}", channel.getId(),
                            message.getMid(), ex.getMessage());
                }
            }
            attachments.add(mapped);
        }
        return attachments;
    }

    private Map<String, Object> resolveReply(TenantChannel channel, FacebookMessage message) {
        if (message == null || message.getReplyTo() == null || message.getReplyTo().getMid() == null
                || message.getReplyTo().getMid().isBlank()) {
            return null;
        }
        String replyChannelMessageId = "facebook:" + channel.getId() + ":" + message.getReplyTo().getMid();
        Map<String, Object> original = findMessageByChannelMessageId(channel.getTenantId(), replyChannelMessageId);
        String originalMessageId = extractString(original, "id");
        if (originalMessageId == null) {
            log.warn("Could not map Facebook reply_to mid={} channelId={}",
                    message.getReplyTo().getMid(), channel.getId());
            return null;
        }

        Map<String, Object> reply = new HashMap<>();
        reply.put("original_message_id", originalMessageId);
        reply.put("sender_id", firstNonBlank(extractString(original, "sender_id"), ""));
        reply.put("sender_name", firstNonBlank(extractString(original, "sender_name"), ""));
        reply.put("message_type", firstNonBlank(extractString(original, "message_type"), "TEXT"));
        reply.put("content", firstNonBlank(extractString(original, "content"), ""));
        Object attachments = original.get("attachments");
        reply.put("attachments", attachments instanceof List<?> ? attachments : List.of());
        return reply;
    }

    private Map<String, Object> findMessageByChannelMessageId(String tenantId, String channelMessageId) {
        try {
            Map<String, Object> response = messageClient.getMessageByChannelMessageId(tenantId, channelMessageId);
            return extractDataMap(response);
        } catch (Exception ex) {
            log.warn("Could not find message by channelMessageId={}: {}", channelMessageId, ex.getMessage());
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractDataMap(Map<String, Object> response) {
        if (response == null) {
            return Map.of();
        }
        Object data = response.get("data");
        if (data instanceof Map<?, ?> dataMap) {
            return (Map<String, Object>) dataMap;
        }
        return response;
    }

    private String extractMessageId(Map<String, Object> response) {
        Map<String, Object> data = extractDataMap(response);
        return extractString(data, "id");
    }

    private String extractString(Map<String, Object> values, String key) {
        if (values == null || key == null) {
            return null;
        }
        Object value = values.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    private String stringValue(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private String facebookAttachmentFileName(String type, int index) {
        String normalized = firstNonBlank(type, "file").toLowerCase();
        return switch (normalized) {
            case "image" -> "Ảnh từ Facebook " + (index + 1) + ".jpg";
            case "sticker" -> "Nhãn dán Facebook";
            case "video" -> "Video từ Facebook " + (index + 1) + ".mp4";
            case "audio" -> "Âm thanh từ Facebook " + (index + 1) + ".mp3";
            case "animated_image", "gif" -> "GIF từ Facebook " + (index + 1) + ".gif";
            default -> "Tệp đính kèm từ Facebook";
        };
    }

    private String facebookAttachmentMimeType(String type) {
        String normalized = firstNonBlank(type, "file").toLowerCase();
        return switch (normalized) {
            case "image" -> "image/jpeg";
            case "sticker" -> "image/webp";
            case "video" -> "video/mp4";
            case "audio" -> "audio/mpeg";
            case "animated_image", "gif" -> "image/gif";
            default -> "application/octet-stream";
        };
    }

    private String facebookAttachmentKind(String type) {
        String normalized = firstNonBlank(type, "file").toLowerCase();
        return switch (normalized) {
            case "image", "animated_image", "gif" -> "image";
            case "sticker" -> "sticker";
            case "video" -> "video";
            case "audio" -> "audio";
            default -> "file";
        };
    }

    public String sendOutboundText(TenantChannel channel, String recipientPsid, String text,
            int alreadySentParts, java.util.function.IntConsumer onPartSent) {
        return sendOutboundText(channel, recipientPsid, text, alreadySentParts, onPartSent, null);
    }

    public String sendOutboundText(TenantChannel channel, String recipientPsid, String text,
            int alreadySentParts, java.util.function.IntConsumer onPartSent, String replyToMid) {
        if (channel == null || channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel is not a Facebook Messenger channel.");
        }
        String pageAccessToken = requirePageAccessToken(channel);
        List<String> parts = splitForFacebook(text);
        String firstFacebookMessageId = null;
        for (int i = Math.max(alreadySentParts, 0); i < parts.size(); i++) {
            String effectiveReplyToMid = i == 0 ? replyToMid : null;
            String facebookMessageId = facebookApiClient.sendTextMessage(pageAccessToken, recipientPsid, parts.get(i),
                    effectiveReplyToMid);
            if (firstFacebookMessageId == null && facebookMessageId != null && !facebookMessageId.isBlank()) {
                firstFacebookMessageId = facebookMessageId;
            }
            if (onPartSent != null && parts.size() > 1) {
                onPartSent.accept(i + 1);
            }
        }
        log.info("Sent Facebook Messenger text channelId={} recipientPsid={}", channel.getId(), recipientPsid);
        return firstFacebookMessageId;
    }

    public String sendOutboundAttachments(TenantChannel channel, String recipientPsid,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments,
            java.util.function.IntConsumer onAttachmentSent) {
        if (channel == null || channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel is not a Facebook Messenger channel.");
        }
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }

        String pageAccessToken = requirePageAccessToken(channel);
        String firstFacebookMessageId = null;
        for (int i = Math.max(alreadySentAttachments, 0); i < attachments.size(); i++) {
            MessageAttachmentEvent attachment = attachments.get(i);
            String fileUrl = attachment != null ? attachment.getFileUrl() : null;
            if (fileUrl == null || fileUrl.isBlank()) {
                throw new IllegalArgumentException("Facebook outbound attachment is missing fileUrl.");
            }
            if ("image/svg+xml".equalsIgnoreCase(attachment.getMimeType())) {
                throw new ChannelApiException(
                        "Messenger image must be PNG or JPEG instead of SVG.", 400, null);
            }
            String facebookMessageId = facebookApiClient.sendAttachmentMessage(pageAccessToken, recipientPsid,
                    facebookSendAttachmentType(attachment), fileUrl);
            if (firstFacebookMessageId == null && facebookMessageId != null && !facebookMessageId.isBlank()) {
                firstFacebookMessageId = facebookMessageId;
            }
            if (onAttachmentSent != null) {
                onAttachmentSent.accept(i + 1);
            }
        }
        log.info("Sent Facebook Messenger attachments channelId={} recipientPsid={} count={}",
                channel.getId(), recipientPsid, attachments.size());
        return firstFacebookMessageId;
    }

    public void sendPrivateOutbound(TenantChannel channel, String recipientPsid, String text, String replyToMid,
            List<MessageAttachmentEvent> attachments, int alreadySent,
            Function<MessageAttachmentEvent, String> sign,
            BiConsumer<Integer, String> onPartSent) {
        String pageAccessToken = requirePageAccessToken(channel);
        List<String> textParts = text == null ? List.of() : splitForFacebook(text);
        // One counter covers both text and images, including the single-text-part case.
        for (int i = Math.max(alreadySent, 0); i < textParts.size() + attachments.size(); i++) {
            String mid;
            if (i < textParts.size()) {
                mid = facebookApiClient.sendTextMessage(pageAccessToken, recipientPsid, textParts.get(i),
                        i == 0 ? replyToMid : null);
            } else {
                MessageAttachmentEvent attachment = attachments.get(i - textParts.size());
                String url = sign.apply(attachment);
                String type = PrivateChatAttachmentService.metaAttachmentType(attachment.getMimeType());
                try {
                    mid = facebookApiClient.sendAttachmentMessage(pageAccessToken, recipientPsid, type, url, false);
                } catch (RuntimeException ex) {
                    // Provider errors may echo the URL. Preserve retry classification without
                    // retaining the cause.
                    Integer code = ex instanceof FacebookApiException api
                            ? api.getErrorCode()
                            : null;
                    throw new FacebookApiException(
                            "Facebook could not deliver private chat attachment.", code);
                }
            }
            if (mid == null || mid.isBlank()) {
                throw new IllegalStateException("Facebook did not acknowledge outbound message.");
            }
            onPartSent.accept(i + 1, mid);
        }
    }

    public void sendOutboundReaction(TenantChannel channel, String recipientPsid, String messageId,
            String emoji, String action) {
        if (channel == null || channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel is not a Facebook Messenger channel.");
        }
        if (messageId == null || messageId.isBlank()) {
            throw new IllegalArgumentException("Missing target message id for Facebook reaction.");
        }

        Map<String, Object> originalMessage = extractDataMap(messageClient.getMessageById(messageId));
        String channelMessageId = extractString(originalMessage, "channel_message_id");
        String prefix = "facebook:" + channel.getId() + ":";
        if (channelMessageId == null || !channelMessageId.startsWith(prefix)) {
            log.warn("Cannot send Facebook reaction because message has no Facebook MID messageId={} channelMessageId={}",
                    messageId, channelMessageId);
            return;
        }

        String targetMid = channelMessageId.substring(prefix.length());
        String pageAccessToken = requirePageAccessToken(channel);
        if ("unreact".equalsIgnoreCase(action) || "remove".equalsIgnoreCase(action)) {
            facebookApiClient.removeMessageReaction(pageAccessToken, recipientPsid, targetMid);
        } else {
            facebookApiClient.sendMessageReaction(pageAccessToken, recipientPsid, targetMid, firstNonBlank(emoji, "👍"));
        }
    }

    private String facebookSendAttachmentType(MessageAttachmentEvent attachment) {
        String mimeType = attachment != null ? attachment.getMimeType() : null;
        if (mimeType != null) {
            String normalized = mimeType.toLowerCase();
            if (normalized.startsWith("image/")) return "image";
            if (normalized.startsWith("video/")) return "video";
            if (normalized.startsWith("audio/")) return "audio";
        }
        return "file";
    }

    public void registerPageSubscription(TenantChannel channel) {
        if (channel == null || channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel is not a Facebook Messenger channel.");
        }
        String pageAccessToken = requirePageAccessToken(channel);
        String subscribedFields = configValue(channel, CONFIG_SUBSCRIBED_FIELDS);
        if (subscribedFields == null || subscribedFields.isBlank()) {
            subscribedFields = DEFAULT_SUBSCRIBED_FIELDS;
        }
        facebookApiClient.subscribePage(pageAccessToken, subscribedFields);
        log.info("Registered Facebook Page subscription channelId={} fields={}", channel.getId(), subscribedFields);
    }

    static List<String> splitForFacebook(String text) {
        if (text == null || text.isEmpty()) {
            return List.of("");
        }
        if (text.length() <= MAX_FACEBOOK_TEXT_LENGTH) {
            return List.of(text);
        }

        java.util.ArrayList<String> parts = new java.util.ArrayList<>();
        String remaining = text;
        while (remaining.length() > MAX_FACEBOOK_TEXT_LENGTH) {
            String window = remaining.substring(0, MAX_FACEBOOK_TEXT_LENGTH);
            int cut = window.lastIndexOf('\n');
            if (cut <= 0) {
                cut = window.lastIndexOf(' ');
            }
            if (cut <= 0) {
                cut = MAX_FACEBOOK_TEXT_LENGTH;
            }
            if (Character.isHighSurrogate(remaining.charAt(cut - 1))) {
                cut--;
            }
            parts.add(remaining.substring(0, cut));
            remaining = remaining.substring(cut).stripLeading();
        }
        if (!remaining.isEmpty()) {
            parts.add(remaining);
        }
        return parts;
    }

    public void recordInboundFailure(String channelId, String reason) {
        try {
            tenantChannelRepository.recordInboundError(channelId, abbreviate(reason), Instant.now().getEpochSecond());
        } catch (Exception ex) {
            log.warn("Could not store Facebook webhook failure for channelId={}: {}", channelId, ex.getMessage());
        }
    }

    private void clearInboundFailure(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        if (config == null
                || (!config.containsKey(CONFIG_LAST_INBOUND_ERROR)
                        && !config.containsKey(CONFIG_LAST_INBOUND_ERROR_AT))) {
            return;
        }
        tenantChannelRepository.clearInboundError(channel.getId());
    }

    public boolean isConfigured(TenantChannel channel) {
        return notBlank(configValue(channel, CONFIG_PAGE_ACCESS_TOKEN))
                && notBlank(configValue(channel, CONFIG_PAGE_ID))
                && notBlank(configValue(channel, CONFIG_APP_SECRET))
                && notBlank(configValue(channel, CONFIG_VERIFY_TOKEN));
    }

    public FacebookConnectionResponse describeConnection(TenantChannel channel) {
        boolean configured = isConfigured(channel);
        String webhookUrl = expectedWebhookUrl(channel);
        String message = configured
                ? "Manual Meta webhook configuration is ready."
                : "Facebook channel is missing required configuration.";
        if (configured && (webhookUrl == null || webhookUrl.isBlank())) {
            message = "Set facebook.webhook.public-base-url or copy the callback URL from your public gateway.";
        }

        return FacebookConnectionResponse.builder()
                .channelId(channel.getId())
                .pageId(configValue(channel, CONFIG_PAGE_ID))
                .configured(configured)
                .active(channel.isActive())
                .webhookUrl(webhookUrl)
                .verifyToken(configValue(channel, CONFIG_VERIFY_TOKEN))
                .lastInboundErrorMessage(configValue(channel, CONFIG_LAST_INBOUND_ERROR))
                .lastInboundErrorAt(configLong(channel, CONFIG_LAST_INBOUND_ERROR_AT))
                .message(message)
                .build();
    }

    public String expectedWebhookUrl(TenantChannel channel) {
        if (webhookPublicBaseUrl == null || webhookPublicBaseUrl.isBlank()) {
            return null;
        }
        String base = webhookPublicBaseUrl.endsWith("/")
                ? webhookPublicBaseUrl.substring(0, webhookPublicBaseUrl.length() - 1)
                : webhookPublicBaseUrl;
        return base + "/api/v1/public/facebook/webhook";
    }

    public TenantChannel requireFacebookChannel(String channelId) {
        TenantChannel channel = tenantChannelRepository.findById(channelId)
                .orElseThrow(() -> new IllegalArgumentException("Facebook channel not found: " + channelId));
        if (channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel " + channelId + " is not a Facebook Messenger channel.");
        }
        return channel;
    }

    private String requirePageAccessToken(TenantChannel channel) {
        String pageAccessToken = configValue(channel, CONFIG_PAGE_ACCESS_TOKEN);
        if (pageAccessToken == null || pageAccessToken.isBlank()) {
            throw new IllegalArgumentException("Facebook channel " + channel.getId() + " is missing pageAccessToken.");
        }
        return pageAccessToken;
    }

    private String configValue(TenantChannel channel, String key) {
        Map<String, Object> config = channel.getConfig();
        if (config == null) {
            return null;
        }
        Object value = config.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    private Long configLong(TenantChannel channel, String key) {
        String value = configValue(channel, key);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Unknown reason";
        }
        return reason.length() <= MAX_STORED_ERROR_LENGTH
                ? reason
                : reason.substring(0, MAX_STORED_ERROR_LENGTH) + "...";
    }

    private void requireOAuthConfig() {
        if (oauthAppId == null || oauthAppId.isBlank()
                || oauthAppSecret == null || oauthAppSecret.isBlank()
                || oauthRedirectUri == null || oauthRedirectUri.isBlank()) {
            throw new IllegalStateException(
                    "Facebook OAuth is not configured. Set facebook.oauth.app-id, app-secret and redirect-uri.");
        }
    }

    private String effectiveOAuthScopes() {
        Set<String> scopes = new LinkedHashSet<>();
        addScopes(scopes, oauthScopes);
        addScopes(scopes, DEFAULT_OAUTH_SCOPES);
        return String.join(",", scopes);
    }

    private void addScopes(Set<String> scopes, String rawScopes) {
        if (rawScopes == null || rawScopes.isBlank()) {
            return;
        }
        for (String scope : rawScopes.split(",")) {
            String trimmed = scope.trim();
            if (!trimmed.isBlank()) {
                scopes.add(trimmed);
            }
        }
    }

    private static String encodeBase64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] decodeBase64Url(String value) {
        return Base64.getUrlDecoder().decode(value);
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String trimSlashes(String value) {
        if (value == null || value.isBlank()) {
            return "v24.0";
        }
        String result = value;
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String safeStateField(String value) {
        return value != null ? value.replace("\r", "").replace("\n", "") : "";
    }

    private static String blankToNull(String value) {
        return value != null && !value.isBlank() ? value : null;
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }
    public ResponseEntity<Void> receiveEventInternal(String channelId, String signature, HttpServletRequest request) {
        if (request.getContentLength() > MAX_BODY_BYTES) {
            log.warn("Rejected oversized Facebook webhook body for channelId={}: {} bytes",
                    channelId, request.getContentLength());
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        String rawBody;
        try {
            rawBody = readBody(request);
        } catch (Exception ex) {
            log.warn("Could not read Facebook webhook body for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        log.info("Facebook webhook event received channelId={} signaturePresent={} bodySize={}",
                channelId, signature != null && !signature.isBlank(), rawBody.length());

        try {
            boolean validSignature = channelId == null
                    ? validateAppSignature(rawBody, signature)
                    : validateSignature(channelId, rawBody, signature);
            if (!validSignature) {
                log.warn("Rejected Facebook webhook with invalid signature for channelId={}", channelId);
                return ResponseEntity.ok().build();
            }
        } catch (Exception ex) {
            log.warn("Could not validate Facebook webhook signature for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        FacebookWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, FacebookWebhookPayload.class);
        } catch (Exception ex) {
            log.warn("Could not parse Facebook webhook body for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        if (!isFacebookRateAllowed(channelId, payload)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }

        try {
            if (channelId == null) {
             handleAppInbound(payload);
            } else {
                handleInbound(channelId, payload);
            }
        } catch (Exception ex) {
            log.error("Facebook webhook processing failed for channelId={}: {}", channelId, ex.getMessage(), ex);
            if (channelId != null) {
                recordInboundFailure(channelId, ex.getMessage());
            }
            if (FailureClassifier.isTransientFailure(ex)) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
        }
        return ResponseEntity.ok().build();
    }

    private boolean isFacebookRateAllowed(String channelId, FacebookWebhookPayload payload) {
        if (channelId != null && !channelId.isBlank()) return rateLimiter.tryAcquire("facebook", channelId);
        if (payload == null || payload.getEntry() == null) return true;
        for (FacebookEntry entry : payload.getEntry()) {
            if (entry != null && entry.getId() != null && !rateLimiter.tryAcquire("facebook", entry.getId())) return false;
        }
        return true;
    }

    private String readBody(HttpServletRequest request) throws IOException {
        try (InputStream in = request.getInputStream()) {
            byte[] body = in.readNBytes(MAX_BODY_BYTES);
            if (in.read() != -1) {
                throw new IOException("Body exceeds " + MAX_BODY_BYTES + " bytes");
            }
            return new String(body, StandardCharsets.UTF_8);
        }
    }


}
