package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.WorkspaceClient;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
@AllArgsConstructor
public class WidgetPublicService {

        private final TenantChannelRepository tenantChannelRepository;
        private final ContactClient contactClient;
        private final ConversationClient conversationClient;
        private final MessageClient messageClient;
        private final WorkspaceClient workspaceClient;
        private final StorageClient storageClient;

        private TenantChannel findChannelByIdentifier(String identifier) {
                TenantChannel channel = tenantChannelRepository.findById(identifier)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "Kênh kết nối web Widget không tồn tại"));

                // Endpoint widget là public, không cần đăng nhập. Không chặn loại kênh thì
                // bất kỳ ai biết id của một kênh Telegram cũng bơm được tin nhắn giả mạo
                // "từ Telegram" vào inbox của tenant đó.
                if (channel.getChannelType() != iuh.fit.channelservice.model.ChannelType.WEB_WIDGET) {
                        throw new IllegalArgumentException("Kênh kết nối web Widget không tồn tại");
                }
                return channel;
        }

        public WidgetMessageResponse processWidgetMessage(WidgetMessageRequest request) {
                TenantChannel channel = findChannelByIdentifier(request.getChannelId());

                if (!channel.isActive()) {
                        throw new IllegalStateException("Kênh trò chuyện đang tạm ngưng hoạt động.");
                }

                String guestName = request.getGuestName() != null && !request.getGuestName().isBlank()
                                ? request.getGuestName()
                                : "Khách vãng lai";

                CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                                .tenantId(channel.getTenantId())
                                .guestId(request.getGuestId())
                                .name(guestName)
                                .channelType(channel.getChannelType().name())
                                .build();
                String contactId = contactClient.getOrCreateGuestContact(contactReq);
                System.out.println("contactId: " + contactId);

                String conversationId = conversationClient.getOrCreateActiveConversation(
                                contactId,
                                channel.getChannelType().name(),
                                channel.getTenantId(),
                                channel.getId()

                );

                SaveMessageRequest msgReq = SaveMessageRequest.builder()
                                .conversationId(conversationId)
                                .tenantId(channel.getTenantId())
                                .senderId(contactId)
                                .senderName(guestName)
                                .senderType("CUSTOMER")
                                .direction("INBOUND")
                                .messageType(request.getMessageType() != null ? request.getMessageType() : "TEXT")
                                .content(request.getContent())
                                .reply(request.getReply())
                                .attachments(request.getAttachments())
                                .build();
                Map<String, Object> msgRes = messageClient.saveMessage(msgReq);

                return WidgetMessageResponse.builder()
                                .conversationId(conversationId)
                                .messageId(msgRes != null && msgRes.get("id") != null ? msgRes.get("id").toString()
                                                : "msg_" + System.currentTimeMillis())
                                .content(request.getContent())
                                .senderType("CUSTOMER")
                                .sentAt(LocalDateTime.now().toString())
                                .build();
        }

        public void toggleReaction(String messageId, Map<String, Object> body) {
                if (body != null && body.containsKey("userId") && !body.containsKey("user_id")) {
                        body.put("user_id", body.get("userId"));
                }
                messageClient.toggleReaction(messageId, body);
        }

        public Map<String, Object> getWidgetMessages(String channelId, String guestId, Integer limit, String beforeId) {
                TenantChannel channel = findChannelByIdentifier(channelId);

                CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                                .tenantId(channel.getTenantId())
                                .guestId(guestId)
                                .name("Khách vãng lai")
                                .channelType(channel.getChannelType().name())
                                .build();
                String contactId = contactClient.getOrCreateGuestContact(contactReq);
                System.out.println("contactId: " + contactId);
                String conversationId = conversationClient.getOrCreateActiveConversation(
                                contactId,
                                channel.getChannelType().name(),
                                channel.getTenantId(),
                                channelId);
                System.out.println("conversationId: " + conversationId);

                Map<String, Object> msgRes = messageClient.getConversationMessagesByContact(conversationId, limit, beforeId);
                Map<String, Object> responseMap = new HashMap<>();
                if (msgRes != null) {
                        responseMap.putAll(msgRes);
                }
                responseMap.put("conversationId", conversationId);
                return responseMap;
        }

        public Map<String, Object> generateWidgetPresignedUrl(WidgetPresignedUrlRequest req) {
                // 1. Thẩm định Kênh Chat có tồn tại & đang hoạt động hay không
                TenantChannel channel = findChannelByIdentifier(req.getChannelId());
                if (!channel.isActive()) {
                        throw new IllegalStateException("Kênh trò chuyện này đang bị tạm dừng.");
                }

                // 2. Giới hạn dung lượng file <= 10MB (10 * 1024 * 1024 bytes)
                long maxSizeBytes = 10 * 1024 * 1024L;
                if (req.getFileSize() != null && req.getFileSize() > maxSizeBytes) {
                        throw new IllegalArgumentException("Dung lượng tệp vượt quá giới hạn tối đa (10MB)!");
                }

                // 3. Whitelist loại MIME Type an toàn (Hình ảnh, PDF, Office, Zip, Text)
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

                // 4. Khóa vị trí Key trên S3 (Chống ghi đè file khác)
                String cleanFileName = req.getFileName() != null ? req.getFileName().replaceAll("[^a-zA-Z0-9.-]", "_")
                                : "file";
                String safeKey = String.format("widget/%s/%s/%d_%s_%s",
                                channel.getTenantId(),
                                channel.getId(),
                                System.currentTimeMillis(),
                                java.util.UUID.randomUUID().toString().substring(0, 8),
                                cleanFileName);

                // 5. Gọi ủy quyền nội bộ sang Storage Service lấy Presigned URL
                return storageClient.getPresignedUrl(safeKey, req.getContentType());
        }

}
