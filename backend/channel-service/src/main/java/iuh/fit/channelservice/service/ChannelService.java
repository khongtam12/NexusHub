package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMapper channelMapper;
    private final WorkspaceClient workspaceClient;
    private final ConversationClient conversationClient;

    @Transactional
    public ChannelResponse createChannel(CreateChannelRequest request) {
        Map<String, Object> config = request.getConfig() != null ? new HashMap<>(request.getConfig()) : new HashMap<>();
        if (request.getDomain() != null) config.put("domain", request.getDomain());
        if (request.getTargetInboxId() != null) config.put("targetInboxId", request.getTargetInboxId());
        if (request.getChannelType() == ChannelType.EMAIL) {
            validateEmailConfig(config);
            config.putIfAbsent("mailboxEmail", config.get("email"));
            config.putIfAbsent("replyTo", config.get("email"));
        }
        TenantChannel tenantChannel = TenantChannel.builder()
                .tenantId(request.getTenantId())
                .channelType(request.getChannelType())
                .displayName(request.getDisplayName())
                .config(config)
                .isActive(true)
                .build();

        TenantChannel savedTenantChannel = tenantChannelRepository.save(tenantChannel);
        String channelId = savedTenantChannel.getId();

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

            return channelMapper.toChannelResponse(savedTenantChannel);

        } catch (Exception ex) {
            log.error("❌ Saga Transaction Failed at Step 2/3! Initiating Rollback for channelId={}", channelId, ex);

            // 🛡️ COMPENSATING ACTION (C1): Hoàn tác xóa Kênh vừa tạo dở khỏi DB 1
            try {
                tenantChannelRepository.deleteById(channelId);
                log.info("✅ Successfully executed Compensating Action C1: Deleted channelId={}", channelId);
            } catch (Exception undoEx) {
                log.error("Critical Failure executing Compensating Action C1 for channelId={}", channelId, undoEx);
            }

            throw new RuntimeException("Tạo kênh thất bại: " + ex.getMessage());
        }
    }
    private void validateEmailConfig(Map<String, Object> config) {
        if(config==null) {
            throw new IllegalArgumentException("Email config is required");
            }
            String email=asString(config.get("email"));
            String mailProvider=asString(config.get("mailProvider"));
            String targetInboxId=asString(config.get("targetInboxId"));
            if(email ==null || email.isBlank()){
                throw new IllegalArgumentException("Email config is required");

            }
            if (mailProvider == null || mailProvider.isBlank()) {
                throw new IllegalArgumentException("Mail Provider config is required");
            }
            if (targetInboxId == null || targetInboxId.isBlank()) {
                throw new IllegalArgumentException("TargetInboxId config is required");
            }
            if ("SMTP".equalsIgnoreCase(mailProvider)) {
                String smtpHost = asString(config.get("smtpHost"));
                Integer smtpPort = asInteger(config.get("smtpPort"));
                String smtpUsername = asString(config.get("smtpUsername"));
                String smtpPassword = asString(config.get("smtpPassword"));
                if (smtpHost == null || smtpHost.isBlank()) {
                    throw new IllegalArgumentException("config.smtpHost is required for SMTP");
                }
                if (smtpPort == null) {
                    throw new IllegalArgumentException("config.smtpPort is required for SMTP");
                }
                if (smtpUsername == null || smtpUsername.isBlank()) {
                    throw new IllegalArgumentException("config.smtpUsername is required for SMTP");
                }
                if (smtpPassword == null || smtpPassword.isBlank()) {
                    throw new IllegalArgumentException("config.smtpPassword is required for SMTP");
                }
            }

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
    public List<ChannelResponse> getChannelsByTennant(String tennantId){
        return tenantChannelRepository.findByTenantId(tennantId)
                .stream()
                .map(channel->channelMapper.toChannelResponse(channel))
                .collect(Collectors.toList());

    }
    public List<ChannelResponse> getActiveEmailChannelsByTenant(String tenantId) {
        return tenantChannelRepository
                .findByTenantIdAndChannelTypeAndIsActiveTrueAndDeletedAtIsNull(tenantId, ChannelType.EMAIL)
                .stream()
                .map(channelMapper::toChannelResponse)
                .collect(Collectors.toList());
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

                    return tenantChannelRepository.findByTenantId(tenantId)
                            .stream()
                            .findFirst()
                            .map(channelMapper::toChannelResponse)
                            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID hoặc AppID: " + identifier));
                });
    }
    @Transactional
    public ChannelResponse updateChannel(String id, UpdateChannelRequest request){
        TenantChannel channel=tenantChannelRepository.findById(id)
                .orElseThrow(()-> new IllegalArgumentException("Không tìm thấy kênh với ID:"+id));
        if(request.getDisplayName() != null){
            channel.setDisplayName(request.getDisplayName());
        }

        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : new HashMap<>();
        if(request.getConfig() != null){
            config.putAll(request.getConfig());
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

        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }
        TenantChannel savedTenantChannel=tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(savedTenantChannel);
    }
    @Transactional
    public ChannelResponse toggleChannelStatus(String id) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID: " + id));
        channel.setActive(!channel.isActive());
        TenantChannel updated = tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(updated);
    }
    @Transactional
    public void deleteChannel(String id) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Channel not found"));
        channel.setDeletedAt(LocalDateTime.now());
        channel.setActive(false);
        tenantChannelRepository.save(channel);

        log.info("[channel-service] Soft deleted channel id={}", id);
    }


    public EmailChannelVerificationResponse verifyEmailChannel(String email) {
        return tenantChannelRepository.findAll().stream()
                .filter(c -> c.getChannelType() == ChannelType.EMAIL)
                .filter(c -> c.isActive() && c.getDeletedAt() == null)
                .filter(c -> c.getConfig() != null && email.equalsIgnoreCase((String) c.getConfig().get("email")))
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


}
