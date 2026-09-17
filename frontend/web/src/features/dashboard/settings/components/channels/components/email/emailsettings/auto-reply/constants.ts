import type {
  AutoReplyScopeType,
  AutoReplyTriggerType,
  AutoReplySendPolicy,
} from "@/services/email-auto-reply.service";
import type { FormState, SelectOption } from "./types";

export const DEFAULT_TIMEZONE =
  typeof Intl !== "undefined"
    ? Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC"
    : "UTC";

/* ── MVP defaults ── */
export const DEFAULT_FORM: FormState = {
  name: "",
  enabled: true,
  scopeType: "INBOX",
  inboxId: "",
  channelId: "",
  triggerType: "ALWAYS",
  templateId: "",
  sendPolicy: "ONCE_PER_CONVERSATION",
  cooldownMinutes: 30,
  priority: 100,
  conditions: {
    timezone: DEFAULT_TIMEZONE,
    holidays: [],
  },
};

/* ── Scope options ── */
export const SCOPE_OPTIONS: SelectOption<AutoReplyScopeType>[] = [
  {
    value: "WORKSPACE",
    label: "Workspace default",
    desc: "Apply to all inboxes across the workspace",
  },
  {
    value: "INBOX",
    label: "Inbox",
    desc: "Applies to a specific team inbox only",
  },
  {
    value: "CHANNEL",
    label: "Channel",
    desc: "Applies to a specific email channel only",
  },
];

/* ── Trigger options ── */
export const TRIGGER_OPTIONS: SelectOption<AutoReplyTriggerType>[] = [
  {
    value: "ALWAYS",
    label: "Always",
    desc: "Send for every inbound email received",
  },
  {
    value: "FIRST_MESSAGE_ONLY",
    label: "First message only",
    desc: "Only when a customer contacts you for the first time",
  },
  {
    value: "OUTSIDE_OFFICE_HOURS",
    label: "Outside office hours",
    desc: "Only when your team is outside working hours",
  },
  {
    value: "HOLIDAY",
    label: "Holiday",
    desc: "Only during configured workspace holidays",
  },

];

/* ── Send policy options ── */
export const POLICY_OPTIONS: SelectOption<AutoReplySendPolicy>[] = [
  {
    value: "ONCE_PER_CONVERSATION",
    label: "Once per conversation",
    desc: "Send only once per conversation thread",
  },
  {
    value: "ONCE_PER_CUSTOMER_PER_DAY",
    label: "Once per customer per day",
    desc: "Maximum one auto reply per customer per 24 hours",
  },
  {
    value: "COOLDOWN",
    label: "Cooldown",
    desc: "Wait a set number of minutes before sending again",
  },
  {
    value: "EVERY_INBOUND",
    label: "Every inbound",
    desc: "Send an auto reply for every incoming message",
  },
];
