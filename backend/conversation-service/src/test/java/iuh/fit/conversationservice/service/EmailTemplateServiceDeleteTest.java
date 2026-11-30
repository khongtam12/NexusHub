package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.EmailTemplateMapper;
import iuh.fit.conversationservice.model.EmailTemplate;
import iuh.fit.conversationservice.repository.EmailAutoReplyLogRepository;
import iuh.fit.conversationservice.repository.EmailAutoReplyRuleRepository;
import iuh.fit.conversationservice.repository.EmailTemplateRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailTemplateServiceDeleteTest {

    private final EmailTemplateRepository repository = mock(EmailTemplateRepository.class);
    private final EmailAutoReplyRuleRepository ruleRepository = mock(EmailAutoReplyRuleRepository.class);
    private final EmailAutoReplyLogRepository logRepository = mock(EmailAutoReplyLogRepository.class);
    private final EmailTemplateService service = new EmailTemplateService(
            repository,
            mock(EmailTemplateRenderer.class),
            mock(EmailTemplateMapper.class),
            ruleRepository,
            logRepository,
            new EmailAttachmentKeyPolicy(true));

    private EmailTemplate template(String tenantId) {
        EmailTemplate template = new EmailTemplate();
        template.setId("tpl-1");
        template.setTenantId(tenantId);
        return template;
    }

    @Test
    void deletesUnusedTemplateAndDetachesLogs() {
        EmailTemplate template = template("tenant-a");
        when(repository.findById("tpl-1")).thenReturn(Optional.of(template));
        when(ruleRepository.countByTemplate_Id("tpl-1")).thenReturn(0L);

        service.delete("tpl-1", "tenant-a");

        verify(logRepository).detachTemplate("tpl-1");
        verify(repository).delete(template);
    }

    @Test
    void rejectsTemplateFromAnotherTenant() {
        when(repository.findById("tpl-1")).thenReturn(Optional.of(template("tenant-b")));

        assertThatThrownBy(() -> service.delete("tpl-1", "tenant-a"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_TEMPLATE_NOT_FOUND);
        verify(repository, never()).delete(any());
    }

    @Test
    void rejectsTemplateUsedByRules() {
        when(repository.findById("tpl-1")).thenReturn(Optional.of(template("tenant-a")));
        when(ruleRepository.countByTemplate_Id("tpl-1")).thenReturn(2L);

        assertThatThrownBy(() -> service.delete("tpl-1", "tenant-a"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_TEMPLATE_IN_USE);
        verify(logRepository, never()).detachTemplate(any());
        verify(repository, never()).delete(any());
    }
}
