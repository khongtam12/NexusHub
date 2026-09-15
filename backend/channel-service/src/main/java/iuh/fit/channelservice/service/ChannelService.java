package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.model.TelegramWebhookCleanupTask;
import iuh.fit.channelservice.repository.TelegramWebhookCleanupTaskRepository;
import iuh.fit.channelservice.util.SecretCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {

    static final String BOT_TOKEN_FINGERPRINT_INDEX = "ux_tenant_channels_bot_token_fingerprint";
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMapper channelMapper;
    private final WorkspaceClient workspaceClient;
    private final ConversationClient conversationClient;
    private final TelegramService telegramService;
    private final SecretCipher secretCipher;
    private final TelegramWebhookCleanupTaskRepository cleanupTaskRepository;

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

    private void assertBotTokenNotUsedElsewhere(String botToken, String currentChannelId) {
        String fingerprint = secretCipher.fingerprint(botToken);
        if (fingerprint == null) {
            return;
        }
        tenantChannelRepository.findFirstByBotTokenFingerprint(fingerprint)
                .filter(other -> currentChannelId == null || !currentChannelId.equals(other.getId()))
                .ifPresent(other -> {
                    log.warn("Từ chối dùng lại bot token: token này đã gắn cho channelId={} của tenant {}",
                            other.getId(), other.getTenantId());
                    throw duplicateBotTokenException();
                });
    }

    private void enqueueWebhookCleanup(String channelId, String botToken, String botUsername) {
        if (botToken == null || botToken.isBlank()) {
            log.error("CHƯA gỡ được webhook của bot từng gắn với channelId={} và cũng không "
                    + "còn token để thử lại. Cần gỡ thủ công bằng BotFather.", channelId);
            return;
        }
        try {
            cleanupTaskRepository.save(TelegramWebhookCleanupTask.builder()
                    .previousChannelId(channelId)
                    .botToken(botToken)
                    .botUsername(botUsername)
                    .createdAt(Instant.now())
                    .attempts(1)
                    .lastError("Gỡ webhook thất bại")
                    .resolved(false)
                    .build());
            log.warn("Chưa gỡ được webhook của bot @{} (từng gắn với channelId={}). "
                    + "Đã ghi vào danh sách cần gỡ, job định kỳ sẽ thử lại.", botUsername, channelId);
        } catch (Exception ex) {
            log.error("CHƯA gỡ được webhook của bot @{} (từng gắn với channelId={}) và cũng không "
                    + "ghi được việc cần gỡ: {}. Cần gỡ thủ công bằng BotFather.",
                    botUsername, channelId, ex.getMessage());
        }
    }

    private void retireBotWebhook(String channelId, String botToken, String botUsername) {
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        if (!telegramService.unregisterWebhookByToken(botToken, channelId)) {
            enqueueWebhookCleanup(channelId, botToken, botUsername);
        }
    }

    private IllegalArgumentException duplicateBotTokenException() {
        return new IllegalArgumentException(
                "Bot token này đã được kết nối ở một kênh khác. "
                        + "Mỗi bot Telegram chỉ dùng được cho một kênh, "
                        + "vì Telegram chỉ giữ một webhook cho mỗi bot.");
    }

    private TenantChannel saveChannel(TenantChannel channel) {
        try {
            return tenantChannelRepository.save(channel);
        } catch (DataIntegrityViolationException ex) {
            if (isBotTokenFingerprintViolation(ex)) {
                log.warn("Hai request cùng đăng ký một bot token, unique index đã chặn: channelId={}",
                        channel.getId());
                throw duplicateBotTokenException();
            }
            throw ex;
        }
    }

    private boolean isBotTokenFingerprintViolation(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause().getMessage();
        return message != null && message.contains(BOT_TOKEN_FINGERPRINT_INDEX);
    }

    private void syncBotTokenFingerprint(TenantChannel channel, Map<String, Object> config) {
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            channel.setBotTokenFingerprint(null);
            return;
        }
        channel.setBotTokenFingerprint(
                secretCipher.fingerprint(configString(config, TelegramService.CONFIG_BOT_TOKEN)));
    }

    private String requireCallerTenant(String callerTenantId) {
        if (callerTenantId == null || callerTenantId.isBlank()) {
            throw new IllegalArgumentException("Thiếu X-Tenant-Id, không xác định được workspace của người gọi");
        }
        return callerTenantId;
    }

    public ChannelResponse createChannel(CreateChannelRequest request, String callerTenantId) {
        request.setTenantId(requireCallerTenant(callerTenantId));

        Map<String, Object> config = request.getConfig() != null ? new HashMap<>(request.getConfig()) : new HashMap<>();
        if (request.getDomain() != null) config.put("domain", request.getDomain());
        if (request.getTargetInboxId() != null) config.put("targetInboxId", request.getTargetInboxId());

        if (request.getChannelType() == ChannelType.TELEGRAM) {
            assertBotTokenNotUsedElsewhere(configString(config, TelegramService.CONFIG_BOT_TOKEN), null);
        }

        TenantChannel tenantChannel = TenantChannel.builder()
                .tenantId(request.getTenantId())
                .channelType(request.getChannelType())
                .displayName(request.getDisplayName())
                .config(config)
                .isActive(true)
                .build();

        syncBotTokenFingerprint(tenantChannel, config);
        TenantChannel savedTenantChannel = saveChannel(tenantChannel);
        String channelId = savedTenantChannel.getId();

        boolean webhookRegistered = false;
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

            // STEP 4 (T4): Kênh Telegram cần đăng ký webhook với Bot API. Token sai thì
            // bước này ném lỗi và saga rollback, tránh để lại kênh chết trong DB.
            if (savedTenantChannel.getChannelType() == ChannelType.TELEGRAM) {
                log.info("Saga Step 4: Registering Telegram webhook for channelId={}", channelId);
                telegramService.registerWebhook(savedTenantChannel);
                webhookRegistered = true;
                savedTenantChannel = saveChannel(savedTenantChannel);
            }

            return channelMapper.toChannelResponse(savedTenantChannel);

        } catch (Exception ex) {
            log.error("❌ Saga Transaction Failed at Step 2/3! Initiating Rollback for channelId={}", channelId, ex);

            if (webhookRegistered) {
                telegramService.unregisterWebhook(savedTenantChannel);
            }

            // 🛡️ COMPENSATING ACTION (C1): Hoàn tác xóa Kênh vừa tạo dở khỏi DB 1
            try {
                tenantChannelRepository.deleteById(channelId);
                log.info("✅ Successfully executed Compensating Action C1: Deleted channelId={}", channelId);
            } catch (Exception undoEx) {
                log.error("Critical Failure executing Compensating Action C1 for channelId={}", channelId, undoEx);
            }

            throw ex;
        }
    }
    public List<ChannelResponse> getChannelsByTennant(String callerTenantId){
        return tenantChannelRepository.findByTenantId(requireCallerTenant(callerTenantId))
                .stream()
                .map(channel->channelMapper.toChannelResponse(channel))
                .collect(Collectors.toList());

    }

    public ChannelResponse getChannelByIdForTenant(String id, String callerTenantId) {
        return channelMapper.toChannelResponse(requireOwnedChannel(id, callerTenantId));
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
    public ChannelResponse updateChannel(String id, UpdateChannelRequest request, String callerTenantId){
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if(request.getDisplayName() != null){
            channel.setDisplayName(request.getDisplayName());
        }

        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : new HashMap<>();
        String previousBotToken = configString(config, TelegramService.CONFIG_BOT_TOKEN);
        if(request.getConfig() != null){
            Map<String, Object> incoming = new HashMap<>(request.getConfig());

            incoming.keySet().removeAll(TelegramService.SYSTEM_ONLY_CONFIG_KEYS);

            for (String secretKey : TelegramService.SECRET_CONFIG_KEYS) {
                Object incomingSecret = incoming.get(secretKey);
                if (incomingSecret != null && String.valueOf(incomingSecret).contains(ChannelMapper.MASK)) {
                    incoming.remove(secretKey);
                }
            }

            config.putAll(incoming);
        }

        if (request.getDomain() != null) {
            config.put("domain", request.getDomain());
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

        channel.setConfig(config);

        boolean wasActive = channel.isActive();
        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }

        boolean botChanged = false;
        String previousBotUsername = configString(config, TelegramService.CONFIG_BOT_USERNAME);
        if (channel.getChannelType() == ChannelType.TELEGRAM) {
            String newBotToken = configString(config, TelegramService.CONFIG_BOT_TOKEN);
            if (newBotToken != null && !newBotToken.isBlank() && !newBotToken.equals(previousBotToken)) {
                assertBotTokenNotUsedElsewhere(newBotToken, channel.getId());
                config.remove(TelegramService.CONFIG_WEBHOOK_SECRET);
                botChanged = true;
            }
        }

        boolean activeChanged = wasActive != channel.isActive();
        boolean webhookRegistered = false;
        if (channel.getChannelType() == ChannelType.TELEGRAM
                && (botChanged || (activeChanged && telegramService.isConfigured(channel)))) {
            if (channel.isActive()) {
                telegramService.registerWebhook(channel);
                webhookRegistered = true;
            } else if (!botChanged) {
                telegramService.unregisterWebhook(channel);
            }
        }

        syncBotTokenFingerprint(channel, channel.getConfig());
        TenantChannel savedTenantChannel;
        try {
            savedTenantChannel = saveChannel(channel);
        } catch (RuntimeException ex) {
            if (webhookRegistered) {
                telegramService.unregisterWebhook(channel);
            }
            throw ex;
        }

        if (botChanged) {
            retireBotWebhook(channel.getId(), previousBotToken, previousBotUsername);
        }
        return channelMapper.toChannelResponse(savedTenantChannel);
    }

    private String configString(Map<String, Object> config, String key) {
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value) : null;
    }
    public ChannelResponse toggleChannelStatus(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        boolean nowActive = !channel.isActive();
        channel.setActive(nowActive);

        // Tắt kênh mà vẫn để webhook thì Telegram cứ gửi tin về rồi bị từ chối: tin
        // nhắn của khách mất lặng lẽ, log thì đầy lỗi. Tắt là gỡ hẳn webhook, bật lại
        // thì đăng ký lại.
        if (channel.getChannelType() == ChannelType.TELEGRAM && telegramService.isConfigured(channel)) {
            if (nowActive) {
                telegramService.registerWebhook(channel);
            } else {
                telegramService.unregisterWebhook(channel);
            }
        }

        TenantChannel updated = tenantChannelRepository.save(channel);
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

    private TenantChannel requireTelegramChannelOwnedBy(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            throw new IllegalArgumentException("Kênh " + id + " không phải kênh Telegram");
        }
        return channel;
    }

    public void deleteChannel(String id, String callerTenantId) {
        TenantChannel channel = requireOwnedChannel(id, callerTenantId);

        // Gỡ webhook trước khi xoá, nếu không Telegram vẫn đẩy tin về một channelId
        // đã biến mất.
        if (channel.getChannelType() == ChannelType.TELEGRAM) {
            if (!telegramService.unregisterWebhook(channel)) {
                enqueueWebhookCleanup(channel.getId(), telegramService.botTokenOf(channel),
                        configString(channel.getConfig(), TelegramService.CONFIG_BOT_USERNAME));
            }
        }

        tenantChannelRepository.delete(channel);
    }

}
