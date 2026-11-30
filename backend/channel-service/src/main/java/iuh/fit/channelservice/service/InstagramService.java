package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.InstagramApiClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.event.InboundReactionChangedEvent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.facebook.OAuthState;
import iuh.fit.channelservice.dto.instagram.InstagramAccountProfile;
import iuh.fit.channelservice.dto.instagram.InstagramTokenResponse;
import iuh.fit.channelservice.dto.instagram.InstagramWebhookPayload;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.InstagramOAuthStartRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.InstagramConnectionResponse;
import iuh.fit.channelservice.dto.response.InstagramOAuthStartResponse;
import iuh.fit.channelservice.exception.InstagramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.ChannelMessageIds;
import iuh.fit.channelservice.util.InstagramMessageIds;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

@Service
@RequiredArgsConstructor
@Slf4j
public class InstagramService {

    public static final String CONFIG_ACCESS_TOKEN = "accessToken";
    public static final String CONFIG_IG_USER_ID = "igUserId";
    public static final String CONFIG_IG_APP_SCOPED_ID = "igAppScopedId";
    public static final String CONFIG_USERNAME = "username";
    public static final String CONFIG_PROFILE_PIC = "profilePictureUrl";
    public static final String CONFIG_APP_SECRET = "appSecret";
    public static final String CONFIG_CONNECTED_AT = "connectedAt";
    public static final String CONFIG_TOKEN_EXPIRES_AT = "tokenExpiresAt";
    public static final String CONFIG_TOKEN_STATUS = "tokenStatus";
    public static final String CONFIG_WEBHOOK_SUBSCRIBED = "webhookSubscribed";
    public static final String CONFIG_LAST_INBOUND_ERROR = "lastInboundError";
    public static final String CONFIG_LAST_INBOUND_ERROR_AT = "lastInboundErrorAt";

    public static final String TOKEN_STATUS_ACTIVE = "ACTIVE";
    public static final String TOKEN_STATUS_RECONNECT_REQUIRED = "RECONNECT_REQUIRED";

    private static final String DEFAULT_GUEST_NAME = "Instagram User";
    private static final String DEFAULT_OAUTH_SCOPES = "instagram_business_basic,instagram_business_manage_messages";
    private static final int MAX_BODY_BYTES = 128 * 1024;
    private static final int MAX_INSTAGRAM_TEXT_LENGTH = 1000;
    private static final int MAX_STORED_ERROR_LENGTH = 500;
    private static final long DEFAULT_LONG_LIVED_TTL_SECONDS = 60L * 24L * 3600L;
    private static final Duration SENT_MID_TTL = Duration.ofHours(24);

    private final TenantChannelRepository tenantChannelRepository;
    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final InstagramApiClient instagramApiClient;
    private final InstagramProfileCache instagramProfileCache;
    private final StringRedisTemplate redisTemplate;
    private final MessageClient messageClient;
    private final InboundMessageOutboxService inboundMessageOutboxService;
    private final InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    private final ChannelDeliveryTracker deliveryTracker;
    private final ChannelConversationBindingRepository bindingRepository;
    private final WebhookRateLimiter rateLimiter;
    private final FacebookMediaStorageService facebookMediaStorageService;
    private final ObjectMapper objectMapper;

    @Value("${FIN_TICKET_INGRESS_SECRET:}")
    private String finTicketIngressSecret;

    @Value("${instagram.webhook.public-base-url:}")
    private String webhookPublicBaseUrl;

    @Value("${instagram.webhook.verify-token:}")
    private String appWebhookVerifyToken;

    @Value("${instagram.oauth.app-id:}")
    private String oauthAppId;

    @Value("${instagram.oauth.app-secret:}")
    private String oauthAppSecret;

    @Value("${instagram.oauth.config-id:}")
    private String oauthConfigId;

    @Value("${instagram.oauth.redirect-uri:}")
    private String oauthRedirectUri;

    @Value("${instagram.oauth.auth-base-url:https://www.instagram.com}")
    private String oauthAuthBaseUrl;

    @Value("${instagram.unified.auth-base-url:https://www.facebook.com}")
    private String unifiedAuthBaseUrl;

    @Value("${instagram.oauth.scopes:" + DEFAULT_OAUTH_SCOPES + "}")
    private String oauthScopes;

    @Value("${instagram.oauth.state-ttl-seconds:600}")
    private long oauthStateTtlSeconds;

    @Value("${instagram.token.refresh-before-days:10}")
    private long tokenRefreshBeforeDays;

    public record CompletedOAuthAccount(
            OAuthState state,
            InstagramAccountProfile profile,
            String longLivedAccessToken,
            Long tokenExpiresAtEpochSeconds) {
    }

    public boolean isUnifiedLogin() {
        return oauthConfigId != null && !oauthConfigId.isBlank();
    }

