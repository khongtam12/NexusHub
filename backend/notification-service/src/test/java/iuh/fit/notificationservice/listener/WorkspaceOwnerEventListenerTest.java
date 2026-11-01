package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.WorkspaceOwnerChangedEvent;
import iuh.fit.notificationservice.service.EmailService;
import iuh.fit.notificationservice.service.EmailTemplateType;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WorkspaceOwnerEventListenerTest {

    @Mock
    private EmailService emailService;

    @InjectMocks
    private WorkspaceOwnerEventListener listener;

    private WorkspaceOwnerChangedEvent event(String action) {
        return WorkspaceOwnerChangedEvent.builder()
                .tenantId("tenant-1")
                .workspaceName("Acme")
                .email("owner@example.test")
                .recipientName("Owner")
                .actorName("Alice")
                .targetName("Bob")
                .action(action)
                .build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendsTheOwnerChangedEmail() throws Exception {
        listener.handleOwnerChanged(event("TRANSFERRED"));

        ArgumentCaptor<Map<String, Object>> variables = ArgumentCaptor.forClass(Map.class);
        verify(emailService).sendTemplatedEmail(eq("owner@example.test"), anyString(),
                eq(EmailTemplateType.OWNER_CHANGED), variables.capture());
        assertThat(variables.getValue().get("change")).isEqualTo("đã chuyển quyền owner cho Bob");
    }

    @Test
    void mailFailureDoesNotRequeueTheMessage() throws Exception {
        doThrow(new MessagingException("down")).when(emailService)
                .sendTemplatedEmail(anyString(), anyString(), any(), any());

        assertThatCode(() -> listener.handleOwnerChanged(event("REMOVED"))).doesNotThrowAnyException();
    }

    @Test
    void templateRendersEveryValue() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context();
        context.setVariables(Map.of(
                "name", "Owner",
                "workspaceName", "Acme",
                "actorName", "Alice",
                "change", "đã gỡ quyền owner của Bob"));

        String html = engine.process(EmailTemplateType.OWNER_CHANGED.getTemplatePath(), context);

        assertThat(html).contains("Owner", "Acme", "Alice", "đã gỡ quyền owner của Bob");
    }

    @Test
    void readsTheMessagePublishedByMembershipService() {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader("__TypeId__", "iuh.fit.membershipservice.dto.event.WorkspaceOwnerChangedEvent");
        properties.setInferredArgumentType(WorkspaceOwnerChangedEvent.class);
        Message message = new Message(
                "{\"tenantId\":\"tenant-1\",\"email\":\"owner@example.test\",\"action\":\"PROMOTED\"}"
                        .getBytes(StandardCharsets.UTF_8),
                properties);

        Object converted = new RabbitMQConfig().jsonMessageConverter().fromMessage(message);

        assertThat(converted).isInstanceOfSatisfying(WorkspaceOwnerChangedEvent.class, event ->
                assertThat(event.getAction()).isEqualTo("PROMOTED"));
    }
}
