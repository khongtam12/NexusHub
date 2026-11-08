package iuh.fit.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

class ActionPermissionRegistryTest {

    private final ActionPermissionRegistry registry = new ActionPermissionRegistry();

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
    void protectsWorkspaceAndTeamAdministration() {
        assertThat(registry.requiredPermission(HttpMethod.DELETE, "/api/v1/tenant/t-1"))
                .contains("settings:delete_workspace");
        assertThat(registry.requiredPermission(HttpMethod.POST, "/api/v1/team-inboxes/members/assign"))
                .contains("settings:teams");
    }
}
