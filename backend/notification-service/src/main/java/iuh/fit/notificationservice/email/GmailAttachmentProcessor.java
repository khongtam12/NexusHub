package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.dto.StorageUploadResult;
import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import iuh.fit.notificationservice.email.dto.GmailAttachmentResponse;
import iuh.fit.notificationservice.email.dto.GmailMessageResponse;
import iuh.fit.notificationservice.service.StorageUploadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class GmailAttachmentProcessor {
    private final StorageUploadService storageUploadService;
    private final GmailApiClient gmailApiClient;

    public List<EmailAttachmentDto> extractAndUpload(String accessToken, GmailMessageResponse message,
                                                     String tenantId) {
        List<EmailAttachmentDto> result = new ArrayList<>();

        if(message ==null || message.getPayload() == null) {
            return result;
        }
        walkPayload(accessToken, tenantId, message.getId(), message.getPayload(), result);
        return result;


    }

    private void walkPayload(
            String accessToken,
            String tenantId,
            String messageId,
            GmailMessageResponse.Payload payload,
            List<EmailAttachmentDto> result
    ) {
        if (payload == null) {
            return;
        }
        processPart(accessToken, tenantId, messageId, payload.getMimeType(), null, payload.getBody(),
                payload.getHeaders(), result);
        if(payload.getParts() != null) {
                for (GmailMessageResponse.Part part : payload.getParts()) {
                    walkPart(accessToken, tenantId, messageId, part, result);
                }
        }
    }
    private void walkPart(
            String accessToken,
            String tenantId,
            String messageId,
            GmailMessageResponse.Part part,
            List<EmailAttachmentDto> result
    ) {
        processPart(
                accessToken,
                tenantId,
                messageId,
                part.getMimeType(),
                part.getFilename(),
                part.getBody(),
                part.getHeaders(),
                result
        );

        if (part.getParts() != null) {
            for (GmailMessageResponse.Part nested : part.getParts()) {
                walkPart(accessToken, tenantId, messageId, nested, result);
            }
        }

    }


    private void processPart(
            String accessToken,
            String tenantId,
            String messageId,
            String mimeType,
            String fileName,
            GmailMessageResponse.Body body,
            List<GmailMessageResponse.Header> headers,
            List<EmailAttachmentDto> result
    ) {
        String normalizeMimeType = normalizeMimeType(mimeType);
        String contentId=getHeader(headers,"Content-ID");
        String disposition=getHeader(headers,"Content-Disposition");
        boolean isTextBody=normalizeMimeType.startsWith("text/plain")||normalizeMimeType.startsWith("text/html");
        boolean hasAttachmentData= body != null &&(isNotBlank(body.getAttachmentId())|| isNotBlank(body.getData()));
        boolean hasFileName=isNotBlank(fileName);
        boolean isInlineImage=isNotBlank(contentId)&&normalizeMimeType.startsWith("image/");
        boolean isAttachment =
                !isTextBody
                        && hasAttachmentData
                        && (hasFileName || isInlineImage
                        || containsIgnoreCase(disposition, "attachment")
                        || containsIgnoreCase(disposition, "inline"));

        if(!isAttachment){
            return;
        }
        try{
            byte[] bytes=downloadBytes(accessToken,messageId,body);
            if(bytes.length==0){
                return;
            }
            String safeFileName=isNotBlank(fileName) ?fileName:buildFallbackFileName(normalizeMimeType);
            boolean inLine=containsIgnoreCase(disposition, "inline")|| isInlineImage;
            StorageUploadResult uploaded = storageUploadService.uploadInboundAttachment(
                    tenantId, bytes, safeFileName, normalizeMimeType);
            result.add(EmailAttachmentDto.builder()
                            .fileName(uploaded.getFileName())
                            .mimeType(normalizeMimeType)
                            .fileSize(bytes.length)
                            .fileUrl(uploaded.getUrl())
                            .disposition(disposition)
                            .storageKey(uploaded.getId())
                            .contentId(normalizeContentId(contentId))
                            .inline(inLine)
                    .build());
            log.info(
                    "[GMAIL] Stored attachment filename={}, size={}, key={}",
                    safeFileName,
                    bytes.length,
                    uploaded.getId());



        } catch (Exception ex) {
            // Không làm mất toàn bộ email nếu chỉ một attachment lỗi.
            log.error(
                    "[GMAIL] Failed to process attachment filename={}: {}",
                    fileName,
                    ex.getMessage(),
                    ex
            );
        }

    }
    private byte[] downloadBytes(
            String accessToken,
            String messageId,
            GmailMessageResponse.Body body
    ) {
        String encodedData;

        if (isNotBlank(body.getAttachmentId())) {
            GmailAttachmentResponse response =
                    gmailApiClient.getAttachment(
                            accessToken,
                            messageId,
                            body.getAttachmentId()
                    );

            encodedData = response != null
                    ? response.getData()
                    : null;
        } else {
            encodedData = body.getData();
        }

        if (!isNotBlank(encodedData)) {
            return new byte[0];
        }

        return Base64.getUrlDecoder().decode(encodedData);
    }
    private String getHeader(
            List<GmailMessageResponse.Header> headers,
            String name
    ) {
        if (headers == null) {
            return null;
        }

        return headers.stream()
                .filter(header ->
                        header != null
                                && name.equalsIgnoreCase(header.getName())
                )
                .map(GmailMessageResponse.Header::getValue)
                .filter(this::isNotBlank)
                .findFirst()
                .orElse(null);
    }
    private String normalizeContentId(String value) {
        if (!isNotBlank(value)) {
            return null;
        }

        return value
                .trim()
                .replaceAll("^<|>$", "");
    }

    private String normalizeMimeType(String value) {
        if (!isNotBlank(value)) {
            return "application/octet-stream";
        }

        int separatorIndex = value.indexOf(';');

        return separatorIndex >= 0
                ? value.substring(0, separatorIndex).trim()
                : value.trim();
    }

    private String buildFallbackFileName(String mimeType) {
        String extension = switch (mimeType.toLowerCase()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "video/mp4" -> ".mp4";
            case "application/pdf" -> ".pdf";
            default -> ".bin";
        };

        return "gmail-attachment" + extension;
    }

    private boolean containsIgnoreCase(String value, String expected) {
        return value != null
                && value.toLowerCase().contains(expected.toLowerCase());
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

}
