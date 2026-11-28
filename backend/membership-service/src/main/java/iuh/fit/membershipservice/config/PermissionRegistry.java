package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto.OptionDto;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto.PermissionItemDto;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class PermissionRegistry {

    /**
     * Single source of truth for permissions compatible with LITE_SEAT
     * (internal notes & read-only collaboration).
     */
    public static final Map<String, Set<String>> LITE_ALLOWED_BY_MODULE = Map.of(
            "settings", Set.of("settings:profile_own", "settings:status"),
            "data_security", Set.of("data:access_lists", "data:profiles"),
            "knowledge", Set.of("knowledge:view_analytics"),
            "automation", Set.of("automation:view_settings", "automation:view_quality"),
            "outbound", Set.of(),
            "inbox", Set.of(
                    "inbox:view_service_queue",
                    "inbox:view_management",
                    "inbox:view_team_inboxes",
                    "inbox:edit_notes"),
            "reports", Set.of("reports:access"));

    private static PermissionItemDto item(String key, String label, String category, boolean indented, boolean liteAllowed) {
        return PermissionItemDto.builder()
                .key(key)
                .label(label)
                .category(category)
                .indented(indented)
                .liteAllowed(liteAllowed)
                .build();
    }

    public List<ModulePermissionSchemaDto> getAllModuleSchemas() {
        return List.of(
                // 1. Copilot
                ModulePermissionSchemaDto.builder()
                        .key("copilot")
                        .name("Copilot")
                        .description("Access to the AI Copilot assistant")
                        .icon("bot")
                        .controlType("BOOLEAN")
                        .options(List.of(
                                new OptionDto("OFF", "Off"),
                                new OptionDto("UNLIMITED_USAGE", "Unlimited usage")))
                        .build(),

                // 2. Conversation access
                ModulePermissionSchemaDto.builder()
                        .key("conversation_access")
                        .name("Conversation access")
                        .description("Scope of conversations teammates can view")
                        .icon("inbox")
                        .controlType("SCOPE_SELECT")
                        .options(List.of(
                                new OptionDto("ALL_CONVERSATIONS", "All conversations"),
                                new OptionDto("ASSIGNED_TO_THEM_ONLY", "Conversations assigned to them only"),
                                new OptionDto("ASSIGNED_TO_THEIR_TEAMS_ONLY", "Their teams + directly assigned"),
                                new OptionDto("MENTIONS_OR_URL_ONLY", "Mentioned conversations only")))
                        .build(),

                // 3. Settings
                ModulePermissionSchemaDto.builder()
                        .key("settings")
                        .name("Settings")
                        .description("General workspace settings and administration")
                        .icon("settings")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                PermissionItemDto.builder().key("settings:general")
                                        .label("Can manage Workspace settings (General, Brands & Security)")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("settings:teammates")
                                        .label("Can manage teammates, seats and permissions").indented(false)
                                        .liteAllowed(false).build(),
                                PermissionItemDto.builder().key("settings:profile_own").label("Can edit own profile")
                                        .indented(false).liteAllowed(true).build(),
                                PermissionItemDto.builder().key("settings:teams")
                                        .label("Can manage Team Inboxes & Office hours").indented(false)
                                        .liteAllowed(false).build(),
                                PermissionItemDto.builder().key("settings:status").label("Can change status")
                                        .indented(false).liteAllowed(true).build(),
                                PermissionItemDto.builder().key("settings:messenger")
                                        .label("Can manage Channels (Web Widget, Facebook, Telegram, Email)")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("settings:billing").label("Can manage Billing settings")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("settings:delete_workspace")
                                        .label("Can permanently delete the workspace").indented(false)
                                        .liteAllowed(false).build()))
                        .build(),

                // 4. Contacts & CRM
                ModulePermissionSchemaDto.builder()
                        .key("data_security")
                        .name("Contacts & CRM")
                        .description("Manage contacts, companies, segments, tags and custom attributes")
                        .icon("lock")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                PermissionItemDto.builder().key("data:workspace")
                                        .label("Can create, edit and delete CRM data, segments & attributes")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("data:access_lists")
                                        .label("Can view contacts, companies, segments & tags").indented(false)
                                        .liteAllowed(true).build(),
                                PermissionItemDto.builder().key("data:profiles")
                                        .label("Can view custom attribute definitions").indented(false)
                                        .liteAllowed(true).build(),
                                PermissionItemDto.builder().key("data:export").label("Can export contacts to CSV")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("data:import").label("Can create and import contacts")
                                        .indented(false).liteAllowed(false).build(),
                                PermissionItemDto.builder().key("data:tags").label("Can manage tags").indented(false)
                                        .liteAllowed(false).build()))
                        .build(),

                // 5. Knowledge
                ModulePermissionSchemaDto.builder()
                        .key("knowledge")
                        .name("Knowledge")
                        .description("Manage Knowledge Base articles, folders, sources and Help Center")
                        .icon("book")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                item("knowledge:manage_content",
                                        "Can create Knowledge content and manage gap suggestions", null, false, false),
                                item("knowledge:draft_articles",
                                        "Can edit Knowledge content, tags, and translations", null, false, false),
                                item("knowledge:publish_articles",
                                        "Can publish, archive articles and manage Help Center settings", null, false, false),
                                item("knowledge:delete_content", "Can delete Knowledge content", null, false, false),
                                item("knowledge:manage_folders",
                                        "Can create, move and delete Knowledge folders", null, false, false),
                                item("knowledge:manage_sources",
                                        "Can manage external Knowledge sources (Website, GitHub, PDF...)", null, false, false),
                                item("knowledge:view_analytics",
                                        "Can view Knowledge content performance analytics", null, false, true),
                                item("knowledge:saved_views",
                                        "Can create and delete Knowledge saved views", null, false, false)))
                        .build(),

                // 6. Fin AI Agent
                ModulePermissionSchemaDto.builder()
                        .key("automation")
                        .name("Fin AI Agent")
                        .description("Configure Fin AI Agent instructions, releases and API/MCP tools")
                        .icon("zap")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                item("automation:view_settings",
                                        "Can view Fin AI settings and API/MCP tools", null, false, true),
                                item("automation:manage_agent",
                                        "Can edit Fin AI instructions, policies, handoff, tests, and API/MCP tools",
                                        null, true, false),
                                item("automation:release_agent",
                                        "Can release, disable or roll back Fin AI", null, true, false),
                                item("automation:view_quality",
                                        "Can inspect Fin AI quality and response traces", null, true, true)))
                        .build(),

                // 7. Outbound
                ModulePermissionSchemaDto.builder()
                        .key("outbound")
                        .name("Outbound")
                        .description("Proactive messaging and email campaigns")
                        .icon("send")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                item("outbound:bulk_message",
                                        "Can create, edit and send Outbound campaigns", null, false, false),
                                item("outbound:send_emails",
                                        "Can send outbound emails from custom addresses", null, true, false),
                                item("outbound:export_data",
                                        "Can export Outbound campaign recipients (CSV)", null, false, false)))
                        .build(),

                // 10. Inbox
                ModulePermissionSchemaDto.builder()
                        .key("inbox")
                        .name("Inbox")
                        .description("Manage conversations, routing, macros, tickets and SLA settings")
                        .icon("inbox")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                // Category: Conversations
                                item("inbox:view_service_queue",
                                        "Can view Service Queue (Unassigned, Needs input, Escalated, Tickets)",
                                        "Conversations", false, true),
                                item("inbox:view_management",
                                        "Can view Management dashboard (SLA Warning, Resolved & Archived, Spam & Trash)",
                                        "Conversations", false, true),
                                item("inbox:view_team_inboxes", "Show Team Inboxes in sidebar",
                                        "Conversations", false, true),
                                item("inbox:reply_conversations",
                                        "Can reply to customer conversations", "Conversations", false, false),
                                item("inbox:reassign_ownership",
                                        "Can reassign conversations and edit lead or user ownership", "Conversations",
                                        false, false),
                                item("inbox:remove_sla", "Can remove SLA from conversations",
                                        "Conversations", false, false),
                                item("inbox:change_ticket_type", "Can change ticket type",
                                        "Conversations", false, false),
                                item("inbox:delete_tickets", "Can delete tickets", "Conversations",
                                        false, false),
                                item("inbox:edit_notes", "Can add and edit customer notes",
                                        "Conversations", false, true),

                                // Category: Workload Management
                                item("inbox:workload_manage",
                                        "Can manage Balanced assignment and Workload management", "Workload Management",
                                        false, false),
                                item("inbox:round_robin", "Can manage Round Robin assignment",
                                        "Workload Management", false, false),
                                item("inbox:manage_rules",
                                        "Can manage Email Auto-reply Rules & Templates", "Workload Management", false, false),
                                item("inbox:manage_tickets_slas",
                                        "Can manage Ticket types & SLA policies", "Workload Management", false, false),

                                // Category: Macros
                                item("inbox:manage_shared_macros", "Can manage shared Macros",
                                        "Macros", false, false),
                                item("inbox:create_macros", "Can create Macros", "Macros", true, false),
                                item("inbox:edit_macros", "Can edit Macros", "Macros", true, false),
                                item("inbox:delete_macros", "Can delete Macros", "Macros", true, false),
                                item("inbox:personal_macros", "Can use personal macros", "Macros",
                                        false, false)))
                        .build(),

                // 11. Reports
                ModulePermissionSchemaDto.builder()
                        .key("reports")
                        .name("Reports")
                        .description("View and export analytics reports")
                        .icon("bar-chart")
                        .controlType("CHECKBOX_LIST")
                        .permissions(List.of(
                                item("reports:access", "Can access Reports", null, false, true),
                                item("reports:export_csv", "Can export CSV", null, true, false)
                        ))
                        .build());
    }
}