    public InstagramOAuthStartResponse startOAuth(String tenantId, InstagramOAuthStartRequest request) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("Missing tenant for Instagram OAuth.");
        }
        requireOAuthConfig();
        String state = signState(
                tenantId,
                request != null ? request.getTargetInboxId() : null,
                request != null ? request.getChannelId() : null,
                request != null ? request.getPopupOrigin() : null);

        String authorizationUrl;
        if (isUnifiedLogin()) {
            authorizationUrl = UriComponentsBuilder
                    .fromUriString(trimTrailingSlash(unifiedAuthBaseUrl) + "/dialog/oauth")
                    .queryParam("client_id", oauthAppId)
                    .queryParam("config_id", oauthConfigId.trim())
                    .queryParam("display", "popup")
                    .queryParam("override_default_response_type", "true")
                    .queryParam("redirect_uri", oauthRedirectUri)
                    .queryParam("response_type", "code")
                    .queryParam("state", state)
                    .build()
                    .toUriString();
        } else {
            authorizationUrl = UriComponentsBuilder
                    .fromUriString(trimTrailingSlash(oauthAuthBaseUrl) + "/oauth/authorize")
                    .queryParam("enable_fb_login", "0")
                    .queryParam("force_authentication", "1")
                    .queryParam("client_id", oauthAppId)
                    .queryParam("redirect_uri", oauthRedirectUri)
                    .queryParam("response_type", "code")
                    .queryParam("scope", effectiveOAuthScopes())
                    .queryParam("state", state)
                    .build()
                    .toUriString();
        }

        return InstagramOAuthStartResponse.builder()
                .authorizationUrl(authorizationUrl)
                .state(state)
                .build();
    }

    public OAuthState verifyOAuthState(String state) {
        requireOAuthConfig();
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("Missing Instagram OAuth state.");
        }
        String[] parts = state.split("\\.", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid Instagram OAuth state.");
        }

        byte[] payloadBytes = decodeBase64Url(parts[0]);
        String expectedSignature = hmacSha256Base64Url(oauthAppSecret, parts[0]);
        if (!MessageDigest.isEqual(
                expectedSignature.getBytes(StandardCharsets.UTF_8),
                parts[1].getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid Instagram OAuth state signature.");
        }

        try {
            String payload = new String(payloadBytes, StandardCharsets.UTF_8);
            String[] fields = payload.split("\n", -1);
            if (fields.length != 5) {
                throw new IllegalArgumentException("Invalid Instagram OAuth state payload.");
            }
            OAuthState parsed = new OAuthState();
            parsed.setTenantId(blankToNull(fields[0]));
            parsed.setTargetInboxId(blankToNull(fields[1]));
            parsed.setChannelId(blankToNull(fields[2]));
            parsed.setPopupOrigin(blankToNull(fields[3]));
            parsed.setIssuedAt(Long.parseLong(fields[4]));
            long issuedAt = parsed.getIssuedAt() != null ? parsed.getIssuedAt() : 0L;
            if (issuedAt <= 0 || Instant.now().getEpochSecond() - issuedAt > oauthStateTtlSeconds) {
                throw new IllegalArgumentException("Instagram OAuth state expired. Please try again.");
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid Instagram OAuth state payload.", ex);
        }
    }

    public CompletedOAuthAccount exchangeCodeForAccount(String code, OAuthState state) {
        requireOAuthConfig();
        if (isUnifiedLogin()) {
            InstagramTokenResponse suat = instagramApiClient.exchangeCodeForUnifiedSuat(
                    oauthAppId, oauthAppSecret, oauthRedirectUri, code);
            InstagramAccountProfile profile = instagramApiClient.discoverUnifiedInstagramAccount(
                    oauthAppId, oauthAppSecret, suat.getAccessToken());
            if (profile == null || profile.effectiveAccountId() == null || profile.effectiveAccountId().isBlank()) {
                throw new IllegalStateException("Meta Unified Login did not return an Instagram account ID.");
            }
            Long expiresAt = (suat.getExpiresIn() != null && suat.getExpiresIn() > 0)
                    ? Instant.now().getEpochSecond() + suat.getExpiresIn()
                    : null;
            return new CompletedOAuthAccount(state, profile, suat.getAccessToken(), expiresAt);
        }

        InstagramTokenResponse shortLived = instagramApiClient.exchangeCodeForShortLivedToken(
                oauthAppId, oauthAppSecret, oauthRedirectUri, code);

        String finalToken = shortLived.getAccessToken();
        long expiresIn = DEFAULT_LONG_LIVED_TTL_SECONDS;
        try {
            InstagramTokenResponse longLived = instagramApiClient.exchangeForLongLivedToken(
                    oauthAppSecret, shortLived.getAccessToken());
            finalToken = longLived.getAccessToken();
            if (longLived.getExpiresIn() != null && longLived.getExpiresIn() > 0) {
                expiresIn = longLived.getExpiresIn();
            }
        } catch (Exception ex) {
            log.warn("Could not exchange short-lived Instagram token for long-lived token; using short-lived token: {}",
                    ex.getMessage());
        }

        InstagramAccountProfile profile = instagramApiClient.getMyAccount(finalToken);
        if (profile.effectiveAccountId() == null || profile.effectiveAccountId().isBlank()) {
            throw new IllegalStateException("Instagram did not return an account user_id.");
        }

        long expiresAt = Instant.now().getEpochSecond() + expiresIn;
        return new CompletedOAuthAccount(state, profile, finalToken, expiresAt);
    }

    public String serverAppSecret() {
        requireOAuthConfig();
        return oauthAppSecret;
    }

    public boolean registerAccountSubscription(TenantChannel channel) {
        String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
        String igUserId = configValue(channel, CONFIG_IG_USER_ID);
        if (accessToken == null || igUserId == null) {
            return false;
        }
        try {
            instagramApiClient.subscribeAppToMessages(accessToken, igUserId, isUnifiedLogin());
            return true;
        } catch (Exception ex) {
            log.warn("Failed to subscribe Instagram account igUserId={} to messages webhook: {}",
                    igUserId, ex.getMessage());
            recordInboundFailure(channel, "Webhook subscription failed: " + ex.getMessage());
            return false;
        }
    }

    public void refreshExpiringTokens() {
        List<TenantChannel> channels = tenantChannelRepository.findByChannelType(ChannelType.INSTAGRAM);
        long now = Instant.now().getEpochSecond();
        long refreshThreshold = now + Duration.ofDays(Math.max(1, tokenRefreshBeforeDays)).toSeconds();

        for (TenantChannel channel : channels) {
            if (!channel.isActive() || channel.getDeletedAt() != null) {
                continue;
            }
            Long expiresAt = configLong(channel, CONFIG_TOKEN_EXPIRES_AT);
            String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
            if (accessToken == null || accessToken.isBlank()) {
                continue;
            }
            // Unified Login SUAT tokens do not expire (expiresAt == null).
            if (expiresAt == null || expiresAt <= 0 || expiresAt > refreshThreshold) {
                continue;
            }
            try {
                InstagramTokenResponse refreshed = instagramApiClient.refreshLongLivedToken(accessToken);
                long ttl = refreshed.getExpiresIn() != null && refreshed.getExpiresIn() > 0
                        ? refreshed.getExpiresIn()
                        : DEFAULT_LONG_LIVED_TTL_SECONDS;
                Map<String, Object> config = new HashMap<>(channel.getConfig() != null ? channel.getConfig() : Map.of());
                config.put(CONFIG_ACCESS_TOKEN, refreshed.getAccessToken());
                config.put(CONFIG_TOKEN_EXPIRES_AT, Instant.now().getEpochSecond() + ttl);
                config.put(CONFIG_TOKEN_STATUS, TOKEN_STATUS_ACTIVE);
                channel.setConfig(config);
                tenantChannelRepository.save(channel);
                log.info("Refreshed Instagram long-lived token channelId={} igUserId={}",
                        channel.getId(), configValue(channel, CONFIG_IG_USER_ID));
            } catch (Exception ex) {
                log.warn("Failed to refresh Instagram token channelId={}: {}", channel.getId(), ex.getMessage());
                Map<String, Object> config = new HashMap<>(channel.getConfig() != null ? channel.getConfig() : Map.of());
                config.put(CONFIG_TOKEN_STATUS, TOKEN_STATUS_RECONNECT_REQUIRED);
                channel.setConfig(config);
                tenantChannelRepository.save(channel);
                recordInboundFailure(channel, "Token refresh failed. Please reconnect Instagram.");
            }
        }
    }

    public InstagramConnectionResponse describeConnection(TenantChannel channel) {
        if (channel.getChannelType() != ChannelType.INSTAGRAM) {
            throw new IllegalArgumentException("Channel " + channel.getId() + " is not an Instagram channel.");
        }
        String tokenStatus = firstNonBlank(configValue(channel, CONFIG_TOKEN_STATUS), TOKEN_STATUS_ACTIVE);
        Long expiresAt = configLong(channel, CONFIG_TOKEN_EXPIRES_AT);
        if (expiresAt != null && expiresAt < Instant.now().getEpochSecond()) {
            tokenStatus = TOKEN_STATUS_RECONNECT_REQUIRED;
        }
        return InstagramConnectionResponse.builder()
                .channelId(channel.getId())
                .igUserId(configValue(channel, CONFIG_IG_USER_ID))
                .username(configValue(channel, CONFIG_USERNAME))
                .status(channel.isActive() ? tokenStatus : "INACTIVE")
                .expectedWebhookUrl(expectedWebhookUrl())
                .webhookSubscribed(Boolean.TRUE.equals(configBoolean(channel, CONFIG_WEBHOOK_SUBSCRIBED)))
                .tokenExpiresAt(expiresAt)
                .connectedAt(configLong(channel, CONFIG_CONNECTED_AT))
                .lastInboundError(configValue(channel, CONFIG_LAST_INBOUND_ERROR))
                .lastInboundErrorAt(configLong(channel, CONFIG_LAST_INBOUND_ERROR_AT))
                .build();
    }

    public String verifyAppWebhookChallenge(String mode, String verifyToken, String challenge) {
        if (!"subscribe".equals(mode)
                || appWebhookVerifyToken == null || appWebhookVerifyToken.isBlank()
                || verifyToken == null
                || !MessageDigest.isEqual(
                        appWebhookVerifyToken.getBytes(StandardCharsets.UTF_8),
                        verifyToken.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Instagram webhook verify token does not match.");
        }
        return challenge;
    }

    public ResponseEntity<Void> receiveWebhookEvent(String signature, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire("instagram", "app")) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        byte[] rawBody;
        try {
            rawBody = readBodyLimited(request);
        } catch (IllegalArgumentException ex) {
            log.warn("Rejected oversized Instagram webhook payload: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        } catch (IOException ex) {
            log.warn("Could not read Instagram webhook payload: {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }

        if (!verifySignature(rawBody, signature, oauthAppSecret)) {
            log.warn("Rejected Instagram webhook with invalid X-Hub-Signature-256");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        InstagramWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, InstagramWebhookPayload.class);
        } catch (Exception ex) {
            log.warn("Could not parse Instagram webhook JSON: {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }

        if (payload == null || !"instagram".equalsIgnoreCase(payload.getObject()) || payload.getEntry() == null) {
            return ResponseEntity.ok().build();
        }

        for (InstagramWebhookPayload.Entry entry : payload.getEntry()) {
            if (entry == null || entry.getId() == null) {
                continue;
            }
            List<InstagramWebhookPayload.Messaging> events = new ArrayList<>();
            if (entry.getMessaging() != null) {
                events.addAll(entry.getMessaging());
            }
            if (entry.getChanges() != null) {
                for (InstagramWebhookPayload.Change change : entry.getChanges()) {
                    if (change != null && change.getValue() != null
                            && ("messages".equalsIgnoreCase(change.getField())
                                    || "message_reactions".equalsIgnoreCase(change.getField()))) {
                        events.add(change.getValue());
                    }
                }
            }
            if (events.isEmpty()) {
                continue;
            }
            TenantChannel channel = resolveChannelByIgUserId(entry.getId());
            if (channel == null || !channel.isActive()) {
                log.info("Ignoring Instagram webhook for unknown or inactive igUserId={}", entry.getId());
                continue;
            }
            for (InstagramWebhookPayload.Messaging event : events) {
                try {
                    handleMessagingEvent(channel, entry.getId(), event);
                } catch (Exception ex) {
                    log.error("Failed to process Instagram messaging event channelId={} igUserId={}: {}",
                            channel.getId(), entry.getId(), ex.getMessage(), ex);
                    recordInboundFailure(channel, ex.getMessage());
                }
            }
        }
        return ResponseEntity.ok().build();
    }

    private void handleMessagingEvent(TenantChannel channel, String igUserId, InstagramWebhookPayload.Messaging event) {
        if (event == null || event.getSender() == null || event.getSender().getId() == null) {
            return;
        }
        if (event.getReaction() != null && event.getReaction().getMid() != null && !event.getReaction().getMid().isBlank()) {
            handleInboundReaction(channel, igUserId, event);
            return;
        }
        if (event.getMessage() == null) {
            return;
        }
        InstagramWebhookPayload.Message message = event.getMessage();
        if (Boolean.TRUE.equals(message.getIsDeleted())) {
            return;
        }

        boolean isEcho = Boolean.TRUE.equals(message.getIsEcho()) || igUserId.equals(event.getSender().getId());
        if (isEcho) {
            handleShopEcho(channel, igUserId, event);
            return;
        }

        String mid = message.getMid();
        String externalEventId = (mid != null && !mid.isBlank())
                ? mid
                : (event.getTimestamp() + ":" + event.getSender().getId());
        boolean outboxEnabled = inboundOutboxFeatureFlags.isInstagramEnabled();
        if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channel.getId(), externalEventId)) {
            return;
        }
        try {
            persistInboundCustomerMessage(channel, igUserId, event);
        } catch (RuntimeException ex) {
            if (!outboxEnabled) {
                deliveryTracker.releaseInboundEvent(channel.getId(), externalEventId);
            }
            throw ex;
        }
    }

    private void handleInboundReaction(TenantChannel channel, String igUserId, InstagramWebhookPayload.Messaging event) {
        String senderIgsid = event.getSender().getId();
        boolean isShopSelfReaction = igUserId.equals(senderIgsid);
        InstagramWebhookPayload.Reaction reaction = event.getReaction();
        String action = firstNonBlank(reaction.getAction(), "react");
        String emoji = firstNonBlank(reaction.getEmoji(), "❤️");

        if (isShopSelfReaction && (consumeRecentOutbound(channel.getId(), reaction.getMid(), "react:" + action + ":" + emoji)
                || InstagramMessageIds.alternative(reaction.getMid()).filter(mid ->
                        consumeRecentOutbound(channel.getId(), mid, "react:" + action + ":" + emoji)).isPresent())) {
            log.debug("Skipping Instagram reaction echo for NexusHub-sent reaction channelId={} mid={} action={} emoji={}",
                    channel.getId(), reaction.getMid(), action, emoji);
            return;
        }

        String externalEventId = "reaction:" + reaction.getMid() + ":" + senderIgsid + ":" + action + ":" + emoji
                + ":" + (event.getTimestamp() != null ? event.getTimestamp() : 0L);

        boolean outboxEnabled = inboundOutboxFeatureFlags.isInstagramEnabled();
        if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channel.getId(), externalEventId)) {
            return;
        }

        try {
            String reactorUserId;
            String reactorName;
            String reactorAvatar = null;
            if (isShopSelfReaction) {
                reactorUserId = "ig-app:" + igUserId;
                reactorName = firstNonBlank(
                        channel.getDisplayName(),
                        configValue(channel, CONFIG_USERNAME) != null ? "@" + configValue(channel, CONFIG_USERNAME) : "Instagram App");
            } else {
                InstagramAccountProfile profile = fetchSenderProfile(channel, senderIgsid);
                reactorName = firstNonBlank(profile != null ? profile.displayName() : null, DEFAULT_GUEST_NAME);
                reactorAvatar = profile != null ? profile.avatarUrl() : null;
                reactorUserId = getOrCreateInstagramContact(channel, igUserId, senderIgsid, profile);
            }
            String targetChannelMessageId = ChannelMessageIds.build(
                    ChannelMessageIds.INSTAGRAM, channel.getId(), reaction.getMid());

            if (outboxEnabled) {
                inboundMessageOutboxService.enqueueReaction("INSTAGRAM", channel.getId(), externalEventId,
                        InboundReactionChangedEvent.builder()
                                .tenantId(channel.getTenantId())
                                .targetChannelMessageId(targetChannelMessageId)
                                .userId(reactorUserId)
                                .userName(reactorName)
                                .userAvatar(reactorAvatar)
                                .emoji(emoji)
                                .action(action)
                                .build());
            } else {
                Map<String, Object> original = messageClient.getMessageByChannelMessageId(
                        channel.getTenantId(), targetChannelMessageId);
                Object dataObj = original != null && original.get("data") instanceof Map<?, ?> ? original.get("data") : original;
                String originalMessageId = dataObj instanceof Map<?, ?> m && m.get("id") != null
                        ? String.valueOf(m.get("id")) : null;
                if (originalMessageId == null || originalMessageId.isBlank()) {
                    log.debug("Ignoring Instagram reaction for unknown message mid={}", reaction.getMid());
                    return;
                }
                Map<String, Object> req = new HashMap<>();
                req.put("emoji", emoji);
                req.put("user_id", reactorUserId);
                req.put("user_name", reactorName);
                if (reactorAvatar != null) req.put("user_avatar", reactorAvatar);
                req.put("action", action);
                messageClient.setReaction(originalMessageId, req);
            }
            log.info("Queued Instagram reaction channelId={} igUserId={} senderIgsid={} shopSelf={} mid={} action={} emoji={}",
                    channel.getId(), igUserId, senderIgsid, isShopSelfReaction, reaction.getMid(), action, emoji);
            clearInboundFailure(channel);
        } catch (RuntimeException ex) {
            if (!outboxEnabled) {
                deliveryTracker.releaseInboundEvent(channel.getId(), externalEventId);
            }
            throw ex;
        }
    }

    /**
     * Option 2:
     * - If mid was sent by NexusHub (tracked in Redis), skip to avoid duplicate.
     * - If mid was sent directly from the shop's Instagram mobile/web app, sync it into the NexusHub
     *   conversation as an OUTBOUND AGENT message without triggering Fin AI.
     */
    private void handleShopEcho(TenantChannel channel, String igUserId, InstagramWebhookPayload.Messaging event) {
        InstagramWebhookPayload.Message message = event.getMessage();
        String mid = message.getMid();
        if (event.getRecipient() == null || event.getRecipient().getId() == null || event.getRecipient().getId().isBlank()) {
            return;
        }
        String customerIgsid = event.getRecipient().getId();
        if ((mid != null && !mid.isBlank() && wasSentByNexusHub(channel.getId(), mid))
                || consumeRecentOutbound(channel.getId(), customerIgsid, echoFingerprint(message))) {
            log.debug("Skipping Instagram echo for NexusHub-sent message channelId={} mid={}", channel.getId(), mid);
            return;
        }

        String dedupEventId = "echo:" + firstNonBlank(mid, event.getTimestamp() + ":" + customerIgsid);
        boolean outboxEnabled = inboundOutboxFeatureFlags.isInstagramEnabled();
        if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channel.getId(), dedupEventId)) {
            return;
        }

        try {
            String contactId = getOrCreateInstagramContact(channel, igUserId, customerIgsid);
            String conversationId = conversationClient.getOrCreateActiveConversation(
                    contactId,
                    ChannelType.INSTAGRAM.name(),
                    channel.getTenantId(),
                    channel.getId());
            bindingRepository.upsert(conversationId, channel.getId(), customerIgsid, customerIgsid);

            String channelMessageId = buildChannelMessageId(channel.getId(), mid, event.getTimestamp(), customerIgsid);
            List<Map<String, Object>> attachments = extractAttachments(channel, message);
            String content = resolveContent(message, attachments);

            Map<String, Object> payload = new HashMap<>();
            payload.put("source", "instagram_echo");
            payload.put("channelId", channel.getId());
            payload.put("igUserId", igUserId);
            payload.put("recipientIgsid", customerIgsid);
            payload.put("instagramMid", firstNonBlank(mid, ""));
            payload.put("skipOutboundDispatch", true);

            String shopDisplayName = firstNonBlank(
                    channel.getDisplayName(),
                    configValue(channel, CONFIG_USERNAME) != null ? "@" + configValue(channel, CONFIG_USERNAME) : "Instagram App");

            SaveMessageRequest msgReq = SaveMessageRequest.builder()
                    .conversationId(conversationId)
                    .tenantId(channel.getTenantId())
                    .senderId("ig-app:" + igUserId)
                    .senderName(shopDisplayName)
                    .senderType("AGENT")
                    .direction("OUTBOUND")
                    .messageType(!attachments.isEmpty() ? "MEDIA" : "TEXT")
                    .content(content)
                    .channelMessageId(channelMessageId)
                    .sentAt(event.getTimestamp() != null ? Instant.ofEpochMilli(event.getTimestamp()) : Instant.now())
                    .payload(payload)
                    .attachments(attachments)
                    .build();

            boolean queued;
            if (outboxEnabled) {
                queued = inboundMessageOutboxService.enqueue("INSTAGRAM", channel.getId(), channelMessageId, msgReq);
            } else {
                messageClient.saveMessage(msgReq);
                queued = true;
            }
            log.info("Queued external Instagram app reply into Inbox channelId={} conversationId={} queued={} mid={}",
                    channel.getId(), conversationId, queued, mid);
        } catch (RuntimeException ex) {
            if (!outboxEnabled) {
                deliveryTracker.releaseInboundEvent(channel.getId(), dedupEventId);
            }
            throw ex;
        }
    }

    private void persistInboundCustomerMessage(TenantChannel channel, String igUserId, InstagramWebhookPayload.Messaging event) {
        String senderIgsid = event.getSender().getId();
        InstagramAccountProfile profile = fetchSenderProfile(channel, senderIgsid);
        String senderName = firstNonBlank(profile != null ? profile.displayName() : null, DEFAULT_GUEST_NAME);
        String senderAvatar = profile != null ? profile.avatarUrl() : null;

        String contactId = getOrCreateInstagramContact(channel, igUserId, senderIgsid, profile);
        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                ChannelType.INSTAGRAM.name(),
                channel.getTenantId(),
                channel.getId());
        bindingRepository.upsert(conversationId, channel.getId(), senderIgsid, senderIgsid);

        InstagramWebhookPayload.Message igMessage = event.getMessage();
        String mid = igMessage.getMid();
        String channelMessageId = buildChannelMessageId(channel.getId(), mid, event.getTimestamp(), senderIgsid);
        List<Map<String, Object>> attachments = extractAttachments(channel, igMessage);
        String content = resolveContent(igMessage, attachments);

        Map<String, Object> payload = new HashMap<>();
        payload.put("source", "instagram_dm");
        if (finTicketIngressSecret != null && !finTicketIngressSecret.isBlank() && content != null) {
            String claim = String.join("\n", "fin-ticket-v1", channel.getTenantId(), channel.getId(),
                    conversationId, contactId, channelMessageId, content);
            payload.put("finTicketProof", hmacSha256Base64Url(finTicketIngressSecret, claim));
        }
        payload.put("channelId", channel.getId());
        payload.put("igUserId", igUserId);
        payload.put("senderIgsid", senderIgsid);
        payload.put("senderName", senderName);
        if (senderAvatar != null) {
            payload.put("senderAvatar", senderAvatar);
        }
        payload.put("instagramMid", firstNonBlank(mid, ""));
        payload.put("instagramTimestamp", event.getTimestamp() != null ? event.getTimestamp() : 0L);
        if (igMessage.getReplyTo() != null && igMessage.getReplyTo().getMid() != null && !igMessage.getReplyTo().getMid().isBlank()) {
            payload.put("instagramReplyToMid", igMessage.getReplyTo().getMid());
            payload.put("instagramReplyToChannelMessageId",
                    ChannelMessageIds.build(ChannelMessageIds.INSTAGRAM, channel.getId(), igMessage.getReplyTo().getMid()));
        }
        if (!attachments.isEmpty()) {
            payload.put("instagramAttachments", attachments);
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
                .sentAt(event.getTimestamp() != null ? Instant.ofEpochMilli(event.getTimestamp()) : Instant.now())
                .payload(payload)
                .attachments(attachments)
                .build();

        boolean queued;
        if (inboundOutboxFeatureFlags.isInstagramEnabled()) {
            queued = inboundMessageOutboxService.enqueue("INSTAGRAM", channel.getId(), channelMessageId, msgReq);
        } else {
            messageClient.saveMessage(msgReq);
            queued = true;
        }
        log.info("Queued Instagram inbound DM channelId={} igUserId={} senderIgsid={} conversationId={} queued={} mid={}",
                channel.getId(), igUserId, senderIgsid, conversationId, queued, mid);
        clearInboundFailure(channel);
    }

    public String sendOutboundText(TenantChannel channel, String recipientIgsid, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
        String igUserId = configValue(channel, CONFIG_IG_USER_ID);
        List<String> parts = splitText(text, MAX_INSTAGRAM_TEXT_LENGTH);
        String lastMessageId = null;
        for (int i = alreadySentParts; i < parts.size(); i++) {
            try {
                String partText = parts.get(i);
                String mid = instagramApiClient.sendTextMessage(accessToken, igUserId, recipientIgsid, partText, isUnifiedLogin());
                markRecentOutbound(channel.getId(), recipientIgsid, "text:" + partText.trim());
                if (mid != null && !mid.isBlank()) {
                    markSentByNexusHub(channel.getId(), mid);
                    lastMessageId = mid;
                }
                if (onPartSent != null) {
                    onPartSent.accept(i + 1);
                }
            } catch (InstagramApiException ex) {
                handleOutboundApiException(channel, ex);
                throw ex;
            }
        }
        return lastMessageId;
    }

    public String sendOutboundAttachments(TenantChannel channel, String recipientIgsid,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }
        String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
        String igUserId = configValue(channel, CONFIG_IG_USER_ID);
        String lastMessageId = null;
        for (int i = alreadySentAttachments; i < attachments.size(); i++) {
            MessageAttachmentEvent att = attachments.get(i);
            if (att == null || att.getFileUrl() == null || att.getFileUrl().isBlank()) {
                continue;
            }
            String igType = resolveInstagramAttachmentType(att.getMimeType(), att.getFileUrl());
            try {
                String mid = instagramApiClient.sendAttachmentMessage(accessToken, igUserId, recipientIgsid, igType, att.getFileUrl(), isUnifiedLogin());
                markRecentOutbound(channel.getId(), recipientIgsid, "att:" + igType);
                if (mid != null && !mid.isBlank()) {
                    markSentByNexusHub(channel.getId(), mid);
                    lastMessageId = mid;
                }
                if (onAttachmentSent != null) {
                    onAttachmentSent.accept(i + 1);
                }
            } catch (InstagramApiException ex) {
                handleOutboundApiException(channel, ex);
                throw ex;
            }
        }
        return lastMessageId;
    }

    public void sendPrivateOutbound(TenantChannel channel, String recipientIgsid, String text,
            List<MessageAttachmentEvent> attachments, int alreadySent, Function<MessageAttachmentEvent, String> sign,
            BiConsumer<Integer, String> onPartSent) {
        String token = configValue(channel, CONFIG_ACCESS_TOKEN);
        String account = configValue(channel, CONFIG_IG_USER_ID);
        List<String> textParts = text == null ? List.of() : splitText(text, MAX_INSTAGRAM_TEXT_LENGTH);
        for (int i = Math.max(alreadySent, 0); i < textParts.size() + attachments.size(); i++) {
            String mid;
            String echo;
            if (i < textParts.size()) {
                String part = textParts.get(i);
                try {
                    mid = instagramApiClient.sendTextMessage(token, account, recipientIgsid, part, isUnifiedLogin());
                } catch (InstagramApiException ex) {
                    handleOutboundApiException(channel, ex);
                    throw ex;
                }
                echo = "text:" + part.trim();
            } else {
                MessageAttachmentEvent attachment = attachments.get(i - textParts.size());
                String url = sign.apply(attachment);
                String type = PrivateChatAttachmentService.metaAttachmentType(attachment.getMimeType());
                try {
                    mid = instagramApiClient.sendAttachmentMessage(token, account, recipientIgsid, type, url, isUnifiedLogin());
                } catch (InstagramApiException ex) {
                    // Provider errors can echo the signed URL. Preserve error classification without its text or cause.
                    var safe = new InstagramApiException("Instagram could not deliver private chat image.",
                            ex.getHttpStatus(), ex.getErrorCode(), ex.getErrorSubcode());
                    handleOutboundApiException(channel, safe);
                    throw safe;
                } catch (RuntimeException ex) {
                    throw new InstagramApiException("Instagram could not deliver private chat image.", 502);
                }
                echo = "att:" + type;
            }
            if (mid == null || mid.isBlank()) {
                throw new IllegalStateException("Instagram did not acknowledge outbound message.");
            }
            markRecentOutbound(channel.getId(), recipientIgsid, echo);
            markSentByNexusHub(channel.getId(), mid);
            onPartSent.accept(i + 1, mid);
        }
    }

    public void sendOutboundReaction(TenantChannel channel, String recipientIgsid, String targetMid, String emojiOrNull) {
        if (channel == null || channel.getChannelType() != ChannelType.INSTAGRAM) {
            throw new IllegalArgumentException("Channel is not an Instagram channel.");
        }
        if (targetMid == null || targetMid.isBlank()) {
            return;
        }
        String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
        String igUserId = configValue(channel, CONFIG_IG_USER_ID);
        try {
            try {
                sendReaction(channel, accessToken, igUserId, recipientIgsid, targetMid, emojiOrNull);
            } catch (InstagramApiException ex) {
                if (!Integer.valueOf(100).equals(ex.getErrorCode()) || !Integer.valueOf(2534002).equals(ex.getErrorSubcode())) {
                    throw ex;
                }
                String alternative = InstagramMessageIds.alternative(targetMid).orElseThrow(() -> ex);
                sendReaction(channel, accessToken, igUserId, recipientIgsid, alternative, emojiOrNull);
            }
        } catch (InstagramApiException ex) {
            handleOutboundApiException(channel, ex);
            throw ex;
        }
    }

    private void sendReaction(TenantChannel channel, String accessToken, String igUserId, String recipientIgsid,
            String targetMid, String emojiOrNull) {
        boolean remove = emojiOrNull == null || emojiOrNull.isBlank();
        String fingerprint = remove ? "react:unreact:❤️" : "react:react:" + emojiOrNull;
        markRecentOutbound(channel.getId(), targetMid, fingerprint);
        try {
            if (remove) {
                instagramApiClient.removeMessageReaction(accessToken, igUserId, recipientIgsid, targetMid, isUnifiedLogin());
            } else {
                instagramApiClient.sendMessageReaction(accessToken, igUserId, recipientIgsid, targetMid, emojiOrNull, isUnifiedLogin());
            }
        } catch (InstagramApiException ex) {
            if (Integer.valueOf(100).equals(ex.getErrorCode()) && Integer.valueOf(2534002).equals(ex.getErrorSubcode())) {
                consumeRecentOutbound(channel.getId(), targetMid, fingerprint);
            }
            throw ex;
        }
    }

    private void handleOutboundApiException(TenantChannel channel, InstagramApiException ex) {
        if (ex.isOutsideMessagingWindow()) {
            throw new InstagramApiException(
                    "Cannot send Instagram DM: the 24-hour customer messaging window has expired.",
                    ex.getHttpStatus(), ex.getErrorCode(), ex.getErrorSubcode(), ex);
        }
        if (ex.isTokenExpiredOrInvalid()) {
            Map<String, Object> config = new HashMap<>(channel.getConfig() != null ? channel.getConfig() : Map.of());
            config.put(CONFIG_TOKEN_STATUS, TOKEN_STATUS_RECONNECT_REQUIRED);
            channel.setConfig(config);
            tenantChannelRepository.save(channel);
            recordInboundFailure(channel, "Instagram access token expired or revoked. Please reconnect.");
        }
    }

    private String getOrCreateInstagramContact(TenantChannel channel, String igUserId, String igsid) {
        return getOrCreateInstagramContact(channel, igUserId, igsid, fetchSenderProfile(channel, igsid));
    }

    private String getOrCreateInstagramContact(TenantChannel channel, String igUserId, String igsid,
            InstagramAccountProfile profile) {
        String guestId = "ig:" + igUserId + ":" + igsid;
        String senderName = firstNonBlank(profile != null ? profile.displayName() : null, DEFAULT_GUEST_NAME);
        String senderAvatar = profile != null ? profile.avatarUrl() : null;

        Map<String, Object> attrs = new HashMap<>();
        attrs.put("instagramIgsid", igsid);
        attrs.put("instagramAccountId", igUserId);
        if (profile != null) {
            if (profile.getUsername() != null) attrs.put("instagramUsername", profile.getUsername());
            if (profile.getName() != null) attrs.put("instagramName", profile.getName());
            if (senderAvatar != null) attrs.put("instagramProfilePic", senderAvatar);
        }

        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(guestId)
                .name(senderName)
                .channelType(ChannelType.INSTAGRAM.name())
                .avatarUrl(senderAvatar)
                .customAttributes(attrs)
                .build();
        return contactClient.getOrCreateGuestContact(contactReq);
    }

    private InstagramAccountProfile fetchSenderProfile(TenantChannel channel, String igsid) {
        String accessToken = configValue(channel, CONFIG_ACCESS_TOKEN);
        if (accessToken == null || accessToken.isBlank()) {
            return null;
        }
        try {
            return instagramProfileCache.getOrLoad(channel.getId(), igsid,
                    () -> instagramApiClient.getUserProfile(accessToken, igsid, isUnifiedLogin()));
        } catch (Exception ex) {
            log.debug("Could not fetch Instagram sender profile igsid={}: {}", igsid, ex.getMessage());
            return null;
        }
    }

    private TenantChannel resolveChannelByIgUserId(String igUserId) {
        List<TenantChannel> matches = tenantChannelRepository.findAllInstagramByIgUserId(igUserId);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private List<Map<String, Object>> extractAttachments(TenantChannel channel, InstagramWebhookPayload.Message message) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (message == null || message.getAttachments() == null) {
            return result;
        }
        for (int i = 0; i < message.getAttachments().size(); i++) {
            InstagramWebhookPayload.Attachment att = message.getAttachments().get(i);
            if (att == null || att.getPayload() == null || att.getPayload().getUrl() == null
                    || att.getPayload().getUrl().isBlank()) {
                continue;
            }
            String type = firstNonBlank(att.getType(), "file").toLowerCase();
            String url = att.getPayload().getUrl();
            String stickerId = att.getPayload().getStickerId();
            boolean isSticker = (stickerId != null && !stickerId.isBlank())
                    || "sticker".equals(type) || "ig_sticker".equals(type) || "like_heart".equals(type);
            if (isSticker || "image".equals(type) || "video".equals(type) || "audio".equals(type) || "file".equals(type)) {
                String attachmentKind = isSticker ? "sticker"
                        : ("image".equals(type) || "video".equals(type) || "audio".equals(type)) ? type : "file";
                String mimeType = switch (attachmentKind) {
                    case "sticker" -> "image/webp";
                    case "image" -> "image/jpeg";
                    case "video" -> "video/mp4";
                    case "audio" -> "audio/mp4";
                    default -> "application/octet-stream";
                };
                String defaultFileName = switch (attachmentKind) {
                    case "sticker" -> "instagram-sticker-" + i + ".webp";
                    case "image" -> "instagram-image-" + i + ".jpg";
                    case "video" -> "instagram-video-" + i + ".mp4";
                    case "audio" -> "instagram-audio-" + i + ".m4a";
                    default -> "instagram-file-" + i;
                };
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", "ig:" + firstNonBlank(message.getMid(), "unknown") + ":" + i);
                item.put("file_name", firstNonBlank(att.getPayload().getTitle(), defaultFileName));
                item.put("file_url", url);
                item.put("mime_type", mimeType);
                item.put("file_size_byte", 0L);
                item.put("storage_key", "");
                item.put("content_id", firstNonBlank(stickerId, ""));
                item.put("disposition", "attachment");
                item.put("inline", false);
                item.put("attachment_kind", attachmentKind);
                if ("audio".equals(attachmentKind) && channel != null) {
                    try {
                        FacebookMediaStorageService.StoredMedia stored = facebookMediaStorageService.copyAudio(
                                url, channel.getTenantId(), channel.getId(), firstNonBlank(message.getMid(), "unknown"));
                        item.put("file_url", stored.fileUrl());
                        item.put("storage_key", stored.storageKey());
                        item.put("mime_type", stored.mimeType());
                        item.put("file_size_byte", stored.size());
                        item.put("upload_status", "READY");
                    } catch (RuntimeException ex) {
                        log.warn("Could not persist Instagram audio channelId={} mid={}: {}",
                                channel.getId(), message.getMid(), ex.getMessage());
                        item.put("upload_status", "FAILED");
                        item.put("upload_error", "Không thể tải tin nhắn thoại từ Instagram.");
                        item.put("file_url", "");
                    }
                }
                result.add(item);
            }
        }
        return result;
    }

    private String resolveContent(InstagramWebhookPayload.Message message, List<Map<String, Object>> attachments) {
        String text = message != null && message.getText() != null ? message.getText().trim() : "";
        String storyPrefix = "";
        if (message != null && message.getReplyTo() != null && message.getReplyTo().getStory() != null) {
            String storyUrl = message.getReplyTo().getStory().getUrl();
            storyPrefix = storyUrl != null && !storyUrl.isBlank()
                    ? "[Replied to story: " + storyUrl + "]\n"
                    : "[Replied to story]\n";
        }
        if (!text.isBlank()) {
            return storyPrefix + text;
        }
        if (message != null && message.getAttachments() != null && !message.getAttachments().isEmpty()) {
            InstagramWebhookPayload.Attachment first = message.getAttachments().get(0);
            String type = first != null && first.getType() != null ? first.getType().toLowerCase() : "";
            String url = first != null && first.getPayload() != null ? first.getPayload().getUrl() : null;
            if ("story_mention".equals(type)) {
                return url != null ? "[Mentioned you in a story: " + url + "]" : "[Mentioned you in a story]";
            }
            if ("share".equals(type) || "ig_reel".equals(type) || "reel".equals(type)) {
                return url != null ? "[Shared Instagram post/reel: " + url + "]" : "[Shared Instagram post/reel]";
            }
            if (!attachments.isEmpty()) {
                return "";
            }
        }
        if (!storyPrefix.isBlank()) {
            return storyPrefix.trim();
        }
        return "[Unsupported Instagram message]";
    }

    private void markSentByNexusHub(String channelId, String mid) {
        try {
            redisTemplate.opsForValue().set("instagram:sent_mid:" + channelId + ":" + mid, "1", SENT_MID_TTL);
        } catch (Exception ex) {
            log.debug("Could not cache sent Instagram mid={}: {}", mid, ex.getMessage());
        }
    }

    private boolean wasSentByNexusHub(String channelId, String mid) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey("instagram:sent_mid:" + channelId + ":" + mid));
        } catch (Exception ex) {
            log.debug("Could not check sent Instagram mid={}: {}", mid, ex.getMessage());
            return false;
        }
    }

    private void markRecentOutbound(String channelId, String recipientIgsid, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) return;
        String key = recentOutboundKey(channelId, recipientIgsid, fingerprint);
        try {
            redisTemplate.opsForValue().increment(key);
            redisTemplate.expire(key, Duration.ofSeconds(60));
        } catch (Exception ex) {
            log.debug("Could not mark recent Instagram outbound key={}: {}", key, ex.getMessage());
        }
    }

    private boolean consumeRecentOutbound(String channelId, String recipientIgsid, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) return false;
        String key = recentOutboundKey(channelId, recipientIgsid, fingerprint);
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) return false;
            long remaining = redisTemplate.opsForValue().decrement(key);
            if (remaining <= 0) {
                redisTemplate.delete(key);
            }
            return remaining >= 0;
        } catch (Exception ex) {
            log.debug("Could not consume recent Instagram outbound key={}: {}", key, ex.getMessage());
            return false;
        }
    }

    private String recentOutboundKey(String channelId, String recipientIgsid, String fingerprint) {
        String digest = Integer.toHexString(fingerprint.hashCode()) + ":" + fingerprint.length();
        return "instagram:sent_recent:" + channelId + ":" + recipientIgsid + ":" + digest;
    }

    private String echoFingerprint(InstagramWebhookPayload.Message message) {
        if (message == null) return null;
        if (message.getText() != null && !message.getText().isBlank()) {
            return "text:" + message.getText().trim();
        }
        if (message.getAttachments() != null && !message.getAttachments().isEmpty()) {
            InstagramWebhookPayload.Attachment first = message.getAttachments().get(0);
            if (first != null && first.getType() != null && !first.getType().isBlank()) {
                return "att:" + first.getType().trim().toLowerCase();
            }
        }
        return null;
    }

    private void recordInboundFailure(TenantChannel channel, String reason) {
        if (channel == null || channel.getId() == null) return;
        String clipped = reason != null && reason.length() > MAX_STORED_ERROR_LENGTH
                ? reason.substring(0, MAX_STORED_ERROR_LENGTH)
                : firstNonBlank(reason, "Unknown Instagram error");
        try {
            tenantChannelRepository.recordInboundError(channel.getId(), clipped, Instant.now().getEpochSecond());
        } catch (Exception ex) {
            log.debug("Could not record Instagram inbound error channelId={}: {}", channel.getId(), ex.getMessage());
        }
    }

    private void clearInboundFailure(TenantChannel channel) {
        if (channel == null || channel.getId() == null) return;
        try {
            tenantChannelRepository.clearInboundError(channel.getId());
        } catch (Exception ex) {
            log.debug("Could not clear Instagram inbound error channelId={}: {}", channel.getId(), ex.getMessage());
        }
    }

    private String expectedWebhookUrl() {
        String base = trimTrailingSlash(webhookPublicBaseUrl);
        return base.isBlank() ? "/api/v1/public/instagram/webhook" : base + "/api/v1/public/instagram/webhook";
    }

    private void requireOAuthConfig() {
        if (oauthAppId == null || oauthAppId.isBlank()
                || oauthAppSecret == null || oauthAppSecret.isBlank()
                || oauthRedirectUri == null || oauthRedirectUri.isBlank()) {
            throw new IllegalStateException(
                    "Instagram OAuth is not configured on the server (missing INSTAGRAM_APP_ID, INSTAGRAM_APP_SECRET, or INSTAGRAM_OAUTH_REDIRECT_URI).");
        }
    }

    private String effectiveOAuthScopes() {
        return (oauthScopes == null || oauthScopes.isBlank()) ? DEFAULT_OAUTH_SCOPES : oauthScopes.trim();
    }

    private String signState(String tenantId, String targetInboxId, String channelId, String popupOrigin) {
        String payload = String.join("\n",
                tenantId != null ? tenantId : "",
                targetInboxId != null ? targetInboxId : "",
                channelId != null ? channelId : "",
                popupOrigin != null ? popupOrigin : "",
                String.valueOf(Instant.now().getEpochSecond()));
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = hmacSha256Base64Url(oauthAppSecret, encoded);
        return encoded + "." + signature;
    }

    private static boolean verifySignature(byte[] rawBody, String signatureHeader, String appSecret) {
        if (appSecret == null || appSecret.isBlank() || signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        String providedHex = signatureHeader.substring("sha256=".length()).trim();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expectedHex = HexFormat.of().formatHex(mac.doFinal(rawBody));
            return MessageDigest.isEqual(
                    expectedHex.getBytes(StandardCharsets.UTF_8),
                    providedHex.toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return false;
        }
    }

    private static byte[] readBodyLimited(HttpServletRequest request) throws IOException {
        try (InputStream is = request.getInputStream()) {
            byte[] buf = is.readNBytes(MAX_BODY_BYTES + 1);
            if (buf.length > MAX_BODY_BYTES) {
                throw new IllegalArgumentException("Payload exceeds " + MAX_BODY_BYTES + " bytes");
            }
            return buf;
        }
    }

    private static String buildChannelMessageId(String channelId, String mid, Long timestamp, String participantId) {
        String ref = (mid != null && !mid.isBlank()) ? mid : (timestamp + ":" + participantId);
        return ChannelMessageIds.build(ChannelMessageIds.INSTAGRAM, channelId, ref);
    }

    private static String resolveInstagramAttachmentType(String contentType, String url) {
        String ct = contentType != null ? contentType.toLowerCase() : "";
        if (ct.startsWith("image/")) return "image";
        if (ct.startsWith("video/")) return "video";
        if (ct.startsWith("audio/")) return "audio";
        if (ct.equals("application/pdf")) return "file";
        String lowerUrl = url != null ? url.toLowerCase() : "";
        if (lowerUrl.matches(".*\\.(png|jpe?g|gif|webp)(\\?.*)?$")) return "image";
        if (lowerUrl.matches(".*\\.(mp4|mov|webm)(\\?.*)?$")) return "video";
        if (lowerUrl.matches(".*\\.(mp3|m4a|wav|ogg)(\\?.*)?$")) return "audio";
        return "image";
    }

    private static List<String> splitText(String text, int maxLength) {
        if (text == null || text.isBlank()) return List.of();
        if (text.length() <= maxLength) return List.of(text);
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + maxLength, text.length());
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    private static String hmacSha256Base64Url(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not compute HMAC-SHA256", ex);
        }
    }

    private static byte[] decodeBase64Url(String encoded) {
        try {
            return Base64.getUrlDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid base64url OAuth state.", ex);
        }
    }

    public static String configValue(TenantChannel channel, String key) {
        if (channel == null || channel.getConfig() == null) return null;
        Object val = channel.getConfig().get(key);
        if (val == null) return null;
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? null : s;
    }

    private static Long configLong(TenantChannel channel, String key) {
        if (channel == null || channel.getConfig() == null) return null;
        Object val = channel.getConfig().get(key);
        if (val instanceof Number n) return n.longValue();
        if (val == null) return null;
        try {
            return Long.parseLong(String.valueOf(val).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Boolean configBoolean(TenantChannel channel, String key) {
        if (channel == null || channel.getConfig() == null) return null;
        Object val = channel.getConfig().get(key);
        if (val instanceof Boolean b) return b;
        return val != null ? Boolean.parseBoolean(String.valueOf(val)) : null;
    }

    private static String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a.trim() : b;
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String trimTrailingSlash(String value) {
        if (value == null) return "";
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}

