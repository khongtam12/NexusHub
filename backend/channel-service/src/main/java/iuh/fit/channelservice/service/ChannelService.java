package iuh.fit.channelservice.service;

import iuh.fit.channelservice.util.WidgetOriginPolicy;
import iuh.fit.channelservice.dto.facebook.OAuthState;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthStartRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthConnectRequest;
import iuh.fit.channelservice.dto.request.InstagramOAuthStartRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.facebook.FacebookPageAccount;
import iuh.fit.channelservice.dto.instagram.InstagramAccountProfile;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.EmailChannelResponse;
import iuh.fit.channelservice.dto.response.FacebookConnectionResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthStartResponse;
import iuh.fit.channelservice.dto.response.FacebookOAuthPageSelectionResponse;
import iuh.fit.channelservice.dto.response.InstagramConnectionResponse;
import iuh.fit.channelservice.dto.response.InstagramOAuthStartResponse;
import iuh.fit.channelservice.dto.facebook.FacebookOAuthPendingSelection;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.response.TeamInboxResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.lifecycle.ChannelLifecycleHandler;
import iuh.fit.channelservice.lifecycle.ChannelLifecycleHandlers;
import iuh.fit.channelservice.lifecycle.ChannelOperation;
import iuh.fit.channelservice.lifecycle.EmailChannelHandler;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {

    static final String IDENTITY_FINGERPRINT_INDEX = "ux_tenant_channels_identity_fingerprint";
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMapper channelMapper;
    private final WorkspaceClient workspaceClient;
    private final ConversationClient conversationClient;
    private final TelegramService telegramService;
    private final FacebookService facebookService;
    private final InstagramService instagramService;
    private final ChannelConfigPolicies configPolicies;
    private final ChannelLifecycleHandlers lifecycleHandlers;
    private final PlanEntitlementGuard planEntitlementGuard;
    private final TenantChannelSettingService channelSettingService;

    private TenantChannel requireOwnedChannel(String id, String callerTenantId) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new ChannelNotFoundException("Không tìm thấy kênh với ID: " + id));

        if (callerTenantId == null || callerTenantId.isBlank()
                || !callerTenantId.equals(channel.getTenantId())) {
            log.warn("Chặn truy cập kênh chéo tenant: channelId={}, tenant sở hữu={}, tenant người gọi={}",
                    id, channel.getTenantId(), callerTenantId);
            throw new ChannelNotFoundException("Không tìm thấy kênh với ID: " + id);
        }
        return channel;
    }

    private TenantChannel saveChannel(TenantChannel channel) {
        try {
            return tenantChannelRepository.save(channel);
        } catch (DataIntegrityViolationException ex) {
            if (isIdentityFingerprintViolation(ex)) {
                log.warn("Hai request cùng đăng ký một danh tính kênh, unique index đã chặn: channelId={}",
                        channel.getId());
                throw lifecycleHandlers.forType(channel.getChannelType()).duplicateIdentityException();
            }
            throw ex;
        }
    }

    private boolean isIdentityFingerprintViolation(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause().getMessage();
        return message != null && message.contains(IDENTITY_FINGERPRINT_INDEX);
    }

    /**
     * Ghi lại dấu vân tay danh tính của kênh vào config, là thứ unique index dựa vào để
     * chặn hai kênh cùng dùng một bot. Luôn gán map mới thay vì sửa tại chỗ: config có thể
     * là map bất biến hoặc chính là map mà Hibernate đang giữ làm bản chụp.
     */
    private void syncIdentityFingerprint(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : new HashMap<>();
        String fingerprint = lifecycleHandlers.forType(channel.getChannelType()).identityFingerprint(config);
        if (fingerprint == null) {
            config.remove(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        } else {
            config.put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, fingerprint);
        }
        channel.setConfig(config);
    }

    private void clearIdentityFingerprint(TenantChannel channel) {
        if (channel.getConfig() == null || !channel.getConfig().containsKey(ChannelConfigPolicies.IDENTITY_FINGERPRINT)) {
            return;
        }
        Map<String, Object> config = new HashMap<>(channel.getConfig());
        config.remove(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        channel.setConfig(config);
    }

    private String requireCallerTenant(String callerTenantId) {
        if (callerTenantId == null || callerTenantId.isBlank()) {
            throw new IllegalArgumentException("Thiếu X-Tenant-Id, không xác định được workspace của người gọi");
        }
        return callerTenantId;
    }

    private static void requireWidgetOrigins(Map<String, Object> config) {
        if (!WidgetOriginPolicy.hasDomains(config)) {
            throw new IllegalArgumentException("Enter at least one valid widget website origin without a path.");
        }
    }

    public ChannelResponse createChannel(CreateChannelRequest request, String callerTenantId) {
        request.setTenantId(requireCallerTenant(callerTenantId));
        long connectedChannels = tenantChannelRepository.countByTenantIdAndDeletedAtIsNull(request.getTenantId());
        planEntitlementGuard.requireQuotaCapacity(request.getTenantId(), "MAX_CHANNELS", connectedChannels);

        Map<String, Object> config = request.getConfig() != null ? new HashMap<>(request.getConfig()) : new HashMap<>();
        // Cùng lý do với updateChannel: khoá hệ thống do client gửi lên (ví dụ webhookSecret)
        // sẽ được registerWebhook dùng lại nguyên văn nếu không bỏ đi ở đây.
        config.keySet().removeAll(configPolicies.systemOnlyKeys());
        if (request.getDomain() != null) config.put("domain", request.getDomain());
        if (request.getTargetInboxId() != null) config.put("targetInboxId", request.getTargetInboxId());
        if (request.getChannelType() == ChannelType.WEB_WIDGET) requireWidgetOrigins(config);

        ChannelLifecycleHandler handler = lifecycleHandlers.forType(request.getChannelType());
        ChannelOperation op = ChannelOperation.forCreate(request.getChannelType(), config);
        handler.validateAndNormalize(op);

        TenantChannel tenantChannel = TenantChannel.builder()
                .tenantId(request.getTenantId())
                .channelType(request.getChannelType())
                .displayName(request.getDisplayName())
                .config(config)
                .isActive(true)
                .build();

        syncIdentityFingerprint(tenantChannel);
        TenantChannel savedTenantChannel = saveChannel(tenantChannel);
        String channelId = savedTenantChannel.getId();
        op.setChannel(savedTenantChannel);

        try {
            // STEP 2 (T2): Gọi workspace-service để lưu TẤT CẢ các Domain vào tenant_domain (isVerified = true)
            String domainInput = request.getDomain();
            if (domainInput == null && config.get("domain") != null) {
                domainInput = String.valueOf(config.get("domain"));
            }

            if (domainInput != null && !domainInput.isBlank()) {
                String[] domains = domainInput.split(",");
                for (String rawDomain : domains) {
                    String cleanDomain = rawDomain.trim();
                    if (!cleanDomain.isEmpty()) {
                        log.info("Saga Step 2: Registering domain={} for tenantId={}", cleanDomain, request.getTenantId());
                        workspaceClient.registerVerifiedDomain(request.getTenantId(), cleanDomain);
                    }
                }
            }

            // STEP 3 (T3): Gọi conversation-service để lưu Mapping (inbox_id, channel_id)
            String targetInboxId = request.getTargetInboxId();
            if (targetInboxId == null && config.get("targetInboxId") != null) {
                targetInboxId = String.valueOf(config.get("targetInboxId"));
            }

            if (targetInboxId != null && !targetInboxId.isBlank()) {
                log.info("Saga Step 3: Mapping channelId={} to inboxId={}", channelId, targetInboxId);
                conversationClient.mapChannelToInbox(request.getTenantId(), targetInboxId, channelId);
            }

            // STEP 4 (T4): Bước riêng của loại kênh (Telegram: đăng ký webhook). Lỗi ở đây
            // cũng đi vào nhánh bồi hoàn, tránh để lại kênh chết trong DB.
            handler.afterCreated(op);
            if (op.isResaveRequested()) {
                op.setChannel(saveChannel(op.getChannel()));
            }
            op.setSavedChannel(op.getChannel());

            handler.afterCreateSaved(op);
            return channelMapper.toChannelResponse(op.getChannel());

        } catch (Exception ex) {
            log.error("❌ Saga Transaction Failed at Step 2/3! Initiating Rollback for channelId={}", channelId, ex);

            handler.compensateCreate(op);

            try {
                tenantChannelRepository.deleteById(channelId);
                log.info("✅ Successfully executed Compensating Action C1: Deleted channelId={}", channelId);


            } catch (Exception undoEx) {
                log.error("Critical Failure executing Compensating Action C1 for channelId={}", channelId, undoEx);
            }

            throw ex;
        }
    }

    private String readString(Map<String, Object> config, String key) {
        if (config == null || config.get(key) == null) {
            return null;
        }
        return String.valueOf(config.get(key));
    }

    private String normalizeEmail(String email) {
        return EmailChannelHandler.normalizeEmail(email);
    }

    public List<ChannelResponse> getChannelsByTennant(String callerTenantId){
        // Kênh xoá chỉ bị đánh dấu deleted_at rồi chờ purge sau 30 ngày; không lọc thì
        // kênh đã xoá vẫn hiện trong trang cài đặt suốt thời gian đó.
        return tenantChannelRepository.findByTenantIdAndDeletedAtIsNull(requireCallerTenant(callerTenantId))
                .stream()
                .map(channel->channelMapper.toChannelResponse(channel))
                .collect(Collectors.toList());

    }

    public ChannelResponse getChannelByIdForTenant(String id, String callerTenantId) {
        return channelMapper.toChannelResponse(requireOwnedChannel(id, callerTenantId));
    }

    public List<ChannelResponse> getWebWidgetChannelsByTenant(String tenantId) {
        return tenantChannelRepository.findByTenantIdAndChannelTypeAndDeletedAtIsNull(tenantId, ChannelType.WEB_WIDGET)
                .stream()
                .map(channelMapper::toChannelResponse)
                .collect(Collectors.toList());
    }
    public List<EmailChannelResponse> getEmailChannelsByTenant(String tenantId) {
        return tenantChannelRepository
                .findByTenantIdAndChannelTypeAndDeletedAtIsNull(tenantId, ChannelType.EMAIL)
                .stream()
                .map(this::toEmailChannelResponse)
                .collect(Collectors.toList());
    }
    public List<EmailChannelResponse> getEmailChannelIsActivesByTenant(String tenantId) {
        return tenantChannelRepository
                .findByTenantIdAndChannelTypeAndIsActiveTrueAndDeletedAtIsNull(tenantId,ChannelType.EMAIL,null)
                .stream()
                .map(this::toEmailChannelResponse)
                .collect(Collectors.toList());
    }


    private EmailChannelResponse toEmailChannelResponse(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig() != null ? channel.getConfig() : Map.of();
        String targetInboxId = readString(config, "targetInboxId");

        return EmailChannelResponse.builder()
                .id(channel.getId())
                .displayName(firstNonBlank(readString(config, "fromName"), channel.getDisplayName()))
                .mailboxEmail(firstNonBlank(readString(config, "mailboxEmail"), readString(config, "email")))
                .mailProvider(readString(config, "mailProvider"))
                .targetInboxId(targetInboxId)
                .targetInboxName(resolveInboxName(targetInboxId))
                .isActive(channel.isActive())
                .build();
    }

    private String resolveInboxName(String inboxId) {
        if (inboxId == null || inboxId.isBlank()) {
            return null;
        }

        try {
            TeamInboxResponse inbox = conversationClient.getInboxById(inboxId);
            return inbox != null ? inbox.getName() : null;
        } catch (Exception ex) {
            log.warn("Could not resolve inbox name for inboxId={}: {}", inboxId, ex.getMessage());
            return null;
        }
    }

    private String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }

    public ChannelResponse getChannelById(String identifier) {
        return tenantChannelRepository.findById(identifier)
                .map(channelMapper::toChannelResponse)
                .orElseGet(() -> {
                    String tenantId = identifier;
                    try {
                        String fetchedTenantId = workspaceClient.getTenantIdByAppId(identifier);
                        if (fetchedTenantId != null && !fetchedTenantId.isBlank()) {
                            tenantId = fetchedTenantId;
                        }
                    } catch (Exception e) {
                        log.warn("Could not fetch tenantId for appId={}: {}", identifier, e.getMessage());
                    }

                    // Nhánh này phục vụ widget nhúng (tra theo appId của tenant). Không lọc
                    // theo loại kênh thì tenant có kênh Telegram sẽ bị trả về kênh Telegram
                    // kèm token qua endpoint public của widget.
                    return tenantChannelRepository.findByTenantId(tenantId)
                            .stream()
                            .filter(channel -> channel.getChannelType() == ChannelType.WEB_WIDGET)
                            .findFirst()
                            .map(channelMapper::toChannelResponse)
                            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID hoặc AppID: " + identifier));
                });
    }

    public ChannelStatusResponse getChannelStatus(String id) {
        return tenantChannelRepository.findById(id)
                .map(channel -> {
                    String status = resolveChannelStatus(channel);
                    boolean canSend = "ACTIVE".equals(status);
                    return ChannelStatusResponse.builder()
                            .channelId(channel.getId())
                            .tenantId(channel.getTenantId())
                            .channelType(channel.getChannelType().name())
                            .status(status)
                            .canSend(canSend)
                            .reason(canSend ? null : resolveChannelBlockedReason(status))
                            .brandId(channel.getBrandId())
                            .build();
                })
                .orElse(ChannelStatusResponse.builder()
                        .channelId(id)
                        .status("MISSING")
                        .canSend(false)
                        .reason("Channel is missing")
                        .build());
    }

    private String resolveChannelStatus(TenantChannel channel) {
        if (channel.getDeletedAt() != null) {
            return "DELETED";
        }
        if (!channel.isActive()) {
            return "PAUSED";
        }
        return "ACTIVE";
    }

    private String resolveChannelBlockedReason(String status) {
        if ("PAUSED".equals(status)) {
            return "Channel is paused";
        }
        if ("DELETED".equals(status)) {
            return "Channel was deleted";
        }
        return "Channel is missing";
    }
    public ChannelResponse assignBrand(String id, String brandId, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        channel.setBrandId(brandId == null || brandId.isBlank() ? null : brandId);
        return channelMapper.toChannelResponse(saveChannel(channel));
    }

    public ChannelResponse updateChannel(String id, UpdateChannelRequest request, String callerTenantId){
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if(request.getDisplayName() != null){
            channel.setDisplayName(request.getDisplayName());
        }

        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : new HashMap<>();
        Map<String, Object> previousConfig = new HashMap<>(config);
        if(request.getConfig() != null){
            Map<String, Object> incoming = new HashMap<>(request.getConfig());

            incoming.keySet().removeAll(configPolicies.systemOnlyKeys());

            for (String secretKey : configPolicies.secretKeys()) {
                Object incomingSecret = incoming.get(secretKey);
                if (incomingSecret != null && String.valueOf(incomingSecret).contains(ChannelMapper.MASK)) {
                    incoming.remove(secretKey);
                }
            }

            config.putAll(incoming);
        }

        if (request.getDomain() != null) config.put("domain", request.getDomain());
        if (channel.getChannelType() == ChannelType.WEB_WIDGET
                && (request.getDomain() != null
                        || (request.getConfig() != null && request.getConfig().containsKey("domain"))
                        || Boolean.TRUE.equals(request.getIsActive()))) {
            requireWidgetOrigins(config);
        }
        if (request.getDomain() != null) {
            String domainInput = request.getDomain();
            if (!domainInput.isBlank()) {
                String[] domains = domainInput.split(",");
                for (String rawDomain : domains) {
                    String cleanDomain = rawDomain.trim();
                    if (!cleanDomain.isEmpty()) {
                        try {
                            workspaceClient.registerVerifiedDomain(channel.getTenantId(), cleanDomain);
                        } catch (Exception e) {
                            log.warn("Could not register domain {} on update: {}", cleanDomain, e.getMessage());
                        }
                    }
                }
            }
        }

        if (request.getTargetInboxId() != null) {
            config.put("targetInboxId", request.getTargetInboxId());
            if (!request.getTargetInboxId().isBlank()) {
                try {
                    conversationClient.mapChannelToInbox(channel.getTenantId(), request.getTargetInboxId(), channel.getId());
                } catch (Exception e) {
                    log.warn("Could not map channel {} to inbox {}: {}", channel.getId(), request.getTargetInboxId(), e.getMessage());
                }
            }
        }

        boolean nextActive = request.getIsActive() != null ? request.getIsActive() : channel.isActive();
        ChannelLifecycleHandler handler = lifecycleHandlers.forType(channel.getChannelType());
        ChannelOperation op = ChannelOperation.forUpdate(channel, config, previousConfig, nextActive);

        handler.validateAndNormalize(op);

        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }

        channel.setConfig(config);

        handler.beforeUpdateSave(op);

        syncIdentityFingerprint(channel);
        TenantChannel savedTenantChannel;
        try {
            savedTenantChannel = saveChannel(channel);
        } catch (RuntimeException ex) {
            handler.onUpdateSaveFailed(op);
            throw ex;
        }
        op.setSavedChannel(savedTenantChannel);

        handler.afterUpdateSaved(op);
        return channelMapper.toChannelResponse(savedTenantChannel);
    }

    public ChannelResponse toggleChannelStatus(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        boolean nowActive = !channel.isActive();
        ChannelLifecycleHandler handler = lifecycleHandlers.forType(channel.getChannelType());
        ChannelOperation op = ChannelOperation.forExisting(channel, nowActive);

        handler.beforeToggleSave(op);

        channel.setActive(nowActive);

        TenantChannel updated = tenantChannelRepository.save(channel);
        op.setSavedChannel(updated);
        handler.afterToggleSaved(op);
        return channelMapper.toChannelResponse(updated);
    }

    public TelegramConnectionResponse reconnectTelegram(String id, String callerTenantId) {
        TenantChannel channel = requireTelegramChannelOwnedBy(id, callerTenantId);
        TelegramConnectionResponse status = telegramService.reconnect(channel);
        tenantChannelRepository.save(channel);
        return status;
    }

    /** Chỉ hỏi trạng thái, không thay đổi gì. */
    public TelegramConnectionResponse getTelegramConnection(String id, String callerTenantId) {
        return telegramService.describeConnection(requireTelegramChannelOwnedBy(id, callerTenantId));
    }

    public FacebookConnectionResponse getFacebookConnection(String id, String callerTenantId) {
        return facebookService.describeConnection(requireFacebookChannelOwnedBy(id, callerTenantId));
    }

    public FacebookConnectionResponse reconnectFacebook(String id, String callerTenantId) {
        TenantChannel channel = requireFacebookChannelOwnedBy(id, callerTenantId);
        facebookService.registerPageSubscription(channel);
        return facebookService.describeConnection(channel);
    }

    public FacebookOAuthStartResponse startFacebookOAuth(FacebookOAuthStartRequest request, String callerTenantId) {
        return facebookService.startOAuth(requireCallerTenant(callerTenantId), request);
    }

    /**
     * Starts OAuth solely to replace Facebook credentials. The existing channel, its ID, inbox,
     * conversation bindings and message history stay untouched.
     */
    public FacebookOAuthStartResponse startFacebookReconnectOAuth(String id, FacebookOAuthStartRequest request,
            String callerTenantId) {
        TenantChannel channel = requireFacebookChannelOwnedBy(id, callerTenantId);
        FacebookOAuthStartRequest reconnectRequest = FacebookOAuthStartRequest.builder()
                .targetInboxId(readString(channel.getConfig(), "targetInboxId"))
                .popupOrigin(request != null ? request.getPopupOrigin() : null)
                .channelId(channel.getId())
                .build();
        return facebookService.startOAuth(requireCallerTenant(callerTenantId), reconnectRequest);
    }

    public FacebookOAuthPageSelectionResponse completeFacebookOAuth(String code, String state) {
        return facebookService.prepareOAuthPageSelection(code, facebookService.verifyOAuthState(state));
    }

    public ChannelResponse connectFacebookSelectedPage(FacebookOAuthConnectRequest request, String callerTenantId) {
        FacebookOAuthPendingSelection pending = facebookService.consumeOAuthPageSelection(request.getSelectionToken(), request.getPageId());
        OAuthState oauthState = pending.getState();
        if (!requireCallerTenant(callerTenantId).equals(oauthState.getTenantId())) throw new IllegalArgumentException("Facebook Page selection belongs to another tenant.");
        FacebookPageAccount page = pending.getPages().stream().filter(p -> request.getPageId().equals(p.getId())).findFirst().orElseThrow();

        Map<String, Object> config = new HashMap<>();
        config.put(FacebookService.CONFIG_PAGE_ACCESS_TOKEN, page.getAccessToken());
        config.put(FacebookService.CONFIG_PAGE_ID, page.getId());
        config.put(FacebookService.CONFIG_APP_SECRET, facebookService.serverAppSecret());
        config.put(FacebookService.CONFIG_VERIFY_TOKEN, "fb_" + UUID.randomUUID().toString().replace("-", ""));
        if (oauthState.getTargetInboxId() != null && !oauthState.getTargetInboxId().isBlank()) {
            config.put("targetInboxId", oauthState.getTargetInboxId());
        }

        CreateChannelRequest createRequest = CreateChannelRequest.builder()
                .tenantId(oauthState.getTenantId())
                .channelType(ChannelType.FB_MESSENGER)
                .displayName(firstNonBlank(page.getName(), "Facebook Page"))
                .targetInboxId(oauthState.getTargetInboxId())
                .config(config)
                .build();
        return createChannel(createRequest, oauthState.getTenantId());
    }

    @Transactional
    public ChannelResponse reconnectFacebookSelectedPage(String channelId, FacebookOAuthConnectRequest request,
            String callerTenantId) {
        TenantChannel channel = requireFacebookChannelOwnedBy(channelId, callerTenantId);
        FacebookOAuthPendingSelection pending = facebookService.consumeOAuthPageSelection(request.getSelectionToken(), request.getPageId());
        OAuthState oauthState = pending.getState();
        if (!requireCallerTenant(callerTenantId).equals(oauthState.getTenantId())
                || !channelId.equals(oauthState.getChannelId())) {
            throw new IllegalArgumentException("Facebook reconnect selection does not belong to this channel.");
        }
        FacebookPageAccount page = pending.getPages().stream()
                .filter(p -> request.getPageId().equals(p.getId()))
                .findFirst().orElseThrow();
        String connectedPageId = readString(channel.getConfig(), FacebookService.CONFIG_PAGE_ID);
        if (!page.getId().equals(connectedPageId)) {
            throw new IllegalArgumentException("Reconnect must use the Page already connected to this channel.");
        }

        Map<String, Object> config = new HashMap<>(channel.getConfig() != null ? channel.getConfig() : Map.of());
        config.put(FacebookService.CONFIG_PAGE_ACCESS_TOKEN, page.getAccessToken());
        config.put(FacebookService.CONFIG_APP_SECRET, facebookService.serverAppSecret());
        channel.setConfig(config);
        TenantChannel saved = tenantChannelRepository.save(channel);
        facebookService.registerPageSubscription(saved);
        log.info("[channel-service] Refreshed Facebook OAuth credentials channelId={} pageId={}", saved.getId(), page.getId());
        return channelMapper.toChannelResponse(saved);
    }

    private TenantChannel requireTelegramChannelOwnedBy(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            throw new IllegalArgumentException("Kênh " + id + " không phải kênh Telegram");
        }
        return channel;
    }

    private TenantChannel requireFacebookChannelOwnedBy(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if (channel.getChannelType() != ChannelType.FB_MESSENGER) {
            throw new IllegalArgumentException("Channel " + id + " is not a Facebook Messenger channel.");
        }
        return channel;
    }

    public InstagramConnectionResponse getInstagramConnection(String id, String callerTenantId) {
        return instagramService.describeConnection(requireInstagramChannelOwnedBy(id, callerTenantId));
    }

    public InstagramConnectionResponse reconnectInstagram(String id, String callerTenantId) {
        TenantChannel channel = requireInstagramChannelOwnedBy(id, callerTenantId);
        boolean subscribed = instagramService.registerAccountSubscription(channel);
        Map<String, Object> config = new HashMap<>(channel.getConfig() != null ? channel.getConfig() : Map.of());
        config.put(InstagramService.CONFIG_WEBHOOK_SUBSCRIBED, subscribed);
        channel.setConfig(config);
        TenantChannel saved = tenantChannelRepository.save(channel);
        return instagramService.describeConnection(saved);
    }

    public InstagramOAuthStartResponse startInstagramOAuth(InstagramOAuthStartRequest request, String callerTenantId) {
        return instagramService.startOAuth(requireCallerTenant(callerTenantId), request);
    }

    public InstagramOAuthStartResponse startInstagramReconnectOAuth(String id, InstagramOAuthStartRequest request,
            String callerTenantId) {
        TenantChannel channel = requireInstagramChannelOwnedBy(id, callerTenantId);
        InstagramOAuthStartRequest reconnectRequest = InstagramOAuthStartRequest.builder()
                .targetInboxId(readString(channel.getConfig(), "targetInboxId"))
                .popupOrigin(request != null ? request.getPopupOrigin() : null)
                .channelId(channel.getId())
                .build();
        return instagramService.startOAuth(requireCallerTenant(callerTenantId), reconnectRequest);
    }

    @Transactional
    public ChannelResponse completeInstagramOAuth(String code, String state) {
        OAuthState oauthState = instagramService.verifyOAuthState(state);
        InstagramService.CompletedOAuthAccount completed = instagramService.exchangeCodeForAccount(code, oauthState);
        InstagramAccountProfile profile = completed.profile();
        String igUserId = profile.effectiveAccountId();
        String displayName = firstNonBlank(
                profile.getUsername() != null ? "@" + profile.getUsername() : profile.getName(),
                "Instagram Account");

        // Reconnect existing channel if channelId was passed in OAuth state
        if (oauthState.getChannelId() != null && !oauthState.getChannelId().isBlank()) {
            TenantChannel existing = requireInstagramChannelOwnedBy(oauthState.getChannelId(), oauthState.getTenantId());
            String connectedIgUserId = readString(existing.getConfig(), InstagramService.CONFIG_IG_USER_ID);
            if (connectedIgUserId != null && !connectedIgUserId.equals(igUserId)) {
                throw new IllegalArgumentException("Reconnect must use the Instagram account already connected to this channel.");
            }
            Map<String, Object> config = new HashMap<>(existing.getConfig() != null ? existing.getConfig() : Map.of());
            config.put(InstagramService.CONFIG_ACCESS_TOKEN, completed.longLivedAccessToken());
            config.put(InstagramService.CONFIG_IG_USER_ID, igUserId);
            if (profile.getId() != null) config.put(InstagramService.CONFIG_IG_APP_SCOPED_ID, profile.getId());
            if (profile.getUsername() != null) config.put(InstagramService.CONFIG_USERNAME, profile.getUsername());
            if (profile.avatarUrl() != null) config.put(InstagramService.CONFIG_PROFILE_PIC, profile.avatarUrl());
            config.put(InstagramService.CONFIG_APP_SECRET, instagramService.serverAppSecret());
            config.put(InstagramService.CONFIG_TOKEN_EXPIRES_AT, completed.tokenExpiresAtEpochSeconds());
            config.put(InstagramService.CONFIG_TOKEN_STATUS, InstagramService.TOKEN_STATUS_ACTIVE);
            existing.setDisplayName(displayName);
            existing.setConfig(config);
            existing.setActive(true);
            TenantChannel saved = tenantChannelRepository.save(existing);
            boolean subscribed = instagramService.registerAccountSubscription(saved);
            config.put(InstagramService.CONFIG_WEBHOOK_SUBSCRIBED, subscribed);
            saved.setConfig(config);
            saved = tenantChannelRepository.save(saved);
            log.info("[channel-service] Reconnected Instagram channelId={} igUserId={} username={}",
                    saved.getId(), igUserId, profile.getUsername());
            return channelMapper.toChannelResponse(saved);
        }

        // Check if this Instagram account is already connected in the same tenant -> update in place
        List<TenantChannel> existingMatches = tenantChannelRepository.findAllInstagramByIgUserId(igUserId);
        if (!existingMatches.isEmpty()) {
            TenantChannel existing = existingMatches.get(0);
            if (!oauthState.getTenantId().equals(existing.getTenantId())) {
                throw new IllegalArgumentException("This Instagram account is already connected to another workspace.");
            }
            Map<String, Object> config = new HashMap<>(existing.getConfig() != null ? existing.getConfig() : Map.of());
            config.put(InstagramService.CONFIG_ACCESS_TOKEN, completed.longLivedAccessToken());
            if (profile.getUsername() != null) config.put(InstagramService.CONFIG_USERNAME, profile.getUsername());
            if (profile.avatarUrl() != null) config.put(InstagramService.CONFIG_PROFILE_PIC, profile.avatarUrl());
            config.put(InstagramService.CONFIG_TOKEN_EXPIRES_AT, completed.tokenExpiresAtEpochSeconds());
            config.put(InstagramService.CONFIG_TOKEN_STATUS, InstagramService.TOKEN_STATUS_ACTIVE);
            existing.setDisplayName(displayName);
            existing.setConfig(config);
            existing.setActive(true);
            TenantChannel saved = tenantChannelRepository.save(existing);
            boolean subscribed = instagramService.registerAccountSubscription(saved);
            config.put(InstagramService.CONFIG_WEBHOOK_SUBSCRIBED, subscribed);
            saved.setConfig(config);
            saved = tenantChannelRepository.save(saved);
            return channelMapper.toChannelResponse(saved);
        }

        Map<String, Object> config = new HashMap<>();
        config.put(InstagramService.CONFIG_ACCESS_TOKEN, completed.longLivedAccessToken());
        config.put(InstagramService.CONFIG_IG_USER_ID, igUserId);
        if (profile.getId() != null) config.put(InstagramService.CONFIG_IG_APP_SCOPED_ID, profile.getId());
        if (profile.getUsername() != null) config.put(InstagramService.CONFIG_USERNAME, profile.getUsername());
        if (profile.avatarUrl() != null) config.put(InstagramService.CONFIG_PROFILE_PIC, profile.avatarUrl());
        config.put(InstagramService.CONFIG_APP_SECRET, instagramService.serverAppSecret());
        config.put(InstagramService.CONFIG_TOKEN_EXPIRES_AT, completed.tokenExpiresAtEpochSeconds());
        config.put(InstagramService.CONFIG_TOKEN_STATUS, InstagramService.TOKEN_STATUS_ACTIVE);
        if (oauthState.getTargetInboxId() != null && !oauthState.getTargetInboxId().isBlank()) {
            config.put("targetInboxId", oauthState.getTargetInboxId());
        }

        CreateChannelRequest createRequest = CreateChannelRequest.builder()
                .tenantId(oauthState.getTenantId())
                .channelType(ChannelType.INSTAGRAM)
                .displayName(displayName)
                .targetInboxId(oauthState.getTargetInboxId())
                .config(config)
                .build();
        return createChannel(createRequest, oauthState.getTenantId());
    }

    private TenantChannel requireInstagramChannelOwnedBy(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if (channel.getChannelType() != ChannelType.INSTAGRAM) {
            throw new IllegalArgumentException("Channel " + id + " is not an Instagram channel.");
        }
        return channel;
    }

    public void deleteChannel(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        ChannelLifecycleHandler handler = lifecycleHandlers.forType(channel.getChannelType());
        ChannelOperation op = ChannelOperation.forExisting(channel, false);

        handler.beforeDeleteSave(op);

        channel.setDeletedAt(LocalDateTime.now());
        channel.setActive(false);
        // Hàng xoá mềm vẫn nằm trong unique index dấu vân tay, nên nếu giữ nguyên thì
        // chính bot đó không nối lại được vào kênh mới cho tới khi purge sau 30 ngày,
        // và job dọn webhook sẽ tưởng token đang được dùng lại nên bỏ qua việc gỡ.
        clearIdentityFingerprint(channel);
        TenantChannel updated = tenantChannelRepository.save(channel);
        op.setSavedChannel(updated);
        handler.afterDeleteSaved(op);

        log.info("[channel-service] Soft deleted channel id={}", id);
    }

    private Map<String, Object> emailInboundConfig(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig() != null
                ? new HashMap<>(channel.getConfig())
                : new HashMap<>();
        config.putAll(channelSettingService.emailInboundSettings(channel.getTenantId()));
        return config;
    }

    public EmailChannelVerificationResponse verifyEmailChannel(String email) {
        String normalizedEmail = normalizeEmail(extractEmailAddress(email));

        return tenantChannelRepository.findAll().stream()
                .filter(c -> c.getChannelType() == ChannelType.EMAIL)
                .filter(c -> c.isActive() && c.getDeletedAt() == null)
                .filter(c -> {
                    if (c.getConfig() == null || normalizedEmail == null) {
                        return false;
                    }

                    String configuredMailbox = normalizeEmail(
                            extractEmailAddress(readString(c.getConfig(), "mailboxEmail"))
                    );
                    if (configuredMailbox == null) {
                        configuredMailbox = normalizeEmail(
                                extractEmailAddress(readString(c.getConfig(), "email"))
                        );
                    }

                    return normalizedEmail.equals(configuredMailbox);
                })
                .findFirst()
                .map(c -> {
                            String targetInboxId = c.getConfig() != null
                                    ? (String) c.getConfig().get("targetInboxId")
                                    : null;


                            return EmailChannelVerificationResponse.builder()
                        .valid(true)
                        .channelId(c.getId())
                        .tenantId(c.getTenantId())
                                    .targetInboxId(targetInboxId)
                        .isActive(c.isActive())
                        .config(emailInboundConfig(c))
                        .build();
                })
                .orElse(EmailChannelVerificationResponse.builder().valid(false).build());
    }

    public EmailChannelStatusResponse getEmailChannelStatus(String tenantId, String email, String targetInboxId) {
        String normalizedEmail = normalizeEmail(extractEmailAddress(email));
        if (tenantId == null || tenantId.isBlank() || normalizedEmail == null || normalizedEmail.isBlank()) {
            return EmailChannelStatusResponse.builder()
                    .tenantId(tenantId)
                    .mailboxEmail(normalizedEmail)
                    .status("MISSING")
                    .canSend(false)
                    .reason("Email channel is missing")
                    .build();
        }

        List<TenantChannel> matchingChannels = tenantChannelRepository.findByTenantId(tenantId).stream()
                .filter(channel -> channel.getChannelType() == ChannelType.EMAIL)
                .filter(channel -> mailboxMatches(channel, normalizedEmail))
                .collect(Collectors.toList());

        if (matchingChannels.isEmpty()) {
            return EmailChannelStatusResponse.builder()
                    .tenantId(tenantId)
                    .mailboxEmail(normalizedEmail)
                    .targetInboxId(targetInboxId)
                    .status("MISSING")
                    .canSend(false)
                    .reason("Email channel is missing")
                    .build();
        }

        List<TenantChannel> scopedChannels = targetInboxId == null || targetInboxId.isBlank()
                ? matchingChannels
                : matchingChannels.stream()
                        .filter(channel -> targetInboxId.equals(readString(
                                channel.getConfig() != null ? channel.getConfig() : Map.of(),
                                "targetInboxId"
                        )))
                        .collect(Collectors.toList());

        if (scopedChannels.isEmpty()) {
            return EmailChannelStatusResponse.builder()
                    .tenantId(tenantId)
                    .mailboxEmail(normalizedEmail)
                    .targetInboxId(targetInboxId)
                    .status("MOVED")
                    .canSend(false)
                    .reason("Email channel no longer belongs to this inbox")
                    .build();
        }

        return scopedChannels.stream()
                .sorted((left, right) -> Integer.compare(channelStatusPriority(left), channelStatusPriority(right)))
                .findFirst()
                .map(channel -> {
                    String status = resolveEmailChannelStatus(channel);
                    boolean canSend = "ACTIVE".equals(status);
                    Map<String, Object> config = channel.getConfig() != null ? channel.getConfig() : Map.of();

                    return EmailChannelStatusResponse.builder()
                            .channelId(channel.getId())
                            .tenantId(channel.getTenantId())
                            .mailboxEmail(normalizedEmail)
                            .targetInboxId(readString(config, "targetInboxId"))
                            .status(status)
                            .canSend(canSend)
                            .reason(canSend ? null : resolveEmailChannelBlockedReason(status))
                            .brandId(channel.getBrandId())
                            .build();
                })
                .orElseThrow();
    }

    private boolean mailboxMatches(TenantChannel channel, String normalizedEmail) {
        if (channel.getConfig() == null || normalizedEmail == null) {
            return false;
        }

        String configuredMailbox = normalizeEmail(
                extractEmailAddress(readString(channel.getConfig(), "mailboxEmail"))
        );
        if (configuredMailbox == null) {
            configuredMailbox = normalizeEmail(
                    extractEmailAddress(readString(channel.getConfig(), "email"))
            );
        }

        return normalizedEmail.equals(configuredMailbox);
    }

    private int channelStatusPriority(TenantChannel channel) {
        if (channel.isActive() && channel.getDeletedAt() == null) {
            return 0;
        }
        if (channel.getDeletedAt() == null) {
            return 1;
        }
        return 2;
    }

    private String resolveEmailChannelStatus(TenantChannel channel) {
        if (channel.getDeletedAt() != null) {
            return "DELETED";
        }
        if (!channel.isActive()) {
            return "PAUSED";
        }
        return "ACTIVE";
    }

    private String resolveEmailChannelBlockedReason(String status) {
        if ("PAUSED".equals(status)) {
            return "Email channel is paused";
        }
        if ("DELETED".equals(status)) {
            return "Email channel was deleted";
        }
        if ("MOVED".equals(status)) {
            return "Email channel no longer belongs to this inbox";
        }
        return "Email channel is missing";
    }

    private String extractEmailAddress(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String trimmed = value.trim();
        int start = trimmed.indexOf('<');
        int end = trimmed.indexOf('>', start + 1);

        if (start >= 0 && end > start) {
            return trimmed.substring(start + 1, end).trim();
        }

        return trimmed.replaceAll("^\\\"|\\\"$", "").trim();
    }


}
