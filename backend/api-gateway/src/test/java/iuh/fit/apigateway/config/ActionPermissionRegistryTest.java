package iuh.fit.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

class ActionPermissionRegistryTest {

    private final ActionPermissionRegistry registry = new ActionPermissionRegistry();

    @Test
    void requiresInboxReplyPermissionForChatAttachmentUpload() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/messages/conversation/c-1/attachment-uploads"))
                .contains("inbox:reply_conversations");
    }

    @Test
    void resolvesSpecificReleaseRuleBeforeGenericFinMutation() {
        assertThat(registry.requiredPermission(
                HttpMethod.POST,
                "/api/v1/fin-ai/prompt-versions/00000000-0000-0000-0000-000000000001/publish"))
                .contains("automation:release_agent");
        assertThat(registry.requiredPermission(
                HttpMethod.POST,
                "/api/v1/fin-ai/test-lab/golden-cases/runs/by-id/run-1/baseline"))
                .contains("automation:release_agent");
        assertThat(registry.requiredPermission(
                HttpMethod.POST,
                "/api/v1/fin-ai/knowledge-generations/resync"))
                .contains("automation:release_agent");
    }

    @Test
    void protectsKnowledgePublishAndDeleteWithDifferentActions() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/publish"))
                .contains("knowledge:publish_articles");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/knowledge/contents/abc"))
                .contains("knowledge:delete_content");
    }

    @Test
    void protectsContentTagsTranslationsAndGithubConnection() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/videos/upload-url"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/videos/def/complete"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/contents/abc/videos/def/playback-url"))
                .isEmpty(); // Normal Knowledge view permission still applies.
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/images"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/attachments"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/contents/abc/attachments/def/download-url"))
                .isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/tags/t-1"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/knowledge/contents/abc/tags/t-1"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/contents/abc/translations"))
                .contains("knowledge:draft_articles");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/github/callback"))
                .contains("knowledge:manage_sources");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/knowledge/github/connection"))
                .contains("knowledge:manage_sources");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/contents/abc/translations"))
                .isEmpty();
    }

    @Test
    void protectsGapSuggestionActionsWithManageContent() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/abc/dismiss"))
                .contains("knowledge:manage_content");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/abc/promote"))
                .contains("knowledge:manage_content");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/abc/restore"))
                .contains("knowledge:manage_content");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/gap-suggestions/bulk-dismiss"))
                .contains("knowledge:manage_content");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/ai/gap-detection/run"))
                .contains("knowledge:manage_content");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/ai/gap-detection/last-run"))
                .contains("knowledge:manage_content");
    }

    @Test
    void protectsKnowledgeAnalyticsWithViewAnalytics() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/ai/analytics/overview"))
                .contains("knowledge:view_analytics");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/ai/analytics/content-citations"))
                .contains("knowledge:view_analytics");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/analytics/help-center"))
                .contains("knowledge:view_analytics");
    }

    @Test
    void leavesPublicHelpCenterEndpointsUnclassified() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/public/t-1/contents/abc/view"))
                .isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/knowledge/public/t-1/contents/abc/feedback"))
                .isEmpty();
    }

    @Test
    void leavesUnclassifiedReadEndpointToModuleFallback() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/knowledge/contents/abc"))
                .isEmpty();
    }

    @Test
    void protectsCustomerDataAndEmailActionsWithBusinessPermissions() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/contacts/export"))
                .contains("data:export");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/conversations/c-1/email/reply"))
                .contains("inbox:reply_conversations");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/mailboxes/send-test"))
                .contains("settings:messenger");
    }

    @Test
    void protectsSharedMacrosWithChildPermissionsAndPersonalMacrosSeparately() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/macros/shared"))
                .contains("inbox:create_macros");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/macros/shared/m-1"))
                .contains("inbox:edit_macros");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/macros/shared/m-1"))
                .contains("inbox:delete_macros");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/macros/personal"))
                .contains("inbox:personal_macros");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/macros/personal/m-1"))
                .contains("inbox:personal_macros");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/macros/personal/m-1"))
                .contains("inbox:personal_macros");
    }

    @Test
    void leavesMacroReadsAndUsageToInboxModuleFallback() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/macros")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/macros/m-1")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/macros/m-1/usage")).isEmpty();
    }

    @Test
    void protectsSlaPolicyManagementAndSlaRemoval() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/sla-policies")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/sla-policies/p-1")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/sla-policies/p-1")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/conversations/c-1/sla")).contains("inbox:remove_sla");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/sla-policies")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/tenant/t-1/sla-warning"))
                .contains("inbox:view_management");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/c-1/sla")).isEmpty();
    }

    @Test
    void protectsTicketTypesAndTickets() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/ticket-types")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/ticket-types/tt-1")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/ticket-types/tt-1")).contains("inbox:manage_tickets_slas");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/ticket-types")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/conversations/c-1/ticket")).contains("inbox:reply_conversations");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/c-1/ticket")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.PATCH, "/api/v1/tickets/k-1")).contains("inbox:reply_conversations");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/tickets/k-1/type")).contains("inbox:change_ticket_type");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/tickets/k-1")).contains("inbox:delete_tickets");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/tickets")).contains("inbox:view_service_queue");
    }

    @Test
    void protectsOutboundCampaignWritesAndLeavesReadsToModule() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/outbound/campaigns")).contains("outbound:bulk_message");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/outbound/campaigns/c-1")).contains("outbound:bulk_message");
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/outbound/campaigns/c-1")).contains("outbound:bulk_message");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/outbound/campaigns/c-1/schedule"))
                .contains("outbound:bulk_message");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/outbound/campaigns/audience-preview"))
                .contains("outbound:bulk_message");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/outbound/campaigns")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/outbound/campaigns/c-1/recipients")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/outbound/campaigns/c-1/recipients.csv"))
                .contains("outbound:export_data");
    }

    @Test
    void protectsActualReportCsvEndpointsWithExportPermission() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/reports/agents.csv"))
                .contains("reports:export_csv");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/reports/volume.csv"))
                .contains("reports:export_csv");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/reports/outbound.csv"))
                .contains("reports:export_csv");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/reports/overview"))
                .isEmpty();
    }

    @Test
    void protectsWorkspaceWideServiceQueueViews() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/needs-input"))
                .contains("inbox:view_service_queue");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/escalated"))
                .contains("inbox:view_service_queue");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/channel-view/email")).isEmpty();
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/conversations/c-1")).isEmpty();
    }

    @Test
    void protectsWorkspaceAndTeamAdministration() {
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/tenant/t-1"))
                .contains("settings:delete_workspace");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/team-inboxes/members/assign"))
                .contains("settings:teams");
    }

    @Test
    void separatesFinAiReadManagementAndReleasePermissions() {
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/deployment"))
                .contains("automation:view_settings");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/deployment/channels"))
                .contains("automation:view_settings");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/release/preflight"))
                .contains("automation:view_settings");
        assertThat(registry.requiredPermission(HttpMethod.PUT, "/api/v1/fin-ai/deployment"))
                .contains("automation:release_agent");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/prompt-versions"))
                .contains("automation:manage_agent");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/policy-versions"))
                .contains("automation:manage_agent");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/handoff"))
                .contains("automation:manage_agent");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/test-lab/runs"))
                .contains("automation:manage_agent");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/fin-ai/quality/overview"))
                .contains("automation:view_quality");
    }

    @Test
    void protectsBillingOrderLifecycleWithBillingPermission() {
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/tenant/t-1/billing/orders"))
                .contains("settings:billing");
        assertThat(registry.requiredPermission(HttpMethod.GET, "/api/v1/tenant/t-1/billing/orders/o-1"))
                .contains("settings:billing");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/tenant/t-1/billing/orders/o-1/retry"))
                .contains("settings:billing");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/tenant/t-1/billing/orders/o-1/cancel"))
                .contains("settings:billing");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/tenant/t-1/billing/orders/o-1/mock-confirm"))
                .contains("settings:billing");
    }
}
