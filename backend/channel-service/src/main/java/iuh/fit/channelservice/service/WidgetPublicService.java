package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.InboxAvailabilityClient;
import iuh.fit.channelservice.dto.response.WidgetAvailability;
import iuh.fit.channelservice.util.FinTicketIngressProof;
import iuh.fit.channelservice.util.GuestContactInfo;
import iuh.fit.channelservice.util.WidgetOriginPolicy;
import iuh.fit.channelservice.util.WidgetVisitorToken;
import iuh.fit.channelservice.util.WidgetVisitorToken.IssuedSession;
import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.KnowledgeClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.dto.response.WidgetMediaResponse;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static java.util.UUID.randomUUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class WidgetPublicService {

        private final TenantChannelRepository tenantChannelRepository;
        private final ContactClient contactClient;
        private final ConversationClient conversationClient;
        private final MessageClient messageClient;
        private final InboundMessageOutboxService inboundMessageOutboxService;
        private final InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
        private final WorkspaceClient workspaceClient;
        private final StorageClient storageClient;
        private final KnowledgeClient knowledgeClient;
        private final TenantStatusGuard tenantStatusGuard;
        private final WidgetOrderIdentity identities;
        private final InboxAvailabilityClient inboxAvailabilityClient;
        private final WidgetAttachmentService attachmentService;

        public WidgetOrderIdentity.Access access(String channel, String origin, String guest, String token,
                        UUID session) {
                return identities.access(activeIdentityTenant(channel, origin), channel, guest, token, session);
        }

        public String socketTicket(String channelId, WidgetOrderIdentity.Access access) {
                var channel = findChannelByIdentifier(channelId);
                return identities.saveGrant("ws", access, channel.getTenantId(), channelId,
                                resolveWidgetConversation(channel, access.chatGuest()), "", "", 30);
        }

        @Value("${fin.ticket.ingress.secret:${FIN_TICKET_INGRESS_SECRET:}}")
        private String finTicketIngressSecret = "";

        @Value("${widget.visitor.token.secret:${WIDGET_VISITOR_TOKEN_SECRET:${FIN_TICKET_INGRESS_SECRET:}}}")
        private String widgetVisitorTokenSecret = "";

        public void setFinTicketIngressSecret(String finTicketIngressSecret) {
                this.finTicketIngressSecret = finTicketIngressSecret;
        }

        public void setWidgetVisitorTokenSecret(String widgetVisitorTokenSecret) {
                this.widgetVisitorTokenSecret = widgetVisitorTokenSecret;
        }

        public WidgetAvailability availability(String tenantId, String channelId) {
                try {
                        return inboxAvailabilityClient.getChannelAvailability(channelId, tenantId);
                } catch (Exception e) {
                        log.warn("Không lấy được giờ làm việc cho widget channelId={}: {}", channelId, e.getMessage());
                        return null;
                }
        }

        public IssuedSession createVisitorSession(String channelId) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);
                return WidgetVisitorToken.issue(widgetVisitorTokenSecret, channel.getId());
        }

        public String activeIdentityTenant(String channelId, String origin) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);
                if (!WidgetOriginPolicy.isAllowed(channel.getConfig(), origin))
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                return channel.getTenantId();
        }

        private TenantChannel findChannelByIdentifier(String identifier) {
                TenantChannel channel = tenantChannelRepository.findById(identifier)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "Kênh kết nối web Widget không tồn tại"));

                if (channel.getChannelType() != iuh.fit.channelservice.model.ChannelType.WEB_WIDGET) {
                        throw new IllegalArgumentException("Kênh kết nối web Widget không tồn tại");
                }
                return channel;
        }

        private void assertChannelAvailable(TenantChannel channel) {
                if (channel.getDeletedAt() != null) {
                        throw new IllegalStateException("Kênh trò chuyện này đã bị xóa.");
                }
                if (!channel.isActive()) {
                        throw new IllegalStateException("Kênh trò chuyện đang tạm ngưng hoạt động.");
                }
                if (!tenantStatusGuard.isTenantActive(channel.getTenantId())) {
                        throw new IllegalStateException("Workspace này hiện không khả dụng.");
                }
        }

        public boolean isOriginAllowed(String channelId, String origin) {
                if (channelId == null || channelId.isBlank()) {
                        return true;
                }
                return tenantChannelRepository.findById(channelId)
                                .map(channel -> WidgetOriginPolicy.isAllowed(channel.getConfig(), origin))
                                .orElse(true);
        }

        public WidgetMessageResponse processWidgetMessage(WidgetMessageRequest request) {
                return processWidgetMessage(request, null);
        }

        public WidgetMessageResponse processWidgetMessage(WidgetMessageRequest request,
                        WidgetOrderIdentity.Access access) {
                TenantChannel channel = findChannelByIdentifier(request.getChannelId());
                assertChannelAvailable(channel);
                Instant acceptedAt = Instant.now();

                String guestName = request.getGuestName() != null && !request.getGuestName().isBlank()
                                ? request.getGuestName()
                                : "Khách vãng lai";

                CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                                .tenantId(channel.getTenantId())
                                .guestId(access == null ? request.getGuestId() : access.chatGuest())
                                .name(guestName)
                                .channelType(channel.getChannelType().name())
                                .build();
                GuestContactInfo contactInfo = GuestContactInfo.parse(request.getGuestEmail());
                contactReq.setEmail(contactInfo.email());
                contactReq.setPhone(contactInfo.phone());
                String contactId = contactClient.getOrCreateGuestContact(contactReq);

                String conversationId = conversationClient.getOrCreateActiveConversation(
                                contactId,
                                channel.getChannelType().name(),
                                channel.getTenantId(),
                                channel.getId());

                String clientMessageId = request.getClientMessageId() != null && !request.getClientMessageId().isBlank()
                                ? request.getClientMessageId()
                                : randomUUID().toString();
                String channelMessageId = "widget:" + channel.getId() + ":" + clientMessageId;
                Map<String, Object> payload = new HashMap<>();
                payload.put("source", "web_widget");
                payload.put("channelId", channel.getId());
                if (WidgetVisitorToken.verify(widgetVisitorTokenSecret, channel.getId(),
                                request.getGuestId(), request.getVisitorToken())) {
                        String proof = FinTicketIngressProof.sign(
                                        finTicketIngressSecret,
                                        channel.getTenantId(),
                                        channel.getId(),
                                        conversationId,
                                        contactId,
                                        channelMessageId,
                                        request.getContent());
                        if (proof != null) {
                                payload.put("finTicketProof", proof);
                                if (access != null && !access.sessionKey().isEmpty()) {
                                        payload.put("orderGrant", identities.saveGrant("order", access,
                                                        channel.getTenantId(), channel.getId(), conversationId,
                                                        contactId, channelMessageId, 180));
                                }
                        }
                }
                List<Map<String, Object>> attachments = visitorAttachments(channel, request, access);
                String messageType = request.getMessageType() != null ? request.getMessageType() : "TEXT";
                if (!attachments.isEmpty() && "TEXT".equals(messageType)) {
                        messageType = "MEDIA";
                }
                SaveMessageRequest msgReq = SaveMessageRequest.builder()
                                .conversationId(conversationId)
                                .tenantId(channel.getTenantId())
                                .senderId(contactId)
                                .senderName(guestName)
                                .senderType("CUSTOMER")
                                .direction("INBOUND")
                                .messageType(messageType)
                                .content(request.getContent())
                                .channelMessageId(channelMessageId)
                                .sentAt(acceptedAt)
                                .payload(payload)
                                .reply(request.getReply())
                                .attachments(attachments.isEmpty() ? null : attachments)
                                .build();
                if (inboundOutboxFeatureFlags.isWidgetEnabled()) {
                        inboundMessageOutboxService.enqueue("WIDGET", channel.getId(), channelMessageId, msgReq);
                } else {
                        messageClient.saveMessage(msgReq);
                }

                return WidgetMessageResponse.builder()
                                .conversationId(conversationId)
                                .messageId(channelMessageId)
                                .clientMessageId(clientMessageId)
                                .status("ACCEPTED")
                                .content(request.getContent())
                                .senderType("CUSTOMER")
                                .sentAt(acceptedAt.toString())
                                .build();
        }

        /**
         * Files on a visitor message. Upload tokens are always honoured; files the browser names itself are
         * accepted only while the legacy public-URL flow is still in use.
         */
        private List<Map<String, Object>> visitorAttachments(TenantChannel channel, WidgetMessageRequest request,
                        WidgetOrderIdentity.Access access) {
                List<Map<String, Object>> result = new java.util.ArrayList<>();
                if (request.getAttachmentTokens() != null && !request.getAttachmentTokens().isEmpty()) {
                        if (access == null) {
                                throw new IllegalArgumentException("Widget attachments require a visitor session");
                        }
                        result.addAll(attachmentService.attachmentsFromTokens(channel, access.chatGuest(),
                                        request.getAttachmentTokens()));
                }
                if (request.getAttachments() != null && !request.getAttachments().isEmpty()
                                && !attachmentService.privateAttachmentsEnabled()) {
                        result.addAll(request.getAttachments());
                }
                return result;
        }

        /** Stores a visitor file through channel-service; the widget cannot PUT to S3 from customer domains. */
        public Map<String, Object> uploadAttachment(String channelId, WidgetOrderIdentity.Access access,
                        String fileName, String contentType, byte[] bytes) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);
                return attachmentService.upload(channel, access.chatGuest(), fileName, contentType, bytes);
        }

        /** Signed links for a message in the visitor's own conversation. */
        public List<Map<String, Object>> attachmentLinks(String channelId, WidgetOrderIdentity.Access access,
                        String messageId) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);
                return attachmentService.links(channel, resolveWidgetConversation(channel, access.chatGuest()),
                                messageId);
        }

        public Map<String, Object> toggleReaction(String messageId, Map<String, Object> body) {
                if (body != null && body.containsKey("userId") && !body.containsKey("user_id")) {
                        body.put("user_id", body.get("userId"));
                }
                return messageClient.toggleReaction(messageId, body);
        }

        public Map<String, Object> getWidgetMessages(String channelId, String guestId, Integer limit, String beforeId) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);

                CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                                .tenantId(channel.getTenantId())
                                .guestId(guestId)
                                .name("Khách vãng lai")
                                .channelType(channel.getChannelType().name())
                                .build();
                String contactId = contactClient.getOrCreateGuestContact(contactReq);
                String conversationId = conversationClient.getOrCreateActiveConversation(
                                contactId,
                                channel.getChannelType().name(),
                                channel.getTenantId(),
                                channelId);

                Map<String, Object> msgRes = messageClient.getConversationMessagesByContact(conversationId, limit,
                                beforeId);
                Map<String, Object> responseMap = new HashMap<>();
                if (msgRes != null) {
                        responseMap.putAll(msgRes);
                }
                responseMap.put("conversationId", conversationId);
                return responseMap;
        }

        public WidgetMediaResponse getKnowledgeMedia(String channelId, String guestId, String messageId,
                        String assetId) {
                TenantChannel channel = findChannelByIdentifier(channelId);
                assertChannelAvailable(channel);
                String conversationId = resolveWidgetConversation(channel, guestId);

                Map<String, Object> message = unwrapData(messageClient.getMessageById(messageId));
                if (!conversationId.equals(stringValue(message.get("conversation_id")))
                                && !conversationId.equals(stringValue(message.get("conversationId")))) {
                        throw new IllegalArgumentException("Media does not belong to this widget conversation");
                }
                if (!containsKnowledgeAsset(message.get("payload"), assetId)) {
                        throw new IllegalArgumentException("Media is not attached to this message");
                }

                ResponseEntity<byte[]> response = knowledgeClient.downloadMedia(channel.getTenantId(), assetId);
                byte[] bytes = response.getBody();
                if (bytes == null || bytes.length == 0) {
                        throw new IllegalArgumentException("Media is no longer available");
                }
                MediaType contentType = response.getHeaders().getContentType();
                return new WidgetMediaResponse(bytes,
                                contentType != null ? contentType.toString()
                                                : MediaType.APPLICATION_OCTET_STREAM_VALUE);
        }

        private String resolveWidgetConversation(TenantChannel channel, String guestId) {
                CreateGuestContactRequest request = CreateGuestContactRequest.builder()
                                .tenantId(channel.getTenantId()).guestId(guestId).name("Khách vãng lai")
                                .channelType(channel.getChannelType().name()).build();
                String contactId = contactClient.getOrCreateGuestContact(request);
                return conversationClient.getOrCreateActiveConversation(contactId, channel.getChannelType().name(),
                                channel.getTenantId(), channel.getId());
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> unwrapData(Map<String, Object> response) {
                if (response == null)
                        return Map.of();
                Object data = response.get("data");
                return data instanceof Map<?, ?> map ? (Map<String, Object>) map : response;
        }

        private static boolean containsKnowledgeAsset(Object rawPayload, String assetId) {
                if (!(rawPayload instanceof Map<?, ?> payload))
                        return false;
                Object rawMedia = payload.get("knowledgeMedia");
                if (!(rawMedia instanceof List<?> media))
                        return false;
                return media.stream().anyMatch(item -> item instanceof Map<?, ?> map
                                && assetId.equals(stringValue(map.get("assetId"))));
        }

        private static String stringValue(Object value) {
                return value == null ? null : String.valueOf(value);
        }

        public Map<String, Object> generateWidgetPresignedUrl(WidgetPresignedUrlRequest req) {
                TenantChannel channel = findChannelByIdentifier(req.getChannelId());
                assertChannelAvailable(channel);
                if (attachmentService.privateAttachmentsEnabled()) {
                        // The legacy flow stores a permanent public URL, which a private bucket cannot serve.
                        throw new IllegalStateException("Use POST /api/v1/public/widget/attachments instead.");
                }

                long maxSizeBytes = 10 * 1024 * 1024L;
                if (req.getFileSize() != null && req.getFileSize() > maxSizeBytes) {
                        throw new IllegalArgumentException("Dung lượng tệp vượt quá giới hạn tối đa (10MB)!");
                }

                String mime = req.getContentType() != null ? req.getContentType().toLowerCase() : "";
                boolean isAllowedMime = mime.startsWith("image/") ||
                                mime.equals("application/pdf") ||
                                mime.contains("officedocument") ||
                                mime.contains("msword") ||
                                mime.contains("excel") ||
                                mime.equals("application/zip") ||
                                mime.equals("text/plain");

                if (!isAllowedMime) {
                        throw new IllegalArgumentException("Loại tệp không được hỗ trợ để tải lên!");
                }

                String cleanFileName = req.getFileName() != null ? req.getFileName().replaceAll("[^a-zA-Z0-9.-]", "_")
                                : "file";
                String safeKey = String.format("widget/%s/%s/%d_%s_%s",
                                channel.getTenantId(),
                                channel.getId(),
                                System.currentTimeMillis(),
                                randomUUID().toString().substring(0, 8),
                                cleanFileName);

                return storageClient.getPresignedUrl(safeKey, req.getContentType());
        }
}
