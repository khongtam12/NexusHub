package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.EmailAutoReplyRuleRequest;
import iuh.fit.conversationservice.dto.response.EmailAutoReplyRuleResponse;
import iuh.fit.conversationservice.dto.response.PageResponse;
import iuh.fit.conversationservice.mapper.EmailAutoReplyRuleMapper;
import iuh.fit.conversationservice.model.EmailAutoReplyRule;
import iuh.fit.conversationservice.model.EmailTemplate;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.EmailAutoReplyRuleRepository;
import iuh.fit.conversationservice.repository.EmailTemplateRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EmailAutoReplyRuleService {

    private final EmailAutoReplyRuleRepository ruleRepository;
    private final EmailTemplateRepository templateRepository;
    private final TeamInboxRepository inboxRepository;
    private final EmailAutoReplyRuleMapper ruleMapper;

    public List<EmailAutoReplyRuleResponse> list(String tenantId) {
        return ruleRepository.findAll()
                .stream()
                .filter(rule -> rule.getTenantId().equals(tenantId))
                .map(ruleMapper::toResponse)
                .toList();
    }

    public EmailAutoReplyRuleResponse create(EmailAutoReplyRuleRequest request) {
        EmailTemplate template = templateRepository.findById(request.getTemplateId())
                .orElseThrow(() -> new IllegalArgumentException("Email template not found"));

        TeamInbox inbox = null;
        if (request.getInboxId() != null && !request.getInboxId().isBlank()) {
            inbox = inboxRepository.findById(request.getInboxId())
                    .orElseThrow(() -> new IllegalArgumentException("Inbox not found"));
        }

        EmailAutoReplyRule rule = EmailAutoReplyRule.builder()
                .tenantId(request.getTenantId())
                .name(clean(request.getName()))
                .enabled(request.getEnabled() == null || request.getEnabled())
                .priority(request.getPriority() == null ? 100 : request.getPriority())
                .scopeType(request.getScopeType())
                .inbox(inbox)
                .channelId(clean(request.getChannelId()))
                .triggerType(request.getTriggerType())
                .template(template)
                .sendPolicy(request.getSendPolicy())
                .cooldownMinutes(request.getCooldownMinutes())
                .conditions(request.getConditions() == null ? Map.of() : request.getConditions())
                .build();

        return ruleMapper.toResponse(ruleRepository.save(rule));
    }

    public EmailAutoReplyRuleResponse update(String id, EmailAutoReplyRuleRequest request) {
        EmailAutoReplyRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Auto reply rule not found"));

        if (!rule.getTenantId().equals(request.getTenantId())) {
            throw new IllegalArgumentException("Rule does not belong to tenant");
        }

        EmailTemplate template = templateRepository.findById(request.getTemplateId())
                .orElseThrow(() -> new IllegalArgumentException("Email template not found"));

        TeamInbox inbox = null;
        if (request.getInboxId() != null && !request.getInboxId().isBlank()) {
            inbox = inboxRepository.findById(request.getInboxId())
                    .orElseThrow(() -> new IllegalArgumentException("Inbox not found"));
        }

        rule.setName(clean(request.getName()));
        rule.setEnabled(request.getEnabled() == null || request.getEnabled());
        rule.setPriority(request.getPriority() == null ? 100 : request.getPriority());
        rule.setScopeType(request.getScopeType());
        rule.setInbox(inbox);
        rule.setChannelId(clean(request.getChannelId()));
        rule.setTriggerType(request.getTriggerType());
        rule.setTemplate(template);
        rule.setSendPolicy(request.getSendPolicy());
        rule.setCooldownMinutes(request.getCooldownMinutes());
        rule.setConditions(request.getConditions() == null ? Map.of() : request.getConditions());

        return ruleMapper.toResponse(ruleRepository.save(rule));
    }

    public EmailAutoReplyRuleResponse toggle(String id, String tenantId, boolean enabled) {
        EmailAutoReplyRule rule = ruleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Auto reply rule not found"));

        if (!rule.getTenantId().equals(tenantId)) {
            throw new IllegalArgumentException("Rule does not belong to tenant");
        }

        rule.setEnabled(enabled);
        return ruleMapper.toResponse(ruleRepository.save(rule));
    }
    public  void delete(String id) {
        ruleRepository.deleteById(id);
    }
    public PageResponse<EmailAutoReplyRuleResponse> searchRule(
            String tenantId,
            String param,
            Boolean enabled,
            int page,
            int size
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        String keyword = param == null ? "" : param.trim();

        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Direction.ASC, "priority")
                        .and(Sort.by(Sort.Direction.DESC, "createdAt"))
        );

        Page<EmailAutoReplyRule> result = enabled == null
                ? ruleRepository.findByTenantIdAndNameContainingIgnoreCase(
                tenantId,
                keyword,
                pageable
        )
                : ruleRepository.findByTenantIdAndEnabledAndNameContainingIgnoreCase(
                tenantId,
                enabled,
                keyword,
                pageable
        );

        return PageResponse.<EmailAutoReplyRuleResponse>builder()
                .items(result.getContent().stream().map(ruleMapper::toResponse).toList())
                .totalItems(result.getTotalElements())
                .page(result.getNumber())
                .size(result.getSize())
                .totalPages(result.getTotalPages())
                .hasNext(result.hasNext())
                .hasPrevious(result.hasPrevious())
                .build();
    }



    private String clean(String value) {
        return value == null ? "" : value;
    }
}
