export const PERMISSIONS = {
  inbox: {
    createConversation: "inbox:create_conv",
    viewAssigned: "inbox:view_assigned_to_me",
    viewMentions: "inbox:view_mentions",
    viewAll: "inbox:view_all_conversations",
    viewTeams: "inbox:view_team_inboxes",
    viewQueue: "inbox:view_service_queue",
    viewManagement: "inbox:view_management",
    reassignOwnership: "inbox:reassign_ownership",
    replyConversations: "inbox:reply_conversations",
    manageSharedMacros: "inbox:manage_shared_macros",
    createMacros: "inbox:create_macros",
    editMacros: "inbox:edit_macros",
    deleteMacros: "inbox:delete_macros",
    personalMacros: "inbox:personal_macros",
    removeSla: "inbox:remove_sla",
    changeTicketType: "inbox:change_ticket_type",
    deleteTickets: "inbox:delete_tickets",
    editNotes: "inbox:edit_notes",
    workloadManage: "inbox:workload_manage",
    roundRobin: "inbox:round_robin",
    manageRules: "inbox:manage_rules",
    manageTicketsSlas: "inbox:manage_tickets_slas",
  },
  knowledge: {
    manageContent: "knowledge:manage_content",
    draft: "knowledge:draft_articles",
    publish: "knowledge:publish_articles",
    deleteContent: "knowledge:delete_content",
    manageFolders: "knowledge:manage_folders",
    manageSources: "knowledge:manage_sources",
    viewAnalytics: "knowledge:view_analytics",
    savedViews: "knowledge:saved_views",
  },
  automation: {
    viewSettings: "automation:view_settings",
    manageAgent: "automation:manage_agent",
    releaseAgent: "automation:release_agent",
    viewQuality: "automation:view_quality",
  },
  reports: {
    access: "reports:access",
    exportCsv: "reports:export_csv",
  },
  data: {
    accessLists: "data:access_lists",
    tags: "data:tags",
    profiles: "data:profiles",
    workspace: "data:workspace",
    export: "data:export",
    import: "data:import",
  },
  settings: {
    general: "settings:general",
    teammates: "settings:teammates",
    teams: "settings:teams",
    messenger: "settings:messenger",
    profileOwn: "settings:profile_own",
    status: "settings:status",
    billing: "settings:billing",
    deleteWorkspace: "settings:delete_workspace",
  },
  outbound: {
    bulkMessage: "outbound:bulk_message",
    publishNews: "outbound:publish_news",
    sendEmails: "outbound:send_emails",
    exportData: "outbound:export_data",
    tours: "outbound:tours",
    surveysLive: "outbound:surveys_live",
    surveysData: "outbound:surveys_data",
  },
} as const;

type NestedValues<T> = T extends string
  ? T
  : { [K in keyof T]: NestedValues<T[K]> }[keyof T];

export type PermissionKey = NestedValues<typeof PERMISSIONS>;
