package iuh.fit.apigateway.config;

import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.List;
import java.util.Optional;

/**
 * Maps sensitive API actions to the fine-grained permission required to run
 * them.
 *
 * <p>
 * Rules are intentionally limited to operations whose business meaning is
 * unambiguous. Module-level authorization remains the fallback for endpoints
 * that are not listed here.
 * </p>
 */
public final class ActionPermissionRegistry {

    private static final PathPatternParser PARSER = new PathPatternParser();

    private final List<Rule> rules = List.of(
            // Workspace lifecycle
            rule(HttpMethod.PUT, "/api/v1/tenant/{tenantId}/settings", "settings:general"),
            rule(HttpMethod.POST, "/api/v1/brands", "settings:general"),
            rule(HttpMethod.PATCH, "/api/v1/brands/{brandId}", "settings:general"),
            rule(HttpMethod.PUT, "/api/v1/brands/{brandId}/default", "settings:general"),
            rule(HttpMethod.PUT, "/api/v1/brands/{brandId}/archive", "settings:general"),
            rule(HttpMethod.PUT, "/api/v1/brands/{brandId}/unarchive", "settings:general"),
            rule(HttpMethod.DELETE, "/api/v1/tenant/{tenantId}", "settings:delete_workspace"),
            // Read-only GET /subscription and /subscription/entitlements are needed by all active members
            // to check workspace feature flags; billing mutations and orders remain restricted to settings:billing.
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/subscription/change-preview", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/subscription/simulate-checkout", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/subscription/changes/current", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/billing/orders", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/billing/orders/{orderId}", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/billing/orders", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/billing/orders/{orderId}/retry", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/billing/orders/{orderId}/cancel", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/billing/orders/{orderId}/mock-confirm", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/ai-credits/topup-config", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/ai-credits/topup-orders", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/ai-credits/topup-orders", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/ai-credits/topup-orders/{orderId}", "settings:billing"),
            rule(HttpMethod.POST, "/api/v1/tenant/{tenantId}/ai-credits/topup-orders/{orderId}/mock-pay", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/tenant/{tenantId}/ai-credits/topup-grants", "settings:billing"),

            // Membership and role management
            rule(HttpMethod.PATCH, "/api/v1/member/{memberId}/permissions", "settings:teammates"),
            rule(HttpMethod.POST, "/api/v1/member/invitation/send", "settings:teammates"),
            rule(HttpMethod.POST, "/api/v1/member/invitation/bulk", "settings:teammates"),
            rule(HttpMethod.GET, "/api/v1/member/invitation/tenant/{tenantId}/pending", "settings:teammates"),
            rule(HttpMethod.POST, "/api/v1/member/invitation/{invitationId}/resend", "settings:teammates"),
            rule(HttpMethod.DELETE, "/api/v1/member/invitation/{invitationId}", "settings:teammates"),
            rule(HttpMethod.POST, "/api/v1/member/roles/tenant/{tenantId}", "settings:teammates"),
            rule(HttpMethod.PUT, "/api/v1/member/roles/{roleId}", "settings:teammates"),
            rule(HttpMethod.PATCH, "/api/v1/member/roles/{roleId}", "settings:teammates"),
            rule(HttpMethod.DELETE, "/api/v1/member/roles/{roleId}", "settings:teammates"),

            // Customer data and taxonomy
            rule(HttpMethod.GET, "/api/v1/contacts/export", "data:export"),
            rule(HttpMethod.POST, "/api/v1/contacts/batch", "data:import"),
            rule(HttpMethod.POST, "/api/v1/contacts/{id}/tags/{tagId}", "data:tags"),
            rule(HttpMethod.DELETE, "/api/v1/contacts/{id}/tags/{tagId}", "data:tags"),
            rule(HttpMethod.POST, "/api/v1/contacts/bulk/tags/{tagId}", "data:tags"),
            rule(HttpMethod.DELETE, "/api/v1/contacts/bulk/tags/{tagId}", "data:tags"),
            rule(HttpMethod.GET, "/api/v1/contacts/**", "data:access_lists"),
            rule(HttpMethod.POST, "/api/v1/contacts", "data:import"),
            rule(HttpMethod.POST, "/api/v1/contacts/**", "data:workspace"),
            rule(HttpMethod.PATCH, "/api/v1/contacts/**", "data:workspace"),
            rule(HttpMethod.PUT, "/api/v1/contacts/**", "data:workspace"),
            rule(HttpMethod.DELETE, "/api/v1/contacts/**", "data:workspace"),
            rule(HttpMethod.POST, "/api/v1/companies/{id}/tags/{tagId}", "data:tags"),
            rule(HttpMethod.DELETE, "/api/v1/companies/{id}/tags/{tagId}", "data:tags"),
            rule(HttpMethod.GET, "/api/v1/companies/**", "data:access_lists"),
            rule(HttpMethod.POST, "/api/v1/companies/**", "data:workspace"),
            rule(HttpMethod.PATCH, "/api/v1/companies/**", "data:workspace"),
            rule(HttpMethod.DELETE, "/api/v1/companies/**", "data:workspace"),
            rule(HttpMethod.GET, "/api/v1/segments/**", "data:access_lists"),
            rule(HttpMethod.POST, "/api/v1/segments/**", "data:workspace"),
            rule(HttpMethod.PATCH, "/api/v1/segments/**", "data:workspace"),
            rule(HttpMethod.DELETE, "/api/v1/segments/**", "data:workspace"),
            rule(HttpMethod.GET, "/api/v1/tags/**", "data:access_lists"),
            rule(HttpMethod.POST, "/api/v1/tags/**", "data:tags"),
            rule(HttpMethod.PATCH, "/api/v1/tags/**", "data:tags"),
            rule(HttpMethod.DELETE, "/api/v1/tags/**", "data:tags"),
            rule(HttpMethod.GET, "/api/v1/attribute-definitions/**", "data:profiles"),
            rule(HttpMethod.POST, "/api/v1/attribute-definitions/**", "data:workspace"),
            rule(HttpMethod.PATCH, "/api/v1/attribute-definitions/**", "data:workspace"),
            rule(HttpMethod.DELETE, "/api/v1/attribute-definitions/**", "data:workspace"),

            // Inbox, conversations and customer replies
            rule(HttpMethod.POST, "/api/v1/conversations/{conversationId}/email/reply", "inbox:reply_conversations"),
            rule(HttpMethod.POST, "/api/v1/conversations", "inbox:create_conv"),
            rule(HttpMethod.PUT, "/api/v1/conversations/{id}/assign", "inbox:reassign_ownership"),
            rule(HttpMethod.PUT, "/api/v1/conversations/{id}/inbox", "inbox:reassign_ownership"),
            rule(HttpMethod.PUT, "/api/v1/conversations/agent-status", "settings:status"),
            rule(HttpMethod.POST, "/api/v1/messages", "inbox:reply_conversations"),
            rule(HttpMethod.POST, "/api/v1/messages/conversation/{conversationId}/attachment-uploads", "inbox:reply_conversations"),
            rule(HttpMethod.POST, "/api/v1/messages/{messageId}/reactions", "inbox:reply_conversations"),
            rule(HttpMethod.POST, "/api/v1/messages/{messageId}/reactions/set", "inbox:reply_conversations"),
            rule(HttpMethod.POST, "/api/v1/team-inboxes", "settings:teams"),
            rule(HttpMethod.POST, "/api/v1/team-inboxes/members/assign", "settings:teams"),
            rule(HttpMethod.POST, "/api/v1/team-inboxes/map-channel", "settings:teams"),
            rule(HttpMethod.PATCH, "/api/v1/team-inboxes/{inboxId}", "settings:teams"),
            rule(HttpMethod.PATCH, "/api/v1/team-inboxes/{inboxId}/**", "settings:teams"),
            rule(HttpMethod.GET, "/api/v1/team-inboxes/{inboxId}/deactivation-impact", "settings:teams"),

            // Macros: shared cần quyền con tương ứng (membership-service đảm bảo quyền con
            // luôn đi kèm quyền cha inbox:manage_shared_macros), personal cần
            // inbox:personal_macros.
            // GET và POST /{id}/usage dùng module-level fallback (module inbox).
            rule(HttpMethod.POST, "/api/v1/macros/shared", "inbox:create_macros"),
            rule(HttpMethod.PUT, "/api/v1/macros/shared/{id}", "inbox:edit_macros"),
            rule(HttpMethod.DELETE, "/api/v1/macros/shared/{id}", "inbox:delete_macros"),
            rule(HttpMethod.POST, "/api/v1/macros/personal", "inbox:personal_macros"),
            rule(HttpMethod.PUT, "/api/v1/macros/personal/{id}", "inbox:personal_macros"),
            rule(HttpMethod.DELETE, "/api/v1/macros/personal/{id}", "inbox:personal_macros"),

            // SLA & Ticket types: tách sang quyền riêng inbox:manage_tickets_slas; gỡ SLA khỏi hội thoại
            // cần quyền inbox:remove_sla.
            rule(HttpMethod.POST, "/api/v1/sla-policies", "inbox:manage_tickets_slas"),
            rule(HttpMethod.PUT, "/api/v1/sla-policies/{id}", "inbox:manage_tickets_slas"),
            rule(HttpMethod.DELETE, "/api/v1/sla-policies/{id}", "inbox:manage_tickets_slas"),
            rule(HttpMethod.DELETE, "/api/v1/conversations/{id}/sla", "inbox:remove_sla"),
            rule(HttpMethod.GET, "/api/v1/conversations/tenant/{tenantId}/sla-warning", "inbox:view_management"),
            rule(HttpMethod.GET, "/api/v1/conversations/tenant/{tenantId}/resolved", "inbox:view_management"),
            rule(HttpMethod.GET, "/api/v1/conversations/tenant/{tenantId}/spam", "inbox:view_management"),
            rule(HttpMethod.GET, "/api/v1/conversations/unassigned", "inbox:view_service_queue"),
            rule(HttpMethod.GET, "/api/v1/conversations/tenant/{tenantId}/unassigned", "inbox:view_service_queue"),
            rule(HttpMethod.GET, "/api/v1/conversations/needs-input", "inbox:view_service_queue"),
            rule(HttpMethod.GET, "/api/v1/conversations/escalated", "inbox:view_service_queue"),
            rule(HttpMethod.GET, "/api/v1/team-inboxes/tenant/{tenantId}/teammate-workloads", "inbox:workload_manage"),

            rule(HttpMethod.POST, "/api/v1/ticket-types", "inbox:manage_tickets_slas"),
            rule(HttpMethod.PUT, "/api/v1/ticket-types/{id}", "inbox:manage_tickets_slas"),
            rule(HttpMethod.DELETE, "/api/v1/ticket-types/{id}", "inbox:manage_tickets_slas"),
            rule(HttpMethod.POST, "/api/v1/conversations/{id}/ticket", "inbox:reply_conversations"),
            rule(HttpMethod.PUT, "/api/v1/tickets/{id}/type", "inbox:change_ticket_type"),
            rule(HttpMethod.PATCH, "/api/v1/tickets/{id}", "inbox:reply_conversations"),
            rule(HttpMethod.DELETE, "/api/v1/tickets/{id}", "inbox:delete_tickets"),
            rule(HttpMethod.GET, "/api/v1/tickets", "inbox:view_service_queue"),

            rule(HttpMethod.GET, "/api/v1/outbound/campaigns/{id}/recipients.csv", "outbound:export_data"),
            rule(HttpMethod.POST, "/api/v1/outbound/campaigns", "outbound:bulk_message"),
            rule(HttpMethod.POST, "/api/v1/outbound/campaigns/**", "outbound:bulk_message"),
            rule(HttpMethod.PUT, "/api/v1/outbound/campaigns/{id}", "outbound:bulk_message"),
            rule(HttpMethod.DELETE, "/api/v1/outbound/campaigns/{id}", "outbound:bulk_message"),

            rule(HttpMethod.GET, "/api/v1/reports/agents.csv", "reports:export_csv"),
            rule(HttpMethod.GET, "/api/v1/reports/volume.csv", "reports:export_csv"),
            rule(HttpMethod.GET, "/api/v1/reports/outbound.csv", "reports:export_csv"),

            // Channels, mailboxes and email automation
            rule(HttpMethod.GET, "/api/v1/channels/**", "settings:messenger"),
            rule(HttpMethod.POST, "/api/v1/channels/**", "settings:messenger"),
            rule(HttpMethod.PUT, "/api/v1/channels/**", "settings:messenger"),
            rule(HttpMethod.PATCH, "/api/v1/channels/**", "settings:messenger"),
            rule(HttpMethod.DELETE, "/api/v1/channels/**", "settings:messenger"),
            rule(HttpMethod.GET, "/api/v1/channel-settings/**", "settings:messenger"),
            rule(HttpMethod.PATCH, "/api/v1/channel-settings/**", "settings:messenger"),
            rule(HttpMethod.GET, "/api/v1/mailboxes/**", "settings:messenger"),
            rule(HttpMethod.POST, "/api/v1/mailboxes/**", "settings:messenger"),
            rule(HttpMethod.DELETE, "/api/v1/mailboxes/**", "settings:messenger"),
            rule(HttpMethod.POST, "/api/v1/email/templates/**", "inbox:manage_rules"),
            rule(HttpMethod.PUT, "/api/v1/email/templates/**", "inbox:manage_rules"),
            rule(HttpMethod.PATCH, "/api/v1/email/templates/**", "inbox:manage_rules"),
            rule(HttpMethod.DELETE, "/api/v1/email/templates/**", "inbox:manage_rules"),
            rule(HttpMethod.POST, "/api/v1/email/auto-reply-rules/**", "inbox:manage_rules"),
            rule(HttpMethod.PUT, "/api/v1/email/auto-reply-rules/**", "inbox:manage_rules"),
            rule(HttpMethod.PATCH, "/api/v1/email/auto-reply-rules/**", "inbox:manage_rules"),
            rule(HttpMethod.DELETE, "/api/v1/email/auto-reply-rules/**", "inbox:manage_rules"),

            // Knowledge content lifecycle
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/publish", "knowledge:publish_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/archive", "knowledge:publish_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/versions/{versionId}/restore",
                    "knowledge:publish_articles"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/contents/{id}", "knowledge:delete_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents", "knowledge:manage_content"),
            rule(HttpMethod.PATCH, "/api/v1/knowledge/contents/{id}", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/images", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/attachments", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/videos/upload-url", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/videos/{assetId}/complete", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/bulk", "knowledge:manage_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/tags/{tagId}", "knowledge:draft_articles"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/contents/{id}/tags/{tagId}", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/contents/{id}/translations", "knowledge:draft_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/github/callback", "knowledge:manage_sources"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/github/connection", "knowledge:manage_sources"),
            rule(HttpMethod.POST, "/api/v1/knowledge/folders", "knowledge:manage_folders"),
            rule(HttpMethod.PATCH, "/api/v1/knowledge/folders/{id}", "knowledge:manage_folders"),
            rule(HttpMethod.POST, "/api/v1/knowledge/folders/{id}/move", "knowledge:manage_folders"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/folders/{id}", "knowledge:manage_folders"),
            rule(HttpMethod.POST, "/api/v1/knowledge/sources", "knowledge:manage_sources"),
            rule(HttpMethod.POST, "/api/v1/knowledge/sources/{id}/sync", "knowledge:manage_sources"),
            rule(HttpMethod.PATCH, "/api/v1/knowledge/sources/{id}", "knowledge:manage_sources"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/sources/{id}", "knowledge:manage_sources"),
            rule(HttpMethod.POST, "/api/v1/knowledge/saved-views", "knowledge:saved_views"),
            rule(HttpMethod.DELETE, "/api/v1/knowledge/saved-views/{id}", "knowledge:saved_views"),
            rule(HttpMethod.PUT, "/api/v1/knowledge/helpcenter/settings", "knowledge:publish_articles"),
            rule(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/{id}/dismiss", "knowledge:manage_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/{id}/promote", "knowledge:manage_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/{id}/restore", "knowledge:manage_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/bulk-dismiss", "knowledge:manage_content"),
            rule(HttpMethod.POST, "/api/v1/knowledge/ai/gap-detection/run", "knowledge:manage_content"),
            rule(HttpMethod.GET, "/api/v1/knowledge/ai/gap-detection/last-run", "knowledge:manage_content"),
            rule(HttpMethod.GET, "/api/v1/knowledge/ai/analytics/**", "knowledge:view_analytics"),
            rule(HttpMethod.GET, "/api/v1/knowledge/analytics/**", "knowledge:view_analytics"),

            // Fin AI authoring, quality and release
            rule(HttpMethod.GET, "/api/v1/fin-ai/quality/**", "automation:view_quality"),
            rule(HttpMethod.PUT, "/api/v1/fin-ai/quality/**", "automation:view_quality"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/quality/**", "automation:view_quality"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/traces/**", "automation:view_quality"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/release/preflight", "automation:view_settings"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/release/**", "automation:release_agent"),
            rule(HttpMethod.PUT, "/api/v1/fin-ai/deployment", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/knowledge-generations/resync", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/knowledge-generations/{generationId}/activate",
                    "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/prompt-versions/{versionId}/publish", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/prompt-versions/{versionId}/rollback", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/policy-versions/{versionId}/publish", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/policy-versions/{versionId}/rollback", "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/test-lab/golden-cases/runs/by-id/{runId}/baseline",
                    "automation:release_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/test-lab/**", "automation:manage_agent"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/prompt-versions/**", "automation:manage_agent"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/policy-versions/**", "automation:manage_agent"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/handoff", "automation:manage_agent"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/test-lab/**", "automation:manage_agent"),
            rule(HttpMethod.PUT, "/api/v1/fin-ai/**", "automation:manage_agent"),
            rule(HttpMethod.POST, "/api/v1/fin-ai/**", "automation:manage_agent"),
            rule(HttpMethod.PATCH, "/api/v1/fin-ai/**", "automation:manage_agent"),
            rule(HttpMethod.DELETE, "/api/v1/fin-ai/**", "automation:manage_agent"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/usage/**", "settings:billing"),
            rule(HttpMethod.GET, "/api/v1/fin-ai/**", "automation:view_settings"));

    public Optional<String> requiredPermission(HttpMethod method, String path) {
        if (method == null || path == null) {
            return Optional.empty();
        }
        PathContainer candidate = PathContainer.parsePath(path);
        return rules.stream()
                .filter(rule -> rule.method().equals(method) && rule.pattern().matches(candidate))
                .map(Rule::permission)
                .findFirst();
    }

    private static Rule rule(HttpMethod method, String pattern, String permission) {
        return new Rule(method, PARSER.parse(pattern), permission);
    }

    private record Rule(HttpMethod method, PathPattern pattern, String permission) {
    }
}
