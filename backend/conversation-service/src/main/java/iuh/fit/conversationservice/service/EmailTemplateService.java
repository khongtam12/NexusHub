package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import iuh.fit.conversationservice.dto.request.EmailTemplatePreviewRequest;
import iuh.fit.conversationservice.dto.request.EmailTemplateRequest;
import iuh.fit.conversationservice.dto.response.*;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.EmailTemplateMapper;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplate;
import iuh.fit.conversationservice.model.EmailTemplateType;
import iuh.fit.conversationservice.repository.EmailAutoReplyLogRepository;
import iuh.fit.conversationservice.repository.EmailAutoReplyRuleRepository;
import iuh.fit.conversationservice.repository.EmailTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class EmailTemplateService {

    private final EmailTemplateRepository repository;
    private final EmailTemplateRenderer renderer;
    private final EmailTemplateMapper mapper;
    private final EmailAutoReplyRuleRepository ruleRepository;
    private final EmailAutoReplyLogRepository logRepository;

    public List<EmailTemplateResponse> list(String tenantId, EmailTemplateType templateType,Boolean active) {
        List<EmailTemplate> templates=new ArrayList<>();

        if(templates != null && Boolean.TRUE.equals(active)){
            templates=repository.findByTenantIdAndTemplateTypeAndActiveTrueOrderByCreatedAtDesc(tenantId,templateType,active);

        }else if(templateType != null ){
            templates=repository.findByTenantIdAndTemplateTypeOrderByCreatedAtDesc(tenantId,templateType);

        }else {
            templates=repository.findByTenantIdOrderByCreatedAtDesc(tenantId);

        }
        return  templates.stream().map(temp->mapper.toResponse(temp)).toList();
    }
    public EmailTemplateResponse create(EmailTemplateRequest request) {
        EmailTemplate template = EmailTemplate.builder()
                .tenantId(request.getTenantId())
                .name(clean(request.getName()))
                .description(clean(request.getDescription()))
                .templateType(normalizeTemplateType(request.getTemplateType()))
                .triggerContext(normalizeTriggerContext(
                        request.getTemplateType(),
                        request.getTriggerContext()
                ))
                .language(defaultValue(request.getLanguage(), "en"))
                .subject(clean(request.getSubject()))
                .bodyHtml(clean(request.getBodyHtml()))
                .bodyText(clean(request.getBodyText()))
                .variablesSchema(defaultVariablesSchema(request.getVariablesSchema()))
                .active(request.getActive() == null || request.getActive())
                .createdBy(clean(request.getActorId()))
                .updatedBy(clean(request.getActorId()))
                .attachments(defaultAttachments(request.getAttachments()))
                .build();

        return mapper.toResponse(repository.save(template));
    }
    public EmailTemplateResponse update(String id, EmailTemplateRequest request) {
        EmailTemplate template = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Email template not found"));

        if (!template.getTenantId().equals(request.getTenantId())) {
            throw new IllegalArgumentException("Template does not belong to tenant");
        }

        template.setName(clean(request.getName()));
        template.setDescription(clean(request.getDescription()));
        template.setTemplateType(normalizeTemplateType(request.getTemplateType()));
        template.setTriggerContext(normalizeTriggerContext(
                request.getTemplateType(),
                request.getTriggerContext()
        ));
        template.setLanguage(defaultValue(request.getLanguage(), "en"));
        template.setSubject(clean(request.getSubject()));
        template.setBodyHtml(clean(request.getBodyHtml()));
        template.setBodyText(clean(request.getBodyText()));
        template.setVariablesSchema(defaultVariablesSchema(request.getVariablesSchema()));
        template.setAttachments(defaultAttachments(request.getAttachments()));
        if (request.getActive() != null) {
            template.setActive(request.getActive());
        }

        template.setUpdatedBy(clean(request.getActorId()));

        return mapper.toResponse(repository.save(template));
    }
    private List<EmailTemplateAttachmentDto> defaultAttachments(
            List<EmailTemplateAttachmentDto> attachments
    ) {
        return attachments == null ? List.of() : attachments;
    }
    public EmailTemplateResponse toggle(String id, String tenantId, boolean active) {
        EmailTemplate template = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Email template not found"));

        if (!template.getTenantId().equals(tenantId)) {
            throw new IllegalArgumentException("Template does not belong to tenant");
        }

        template.setActive(active);
        return mapper.toResponse(repository.save(template));
    }

    @Transactional
    public void delete(String id, String tenantId) {
        EmailTemplate template = repository.findById(id)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new AppException(ErrorCode.EMAIL_TEMPLATE_NOT_FOUND));

        long ruleCount = ruleRepository.countByTemplate_Id(template.getId());
        if (ruleCount > 0) {
            throw new AppException(
                    ErrorCode.EMAIL_TEMPLATE_IN_USE,
                    "Template đang được " + ruleCount + " auto-reply rule sử dụng, hãy đổi template của các rule đó trước khi xoá");
        }

        logRepository.detachTemplate(template.getId());
        repository.delete(template);
    }

    public EmailTemplatePreviewResponse preview(EmailTemplatePreviewRequest request) {
        return EmailTemplatePreviewResponse.builder()
                .subject(renderer.render(request.getSubject(), request.getVariables()))
                .bodyHtml(renderer.render(request.getBodyHtml(), request.getVariables()))
                .bodyText(renderer.render(request.getBodyText(), request.getVariables()))
                .build();
    }


    public EmailTemplateStatsResponse getStats(String tenantId) {
        long total = repository.countByTenantId(tenantId);
        long active = repository.countByTenantIdAndActive(tenantId, true);
        long inactive = repository.countByTenantIdAndActive(tenantId, false);

        Map<EmailTemplateType, Long> byType = new EnumMap<>(EmailTemplateType.class);

        Arrays.stream(EmailTemplateType.values())
                .forEach(type -> byType.put(type, 0L));

        List<EmailTemplateTypeCount> rows = repository.countByType(tenantId);
        rows.forEach(row -> byType.put(row.getTemplateType(), row.getCount()));

        return EmailTemplateStatsResponse.builder()
                .total(total)
                .active(active)
                .inactive(inactive)
                .byType(byType)
                .build();
    }

    public PageResponse<EmailTemplateResponse> listPage(
            String tenantId,
            EmailTemplateType templateType,
            AutoReplyTriggerType triggerContext,
            Boolean active,
            String search,
            int page,
            int size
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);

        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Page<EmailTemplate> result = repository.searchTemplates(
                tenantId,
                templateType,
                triggerContext,
                active,
                clean(search).trim(),
                pageable
        );

        return PageResponse.<EmailTemplateResponse>builder()
                .items(result.getContent().stream().map(item->mapper.toResponse(item)).toList())
                .totalItems(result.getTotalElements())
                .page(result.getNumber())
                .size(result.getSize())
                .totalPages(result.getTotalPages())
                .hasNext(result.hasNext())
                .hasPrevious(result.hasPrevious())
                .build();
    }

    /**
     * Trả về danh sách template phù hợp để chọn khi tạo / sửa Auto Reply Rule.
     * - Nếu triggerContext != null: trả về exact match + GENERAL, exact trước.
     * - Nếu triggerContext == null: trả về toàn bộ AUTO_REPLY active.
     */
    public List<EmailTemplateResponse> listForRule(String tenantId, AutoReplyTriggerType triggerContext) {
        return repository.findForRule(tenantId, triggerContext)
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    private String clean(String value) {
        return value == null ? "" : value;
    }

    private String defaultValue(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private Map<String, Object> defaultVariablesSchema(Map<String, Object> value) {
        return value == null ? Map.of("variables", List.of()) : value;
    }

    private EmailTemplateType normalizeTemplateType(EmailTemplateType templateType) {
        if (templateType == null) {
            return EmailTemplateType.AUTO_REPLY;
        }

        return templateType;
    }

    private AutoReplyTriggerType normalizeTriggerContext(
            EmailTemplateType templateType,
            AutoReplyTriggerType triggerContext
    ) {
        return normalizeTemplateType(templateType) == EmailTemplateType.AUTO_REPLY
                ? triggerContext
                : null;
    }


}
