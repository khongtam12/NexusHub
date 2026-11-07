import { InboxCategory } from "../types/inbox.types";

export interface SidebarNavItemConfig {
    id: string;
    label: string;
    category: InboxCategory;
    countKey?: string;
    permission: string;
    icon?: string;
    badgeColor?: string;
    comingSoon?: boolean;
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
                category: { kind: "preset", id: "assigned_to_me" },
                countKey: "assignedToMe",
                permission: "inbox:view_assigned_to_me",
                badgeColor: "bg-indigo-500/20 text-indigo-300 border border-indigo-500/30",
            },
            {
                id: "Mentions",
                label: "Mentions",
                category: { kind: "preset", id: "mentions" },
                countKey: "mentions",
                permission: "inbox:view_assigned_to_me",
            },
            {
                id: "Created by you",
                label: "Created by you",
                category: { kind: "preset", id: "created_by_you" },
                comingSoon: true,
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
                category: { kind: "preset", id: "unassigned" },
                countKey: "unassigned",
                permission: "inbox:view_service_queue",
                badgeColor: "bg-amber-500/20 text-amber-300 border border-amber-500/30",
            },
            {
                id: "Needs teammate input",
                label: "Needs teammate input",
                category: { kind: "preset", id: "needs_teammate_input" },
                comingSoon: true,
                countKey: "needsInput",
                permission: "inbox:view_service_queue",
            },
            {
                id: "Escalated & Handoff",
                label: "Escalated & Handoff",
                category: { kind: "preset", id: "escalated_handoff" },
                comingSoon: true,
                countKey: "escalated",
                permission: "inbox:view_service_queue",
            },
            {
                id: "Tickets",
                label: "Tickets",
                category: { kind: "preset", id: "tickets" },
                countKey: "tickets",
                permission: "inbox:view_service_queue",
                icon: "🎟️",
            },
            {
                id: "Pending",
                label: "Pending & Snoozed",
                category: { kind: "preset", id: "pending_snoozed" },
                comingSoon: true,
                countKey: "pending",
                permission: "inbox:view_service_queue",
            },
        ],
    },
    // NHÓM 3: PHÂN LOẠI KÊNH (VIEWS)
    {
        key: "views",
        title: "Views",
        permission: "inbox:view_assigned_to_me",
        items: [
            { id: "Messenger", label: "Messenger", category: { kind: "preset", id: "messenger" }, countKey: "messenger", icon: "💬", permission: "inbox:view_assigned_to_me" },
            { id: "Email", label: "Email", category: { kind: "preset", id: "email" }, countKey: "email", icon: "✉️", permission: "inbox:view_assigned_to_me" },
            { id: "WhatsApp", label: "WhatsApp & Social", category: { kind: "preset", id: "whatsapp" }, countKey: "whatsapp", icon: "📞", permission: "inbox:view_assigned_to_me" },
            { id: "Phone", label: "Phone & SMS", category: { kind: "preset", id: "phone" }, countKey: "phone", comingSoon: true, icon: "📱", permission: "inbox:view_assigned_to_me" },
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
                category: { kind: "preset", id: "all_conversations" },
                countKey: "allConversations",
                permission: "inbox:view_management",
            },
            {
                id: "SLA Warning",
                label: "SLA Warning",
                category: { kind: "preset", id: "sla_warning" },
                countKey: "slaWarning",
                permission: "inbox:view_management",
                icon: "⚠️",
                badgeColor: "bg-rose-500/20 text-rose-300 border border-rose-500/30 animate-pulse shadow-sm shadow-rose-500/20",
            },
            {
                id: "Resolved",
                label: "Resolved & Archived",
                category: { kind: "preset", id: "resolved" },
                countKey: "resolved",
                permission: "inbox:view_management",
            },
            {
                id: "Spam",
                label: "Spam & Trash",
                category: { kind: "preset", id: "spam" },
                countKey: "spam",
                permission: "inbox:view_management",
            },
        ],
    },
];
