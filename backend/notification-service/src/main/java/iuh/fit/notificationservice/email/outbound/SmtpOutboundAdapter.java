package iuh.fit.notificationservice.email.outbound;

import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import iuh.fit.notificationservice.email.dto.OutboundEmailRequest;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.service.EmailSentEventPublisher;
import iuh.fit.notificationservice.service.StorageUploadService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

@Component
@RequiredArgsConstructor
public class SmtpOutboundAdapter implements  EmailOutboundAdapter{
    private final StorageUploadService storageUploadService;
    private final EmailSentEventPublisher emailSentEventPublisher;

    @Override
    public boolean supports(String provider) {
        return "SMTP".equalsIgnoreCase(provider);
    }

    @Override
    public SendEmailResult send(MailboxConnection connection, OutboundEmailRequest request) {

        try {
            JavaMailSenderImpl sender=createSender(connection);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
       helper.setFrom(connection.getMailboxEmail());
       helper.setTo(request.getTo().toArray(String[]::new));
       if(request.getCc()!= null && !request.getCc().isEmpty()){
           helper.setCc(request.getCc().toArray(String[]::new));
       }
       if(request.getBcc()!= null && !request.getBcc().isEmpty()){
           helper.setBcc(request.getBcc().toArray(String[]::new));
       }
       helper.setSubject(request.getSubject());
       boolean html= request.getHtmlBody()!=null;

       helper.setText(html?request.getHtmlBody(): request.getTextBody(),html);
            addAttachments(helper, request.getTenantId(), request.getAttachments());
       if(request.getInReplyTo()!=null && !request.getInReplyTo().isBlank()){
           message.setHeader("In-Reply-To",request.getInReplyTo());

       }
       if(request.getReferences()!=null && !request.getReferences().isEmpty()){
           message.setHeader("References",request.getReferences());
       }
            if (request.isAutoSubmitted()) {
                message.setHeader("Auto-Submitted", "auto-replied");
                message.setHeader("X-Auto-Response-Suppress", "All");
            }

//            message.saveChanges();
//
//            String messageId = message.getMessageID();
     sender.send(message);



       return SendEmailResult.success(
               message.getMessageID()
       );


        } catch (MessagingException e) {
            return SendEmailResult.failed(e.getMessage());
        }
    }
    private JavaMailSenderImpl createSender(MailboxConnection connection){
        JavaMailSenderImpl sender=new JavaMailSenderImpl();
        sender.setHost(connection.getSmtpHost());
        sender.setPort(connection.getSmtpPort());
        sender.setUsername(connection.getSmtpUsername());
        sender.setPassword(connection.getSmtpPassword());
        Properties props =
                sender.getJavaMailProperties();

        props.put("mail.smtp.auth", "true");
        props.put(
                "mail.smtp.ssl.enable",
                String.valueOf(
                        connection.getSmtpSslEnabled()
                )
        );
        props.put(
                "mail.smtp.starttls.enable",
                String.valueOf(
                        connection.getSmtpStartTlsEnabled()
                )
        );
        return sender;
    }

    private void addAttachments(MimeMessageHelper helper, String tenantId, List<EmailAttachmentDto> attachments)
            throws MessagingException {

        if (attachments == null || attachments.isEmpty()) {
            return;
        }

        for (EmailAttachmentDto attachment : attachments) {
            if (attachment == null) {
                continue;
            }

            if (attachment.getStorageKey() == null
                    || attachment.getStorageKey().isBlank()) {
                throw new IllegalArgumentException(
                        "Attachment storageKey is missing"
                );
            }

            byte[] content = storageUploadService.downloadAttachment(tenantId, attachment.getStorageKey());

            String fileName =
                    attachment.getFileName() == null
                            || attachment.getFileName().isBlank()
                            ? "attachment"
                            : attachment.getFileName();

            String mimeType =
                    attachment.getMimeType() == null
                            || attachment.getMimeType().isBlank()
                            ? "application/octet-stream"
                            : attachment.getMimeType();

            ByteArrayResource resource =
                    new ByteArrayResource(content);

            if (attachment.isInline()
                    && attachment.getContentId() != null
                    && !attachment.getContentId().isBlank()) {

                helper.addInline(
                        attachment.getContentId(),
                        resource,
                        mimeType
                );
            } else {
                helper.addAttachment(
                        fileName,
                        resource,
                        mimeType
                );
            }
        }
    }

}
