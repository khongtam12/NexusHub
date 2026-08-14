export interface SidebarNavItemConfig {
    id: string;
    label: string;
    countKey?: string;
    permission: string;
    icon?: string;
    badgeColor?: string;
}
export interface SidebarSectionConfig {
    key: string;
    title: string;
    permission?: string;
    items: SidebarNavItemConfig[];
}

export const SIDEBAR_SECTIONS: SidebarSectionConfig[] = [
    // NHÓM 1: CÁ NHÂN (MY WORKSPACE)
    {
        key: "myWorkspace",
        title: "My Workspace",
        items: [
            {
                id: "Your inbox",
                label: "Assigned to me",
                countKey: "assignedToMe",
                permission: "inbox:view_assigned_to_me",
                badgeColor: "bg-indigo-500/20 text-indigo-300 border border-indigo-500/30",
            },
            {
                id: "Mentions",
                label: "Mentions",
                countKey: "mentions",
                permission: "inbox:view_assigned_to_me",
            },
            {
                id: "Created by you",
                label: "Created by you",
                countKey: "createdByYou",
                permission: "inbox:view_assigned_to_me",
            },
        ],
    },
    // NHÓM 2: HÀNG ĐỢI XỬ LÝ (SERVICE QUEUE)
    {
        key: "serviceQueue",
        title: "Service Queue",
        permission: "inbox:view_service_queue",
        items: [
            {
                id: "Unassigned",
                label: "Unassigned",
                countKey: "unassigned",
                permission: "inbox:view_service_queue",
                badgeColor: "bg-amber-500/20 text-amber-300 border border-amber-500/30",
            },
            {
                id: "Needs teammate input",
                label: "Needs teammate input",
                countKey: "needsInput",
                permission: "inbox:view_service_queue",
            },
            {
                id: "Escalated & Handoff",
                label: "Escalated & Handoff",
                countKey: "escalated",
                permission: "inbox:view_service_queue",
            },
            {
                id: "Pending",
                label: "Pending & Snoozed",
                countKey: "pending",
                permission: "inbox:view_service_queue",
            },
        ],
    },
    // NHÓM 3: HỌC VẤN / PHÂN LOẠI KÊNH (VIEWS)
    {
        key: "views",
        title: "Views",
        permission: "inbox:view_assigned_to_me",
        items: [
            { id: "Messenger", label: "Messenger", countKey: "messenger", icon: "💬", permission: "inbox:view_assigned_to_me" },
            { id: "Email", label: "Email", countKey: "email", icon: "✉️", permission: "inbox:view_assigned_to_me" },
            { id: "WhatsApp", label: "WhatsApp & Social", countKey: "whatsapp", icon: "👋", permission: "inbox:view_assigned_to_me" },
            { id: "Phone", label: "Phone & SMS", countKey: "phone", icon: "📱", permission: "inbox:view_assigned_to_me" },
        ],
    },
    // NHÓM 4: GIÁM SÁT & QUẢN TRỊ (MANAGEMENT)
    {
        key: "management",
        title: "Management",
        permission: "inbox:view_management",
        items: [
            {
                id: "All",
                label: "All conversations",
                countKey: "allConversations",
                permission: "inbox:view_management",
            },
            {
                id: "SLA Warning",
                label: "SLA Warning",
                countKey: "slaWarning",
                permission: "inbox:view_management",
                icon: "🚨",
                badgeColor: "bg-rose-500/20 text-rose-300 border border-rose-500/30 animate-pulse shadow-sm shadow-rose-500/20",
            },
            {
                id: "Resolved",
                label: "Resolved & Archived",
                countKey: "resolved",
                permission: "inbox:view_management",
            },
            {
                id: "Spam",
                label: "Spam & Trash",
                countKey: "spam",
                permission: "inbox:view_management",
            },
        ],
    },
];