package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.dto.StorageUploadResult;
import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import jakarta.mail.*;
import jakarta.mail.internet.MimeUtility;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailAttachmentProcessor {
    private final  StorageUploadService storageUploadService;
    public List<EmailAttachmentDto> extractAndUpload(Message message, String tenantId) {
        List<EmailAttachmentDto> result  = new ArrayList<>();
        try{
            Object content =message.getContent();
            if(content instanceof Multipart multipart){
                walkMultipart(multipart, result, tenantId);

            }
         } catch (Exception e) {
        log.error("[IMAP] Failed to extract attachments: {}", e.getMessage(), e);
    }
        return result;
    }
    public void walkMultipart(Multipart multipart, List<EmailAttachmentDto> result, String tenantId)
            throws MessagingException, IOException {
        for (int i=0;i<multipart.getCount();i++){
            BodyPart part=multipart.getBodyPart(i);
            if (part.isMimeType("multipart/*")){
                Object nestedContent =part.getContent();
                if (nestedContent instanceof Multipart nestedMultipart){
                    walkMultipart(nestedMultipart, result, tenantId);

                }
                continue;
            }
            if (!isAttachmentPart(part)){
                continue;
            }

            String rawFileName=safeDecodeFileName(part.getFileName());
            String mimeType=normalizeMimeType(part.getContentType());
            String disposition = part.getDisposition();
            String contentId = normalizeContentId(part.getHeader("Content-ID"));
            boolean inline = Part.INLINE.equalsIgnoreCase(disposition);

            try{
                InputStream inputStream=part.getInputStream();
                byte[] bytes=inputStream.readAllBytes();
                if (bytes.length==0){
                    continue;
                }
                StorageUploadResult uploaded =
                        storageUploadService.uploadInboundAttachment(tenantId, bytes, rawFileName, mimeType);
                result.add(EmailAttachmentDto.builder()
                                .fileName(rawFileName)
                        .mimeType(mimeType)
                                .fileSize(bytes.length)
                                .fileUrl(uploaded.getUrl())
                                .storageKey(uploaded.getId())
                        .contentId(contentId)
                        .disposition(disposition)
                        .inline(inline)
                        .build());
                log.info("[IMAP] Stored attachment: filename={}, key={}", rawFileName, uploaded.getId());

            } catch (Exception e) {
                log.error("[IMAP] Failed to upload attachment {}: {}", rawFileName, e.getMessage(), e);
            }
        }
    }
    private String normalizeContentId(String[] contentIdHeader) {
        if (contentIdHeader == null || contentIdHeader.length == 0 || contentIdHeader[0] == null) {
            return null;
        }
        String contentId = contentIdHeader[0].trim();
        return contentId.replaceAll("^<|>$", "");
    }
    private   boolean isAttachmentPart(BodyPart part) throws MessagingException {
        String disposition =part.getDisposition();
        String fileName=part.getFileName();

        return Part.ATTACHMENT.equalsIgnoreCase(disposition)
                ||(fileName!=null && !fileName.isBlank()
                &&!part.isMimeType("text/plain")
                &&!part.isMimeType("text/html")
        );
    }
    private String safeDecodeFileName(String fileName) {
        if (fileName == null || fileName== null) {
            return "attachment";

        }
        try {
            return MimeUtility.decodeText(fileName).trim();
        } catch (Exception e) {
            return fileName.trim();
        }
    }
    private String normalizeMimeType(String contentType) {
        if(contentType == null || contentType.isBlank()){
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        int semicolonIndex = contentType.indexOf(';');
        return semicolonIndex >=0?contentType.substring(0,semicolonIndex).trim():contentType.trim();
    }

}
