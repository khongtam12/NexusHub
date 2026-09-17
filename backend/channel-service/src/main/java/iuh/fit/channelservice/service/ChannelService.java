package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.event.EmailChannelLifecycleEvent;
import iuh.fit.channelservice.exception.EmailChannelConflictException;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.EmailChannelResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.response.TeamInboxResponse;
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
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;
import iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig;
@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {

    static final String BOT_TOKEN_FINGERPRINT_INDEX = "ux_tenant_channels_bot_token_fingerprint";
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMapper channelMapper;
    private final WorkspaceClient workspaceClient;
    private final ConversationClient conversationClient;
    private final RabbitTemplate rabbitTemplate;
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

        if (request.getChannelType() == ChannelType.EMAIL) {
            validateEmailConfig(config);
            config.putIfAbsent("mailboxEmail", config.get("email"));
            config.putIfAbsent("replyTo", config.get("email"));
            normalizeEmailConfig(config);
            assertMailboxNotUsedByAnotherChannel(config, null);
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

            publishEmailChannelLifecycleEvent(
                    savedTenantChannel,
                    "EMAIL_CHANNEL_CREATED",
                    EmailChannelLifecycleRabbitConfig.CREATED_ROUTING_KEY
            );
            return channelMapper.toChannelResponse(savedTenantChannel);

        } catch (Exception ex) {
            log.error("❌ Saga Transaction Failed at Step 2/3! Initiating Rollback for channelId={}", channelId, ex);

            if (webhookRegistered) {
                telegramService.unregisterWebhook(savedTenantChannel);
            }

            try {
                tenantChannelRepository.deleteById(channelId);
                log.info("✅ Successfully executed Compensating Action C1: Deleted channelId={}", channelId);


            } catch (Exception undoEx) {
                log.error("Critical Failure executing Compensating Action C1 for channelId={}", channelId, undoEx);
            }

            throw ex;
        }
    }
    private void publishEmailChannelLifecycleEvent(
            TenantChannel channel,
            String eventType,
            String routingKey
    ) {
        if (channel == null || channel.getChannelType() != ChannelType.EMAIL) {
            return;
        }

        EmailChannelLifecycleEvent event = EmailChannelLifecycleEvent.builder()
                .eventType(eventType)
                .tenantId(channel.getTenantId())
                .channelId(channel.getId())
                .provider(readString(channel.getConfig(), "mailProvider"))
                .mailboxEmail(readString(channel.getConfig(), "mailboxEmail"))
                .active(channel.isActive())
                .build();

        if (event.getProvider() == null || event.getProvider().isBlank()
                || event.getMailboxEmail() == null || event.getMailboxEmail().isBlank()) {
            log.warn("[EMAIL_CHANNEL] Skip lifecycle event because provider/mailboxEmail is missing channelId={} eventType={}",
                    channel.getId(),
                    eventType);
            return;
        }

        try {
            rabbitTemplate.convertAndSend(
                    EmailChannelLifecycleRabbitConfig.EXCHANGE,
                    routingKey,
                    event
            );

            log.info("[EMAIL_CHANNEL] Published lifecycle event type={} channelId={} tenantId={} provider={} mailboxEmail={} active={}",
                    event.getEventType(),
                    event.getChannelId(),
                    event.getTenantId(),
                    event.getProvider(),
                    event.getMailboxEmail(),
                    event.getActive());
        } catch (AmqpException ex) {
            // Do not delete a valid channel because RabbitMQ is temporarily unavailable.
            // A transactional outbox/retry worker should be added for guaranteed delivery.
            log.error("[EMAIL_CHANNEL] Could not publish lifecycle event channelId={} eventType={}",
                    channel.getId(),
                    eventType,
                    ex);
        }
    }
    private String readString(Map<String, Object> config, String key) {
        if (config == null || config.get(key) == null) {
            return null;
        }
        return String.valueOf(config.get(key));
    }

    private void normalizeEmailConfig(Map<String, Object> config) {
        String email = normalizeEmail(readString(config, "email"));
        String mailboxEmail = normalizeEmail(readString(config, "mailboxEmail"));
        String replyTo = normalizeEmail(readString(config, "replyTo"));

        if (email != null) {
            config.put("email", email);
        }
        if (mailboxEmail == null && email != null) {
            mailboxEmail = email;
        }
        if (mailboxEmail != null) {
            config.put("mailboxEmail", mailboxEmail);
        }
        if (replyTo == null && email != null) {
            replyTo = email;
        }
        if (replyTo != null) {
            config.put("replyTo", replyTo);
        }
    }

    private void assertMailboxNotUsedByAnotherActiveChannel(Map<String, Object> config, String excludeChannelId) {
        String mailboxEmail = resolveMailboxEmail(config);

        boolean alreadyActive = tenantChannelRepository.existsActiveEmailChannelByMailboxEmail(
                mailboxEmail,
                excludeChannelId
        );

        if (alreadyActive) {
            throw new EmailChannelConflictException(
                    "Mailbox email is already used by another active email channel"
            );
        }
    }

    private void assertMailboxNotUsedByAnotherChannel(Map<String, Object> config, String excludeChannelId) {
        String mailboxEmail = resolveMailboxEmail(config);

        boolean alreadyUsed = tenantChannelRepository.existsEmailChannelByMailboxEmail(
                mailboxEmail,
                excludeChannelId
        );

        if (alreadyUsed) {
            throw new EmailChannelConflictException(
                    "Mailbox email is already used by another email channel"
            );
        }
    }

    private String resolveMailboxEmail(Map<String, Object> config) {
        String mailboxEmail = normalizeEmail(readString(config, "mailboxEmail"));
        if (mailboxEmail == null || mailboxEmail.isBlank()) {
            mailboxEmail = normalizeEmail(readString(config, "email"));
        }

        if (mailboxEmail == null || mailboxEmail.isBlank()) {
            throw new IllegalArgumentException("Mailbox email is required");
        }

        return mailboxEmail;
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase();
    }

    private void validateEmailConfig(Map<String, Object> config) {
        if (config == null) {
            throw new IllegalArgumentException("Email config is required");
        }

        String email = normalizeEmail(asString(config.get("email")));
        String mailProvider = asString(config.get("mailProvider"));
        String targetInboxId = asString(config.get("targetInboxId"));
        String connectionStatus = asString(config.get("connectionStatus"));

        if (email == null || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("A valid mailbox email is required");
        }
        if (mailProvider == null || mailProvider.isBlank()) {
            throw new IllegalArgumentException("Mail provider is required");
        }
        if (!("GMAIL".equalsIgnoreCase(mailProvider)
                || "MICROSOFT_GRAPH".equalsIgnoreCase(mailProvider)
                || "IMAP".equalsIgnoreCase(mailProvider))) {
            throw new IllegalArgumentException("Supported providers are GMAIL, MICROSOFT_GRAPH, and IMAP");
        }
        if (targetInboxId == null || targetInboxId.isBlank()) {
            throw new IllegalArgumentException("A Team Inbox is required for an email channel");
        }
        if (!"CONNECTED".equalsIgnoreCase(connectionStatus)) {
            throw new IllegalArgumentException("Mailbox must be connected before creating an email channel");
        }

        if ("IMAP".equalsIgnoreCase(mailProvider)) {
            String imapHost = asString(config.get("imapHost"));
            Integer imapPort = asInteger(config.get("imapPort"));
            String imapFolder = asString(config.get("imapFolder"));
            if (imapHost == null || imapHost.isBlank()) {
                throw new IllegalArgumentException("IMAP host is required");
            }
            if (imapPort == null || imapPort < 1 || imapPort > 65535) {
                throw new IllegalArgumentException("IMAP port must be between 1 and 65535");
            }
            if (imapFolder == null || imapFolder.isBlank()) {
                throw new IllegalArgumentException("IMAP folder is required");
            }
        }

        config.put("email", email);
    }

    private String asString(Object value){
        return value== null? null:String.valueOf(value);
    }
    private Integer asInteger(Object value){
        if(value==null) {
            return null;
        }
        if(value instanceof Number number) {
            return number.intValue();
        }
        try{
            return Integer.parseInt(String.valueOf(value));
        }catch (Exception e){
            return null;
        }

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

        boolean previousActive = channel.isActive();
        boolean nextActive = request.getIsActive() != null ? request.getIsActive() : previousActive;

        if (channel.getChannelType() == ChannelType.EMAIL) {
            config.putIfAbsent("mailboxEmail", config.get("email"));
            config.putIfAbsent("replyTo", config.get("email"));
            validateEmailConfig(config);
            normalizeEmailConfig(config);

            if (nextActive) {
                assertMailboxNotUsedByAnotherActiveChannel(config, channel.getId());
            }
        }

        boolean wasActive = channel.isActive();
        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }

        channel.setConfig(config);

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

        if (activeChanged) {
            publishEmailChannelLifecycleEvent(
                    savedTenantChannel,
                    "EMAIL_CHANNEL_STATUS_CHANGED",
                    EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY
            );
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

        if (nowActive && channel.getChannelType() == ChannelType.EMAIL) {
            assertMailboxNotUsedByAnotherActiveChannel(channel.getConfig(), channel.getId());
        }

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
        publishEmailChannelLifecycleEvent(
                updated,
                "EMAIL_CHANNEL_STATUS_CHANGED",
                EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY
        );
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

        // Kênh chỉ bị xoá mềm, nhưng webhook phải gỡ ngay: để nguyên thì Telegram vẫn
        // đẩy tin về một kênh đã ngừng phục vụ trong suốt 30 ngày chờ purge.
        if (channel.getChannelType() == ChannelType.TELEGRAM) {
            if (!telegramService.unregisterWebhook(channel)) {
                enqueueWebhookCleanup(channel.getId(), telegramService.botTokenOf(channel),
                        configString(channel.getConfig(), TelegramService.CONFIG_BOT_USERNAME));
            }
        }

        channel.setDeletedAt(LocalDateTime.now());
        channel.setActive(false);
        // Hàng xoá mềm vẫn nằm trong unique index dấu vân tay, nên nếu giữ nguyên thì
        // chính bot đó không nối lại được vào kênh mới cho tới khi purge sau 30 ngày,
        // và job dọn webhook sẽ tưởng token đang được dùng lại nên bỏ qua việc gỡ.
        channel.setBotTokenFingerprint(null);
        TenantChannel updated = tenantChannelRepository.save(channel);
        publishEmailChannelLifecycleEvent(
                updated,
                "EMAIL_CHANNEL_STATUS_CHANGED",
                EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY
        );

        log.info("[channel-service] Soft deleted channel id={}", id);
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
                        .config(c.getConfig())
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
