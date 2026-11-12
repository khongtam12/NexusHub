package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto.OptionDto;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto.PermissionItemDto;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PermissionRegistry {

    public List<ModulePermissionSchemaDto> getAllModuleSchemas() {
        return List.of(
            // 1. Copilot
            ModulePermissionSchemaDto.builder()
                .key("copilot")
                .name("Copilot")
                .description("Quyền sử dụng trợ lý AI Copilot")
                .icon("bot")
                .controlType("BOOLEAN")
                .options(List.of(
                    new OptionDto("OFF", "Off"),
                    new OptionDto("INCLUDED_USAGE", "Included usage"),
                    new OptionDto("UNLIMITED_USAGE", "Unlimited usage • +$35/mo Free during trial")
                ))
                .build(),

            // 2. Conversation access
            ModulePermissionSchemaDto.builder()
                .key("conversation_access")
                .name("Conversation access")
                .description("Phạm vi truy cập các cuộc hội thoại")
                .icon("inbox")
                .controlType("SCOPE_SELECT")
                .options(List.of(
                    new OptionDto("ALL_CONVERSATIONS", "All conversations"),
                    new OptionDto("ASSIGNED_TO_THEM_ONLY", "Conversations assigned to them only"),
                    new OptionDto("ASSIGNED_TO_THEIR_TEAMS_ONLY", "Conversations assigned to their teams only"),
                    new OptionDto("ALL_EXCEPT_ASSIGNED_TO", "All conversations except assigned to"),
                    new OptionDto("MENTIONS_OR_URL_ONLY", "Conversations accessed via @ mentions or URL links only")
                ))
                .build(),

            // 3. Settings
            ModulePermissionSchemaDto.builder()
                .key("settings")
                .name("Settings")
                .description("Cài đặt chung và quản lý hệ thống")
                .icon("settings")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    PermissionItemDto.builder().key("settings:general").label("Can manage general and security settings").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:teammates").label("Can manage teammates, seats and permissions").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:profile_own").label("Can edit own profile").indented(false).liteAllowed(true).build(),
                    PermissionItemDto.builder().key("settings:profile_others").label("Can edit other teammates' profiles").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:teams").label("Can manage teams").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:status").label("Can change status").indented(false).liteAllowed(true).build(),
                    PermissionItemDto.builder().key("settings:messenger").label("Can manage Messenger settings").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:billing").label("Can manage Billing settings").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:usage_alerts").label("Can manage usage alerts").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:hard_limits").label("Can manage hard limits").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:delete_workspace").label("Can permanently delete the workspace").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:proactive_support").label("Can manage Proactive Support settings").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("settings:sender_domain").label("Can edit sender domain").indented(false).liteAllowed(false).build()
                ))
                .build(),

            // 4. Data and security
            ModulePermissionSchemaDto.builder()
                .key("data_security")
                .name("Data and security")
                .description("Bảo mật dữ liệu Workspace và thông tin người dùng")
                .icon("lock")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    PermissionItemDto.builder().key("data:workspace").label("Can manage workspace data").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("data:access_lists").label("Can access people, companies, and account lists").indented(false).liteAllowed(true).build(),
                    PermissionItemDto.builder().key("data:profiles").label("Can access lead and user profile pages").indented(false).liteAllowed(true).build(),
                    PermissionItemDto.builder().key("data:export").label("Can export Lead, User, Company data").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("data:import").label("Can import contacts, companies and tickets").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("data:tags").label("Can manage tags").indented(false).liteAllowed(false).build(),
                    PermissionItemDto.builder().key("data:team_details").label("Can view all teammate and team details").indented(false).liteAllowed(true).build()
                ))
                .build(),

            // 5. Apps and Integrations
            ModulePermissionSchemaDto.builder()
                .key("apps_integrations")
                .name("Apps and Integrations")
                .description("Tích hợp ứng dụng và Connector")
                .icon("apps")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("apps:dev_hub", "Can access Developer Hub", null, false),
                    new PermissionItemDto("apps:install_delete", "Can install, configure and delete apps", null, false),
                    new PermissionItemDto("apps:trigger_connectors", "Can trigger data connector actions", null, false)
                ))
                .build(),

            // 6. Knowledge
            ModulePermissionSchemaDto.builder()
                .key("knowledge")
                .name("Knowledge")
                .description("Quản lý cơ sở tri thức Help Center")
                .icon("book")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("knowledge:manage_content", "Can create and manage content in Knowledge", null, false),
                    new PermissionItemDto("knowledge:draft_articles", "Can create and update draft Help Center articles", null, false),
                    new PermissionItemDto("knowledge:publish_articles", "Can manage and publish Help Center articles", null, true), // Child Indent
                    new PermissionItemDto("knowledge:delete_content", "Can delete Knowledge content", null, true), // Child Indent
                    new PermissionItemDto("knowledge:manage_folders", "Can create, move and delete Knowledge folders", null, false),
                    new PermissionItemDto("knowledge:manage_sources", "Can manage external Knowledge sources (Confluence, Notion, PDF...)", null, false),
                    new PermissionItemDto("knowledge:view_analytics", "Can view Knowledge content performance analytics", null, false),
                    new PermissionItemDto("knowledge:saved_views", "Can manage saved views for Help Center articles", null, false)
                ))
                .build(),

            // 7. Automation
            ModulePermissionSchemaDto.builder()
                .key("automation")
                .name("Automation")
                .description("Cấu hình tự động hóa và Workflows")
                .icon("zap")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("automation:view_settings", "Can view Fin and Automation settings", null, false),
                    new PermissionItemDto("automation:manage_agent", "Can edit Fin prompts, policies, handoff and tests", null, false),
                    new PermissionItemDto("automation:release_agent", "Can release, disable or roll back Fin AI", null, false),
                    new PermissionItemDto("automation:view_quality", "Can inspect Fin AI quality and response traces", null, false),
                    new PermissionItemDto("automation:manage_workflows", "Can manage Automation settings and inbound Workflows", null, false),
                    new PermissionItemDto("automation:outbound_workflows", "Can manage outbound Workflows", null, false)
                ))
                .build(),

            // 8. Operator
            ModulePermissionSchemaDto.builder()
                .key("operator")
                .name("Operator")
                .description("Truy cập Fin Operator Bot")
                .icon("bot")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("operator:access_fin", "Can access Fin Operator", null, false)
                ))
                .build(),

            // 9. Outbound
            ModulePermissionSchemaDto.builder()
                .key("outbound")
                .name("Outbound")
                .description("Chiến dịch gửi tin nhắn & email chủ động")
                .icon("send")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("outbound:bulk_message", "Can bulk message visitors, leads and users", null, false),
                    new PermissionItemDto("outbound:publish_news", "Can publish News", null, false),
                    new PermissionItemDto("outbound:send_emails", "Can send outbound emails from custom addresses", null, false),
                    new PermissionItemDto("outbound:export_data", "Can export Proactive Support data", null, false),
                    new PermissionItemDto("outbound:tours", "Can set Product Tours, Tooltips and Checklists live", null, false),
                    new PermissionItemDto("outbound:surveys_live", "Can set Surveys live", null, false),
                    new PermissionItemDto("outbound:surveys_data", "Can manage Surveys data", null, false)
                ))
                .build(),

            // 10. Inbox
            ModulePermissionSchemaDto.builder()
                .key("inbox")
                .name("Inbox")
                .description("Quản lý các cuộc hội thoại, phân công và cài đặt hòm thư")
                .icon("inbox")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                        // Trong danh mục Conversations của module inbox:
                        new PermissionItemDto("inbox:view_service_queue", "Can view Service Queue (Unassigned, Pending...)", "Conversations", false),
                        new PermissionItemDto("inbox:view_management", "Can view Management dashboard (All conversations, SLA Warning...)", "Conversations", false),
                        new PermissionItemDto("inbox:view_team_inboxes", "Can view Team Inboxes", "Conversations", false),
                        new PermissionItemDto("inbox:view_assigned_to_me", "Can view Assigned to me conversations", "Conversations", false),
                        // Category: Conversations
                    new PermissionItemDto("inbox:create_conv", "Can create conversations", "Conversations", false),
                    new PermissionItemDto("inbox:reply_conversations", "Can reply to customer conversations", "Conversations", false),
                    new PermissionItemDto("inbox:reassign_ownership", "Can reassign conversations and edit lead or user ownership", "Conversations", false),
                    new PermissionItemDto("inbox:reassign_away", "Can reassign conversations when going away", "Conversations", false),
                    new PermissionItemDto("inbox:manage_participants", "Can manage conversation participants", "Conversations", false),
                    new PermissionItemDto("inbox:merge_conv", "Can merge conversations", "Conversations", false),
                    new PermissionItemDto("inbox:undo_send_delay", "Can enable undo send delay", "Conversations", false),
                    new PermissionItemDto("inbox:delete_replies", "Can delete replies from a conversation", "Conversations", false),
                    new PermissionItemDto("inbox:delete_notes", "Can delete notes from a conversation", "Conversations", false),
                    new PermissionItemDto("inbox:remove_sla", "Can remove SLA from conversations", "Conversations", false),
                    new PermissionItemDto("inbox:export_transcripts", "Can export conversation transcripts", "Conversations", false),
                    new PermissionItemDto("inbox:change_ticket_type", "Can change ticket type", "Conversations", false),
                    new PermissionItemDto("inbox:delete_tickets", "Can delete tickets", "Conversations", false),
                    new PermissionItemDto("inbox:edit_notes", "Can edit notes", "Conversations", false),

                    // Category: Views
                    new PermissionItemDto("inbox:manage_views", "Can manage Views", "Views", false),

                    // Category: Workload Management
                    new PermissionItemDto("inbox:workload_manage", "Can manage Balanced assignment and Workload management", "Workload Management", false),
                    new PermissionItemDto("inbox:round_robin", "Can manage Round Robin assignment", "Workload Management", false),
                    new PermissionItemDto("inbox:teammate_presence", "Can manage teammate presence", "Workload Management", false),
                    new PermissionItemDto("inbox:manage_rules", "Can manage Rules", "Workload Management", false),
                    new PermissionItemDto("inbox:auto_away", "Can manage Auto Away mode", "Workload Management", false),

                    // Category: Phone
                    new PermissionItemDto("inbox:listen_calls", "Can listen on calls", "Phone", false),
                    new PermissionItemDto("inbox:delete_recordings", "Can delete call recordings", "Phone", false),

                    // Category: Macros
                    new PermissionItemDto("inbox:manage_shared_macros", "Can manage shared Macros", "Macros", false),
                    new PermissionItemDto("inbox:create_macros", "Can create Macros", "Macros", true), // Child Indent
                    new PermissionItemDto("inbox:edit_macros", "Can edit Macros", "Macros", true),   // Child Indent
                    new PermissionItemDto("inbox:delete_macros", "Can delete Macros", "Macros", true), // Child Indent
                    new PermissionItemDto("inbox:personal_macros", "Can use personal macros", "Macros", false)
                ))
                .build(),

            // 11. Reports
            ModulePermissionSchemaDto.builder()
                .key("reports")
                .name("Reports")
                .description("Xem và quản lý các báo cáo phân tích")
                .icon("bar-chart")
                .controlType("CHECKBOX_LIST")
                .permissions(List.of(
                    new PermissionItemDto("reports:access", "Can access Reports", null, false),
                    new PermissionItemDto("reports:delete", "Can delete Reports", null, true), // Child Indent
                    new PermissionItemDto("reports:create_edit_share", "Can create, edit and internally share Reports", null, true), // Child Indent
                    new PermissionItemDto("reports:download_pdfs", "Can schedule and download PDFs of Reports", null, true), // Child Indent
                    new PermissionItemDto("reports:export_csv", "Can export CSV", null, true), // Child Indent
                    new PermissionItemDto("reports:chart_drill_in", "Can access Chart drill-in", null, true), // Child Indent
                    new PermissionItemDto("reports:manage_folders", "Can manage Workspace folders", null, true) // Child Indent
                ))
                .build()
        );
    }
}
