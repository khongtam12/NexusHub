import type { EmailTemplatePayload, EmailTemplateType } from "@/services/email-template.service";

/**
 * Per-type visual identity:
 * - label   : display name
 * - icon    : lucide icon name (imported where needed)
 * - accent  : vivid hex used for the 3-px top strip and glow
 * - color   : badge bg/text/border classes (uses the accent at low opacity)
 * - dot     : solid dot class for small indicators
 */
export const TYPE_META: Record<
    EmailTemplateType,
    { label: string; icon: string; accent: string; color: string; dot: string }
> = {
    AUTO_REPLY: {
        label: "Auto Reply",
        icon: "Zap",
        accent: "#FF6B35",
        color: " text-[#FF8C5A] border border-[#FF6B35]/25",
        dot: "bg-[#FF6B35]",
    },
    MANUAL_REPLY: {
        label: "Manual Reply",
        icon: "MessageSquare",
        accent: "#4C9BE8",
        color: " text-[#6FB3F5] border border-[#4C9BE8]/25",
        dot: "bg-[#4C9BE8]",
    },
    CLOSED_CONVERSATION: {
        label: "Closed Conv",
        icon: "CheckCircle2",
        accent: "#9B72CF",
        color: " text-[#B899E8] border border-[#9B72CF]/25",
        dot: "bg-[#9B72CF]",
    },
    HOLIDAY: {
        label: "Holiday",
        icon: "Palmtree",
        accent: "#2EC4B6",
        color: " text-[#4DD9CC] border border-[#2EC4B6]/25",
        dot: "bg-[#2EC4B6]",
    },
    HIGH_VOLUME: {
        label: "High Volume",
        icon: "Flame",
        accent: "#F72585",
        color: " text-[#FF5CA8] border border-[#F72585]/25",
        dot: "bg-[#F72585]",
    },
    CUSTOM: {
        label: "Custom",
        icon: "Wrench",
        accent: "#7B8FA1",
        color: " text-[#9AAFC4] border border-[#7B8FA1]/25",
        dot: "bg-[#7B8FA1]",
    },
};

export const LANGUAGES = [
    { code: "en", label: "English" },
    { code: "vi", label: "Vietnamese" },
    { code: "fr", label: "French" },
    { code: "de", label: "German" },
    { code: "es", label: "Spanish" },
    { code: "ja", label: "Japanese" },
    { code: "zh", label: "Chinese" },
    { code: "ko", label: "Korean" },
    { code: "ar", label: "Arabic" },
];

export const SAMPLE_VARIABLES: Record<string, string> = {
    customer_name: "John Doe",
    customer_email: "john@example.com",
    inbox_name: "Support",
    workspace_name: "NexusHub",
    mailbox_email: "support@nexushub.io",
    response_time: "24 hours",
};

export const VARIABLE_CHIPS = Object.keys(SAMPLE_VARIABLES);

export const DEFAULT_TEMPLATE: Omit<EmailTemplatePayload, "tenantId"> = {
    name: "",
    description: "",
    templateType: "AUTO_REPLY",
    language: "en",
    subject: "We received your message",
    bodyHtml:
        "<p>Hi {{customer_name}},</p><p>Thanks for contacting {{workspace_name}}. Our {{inbox_name}} team will reply soon.</p>",
    bodyText:
        "Hi {{customer_name}},\n\nThanks for contacting {{workspace_name}}. Our {{inbox_name}} team will reply soon.",
    active: true,
};

export function interpolate(text: string): string {
    return text.replace(/\{\{(\w+)\}\}/g, (_, key) => SAMPLE_VARIABLES[key] ?? `{{${key}}}`);
}
