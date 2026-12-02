import type {
  AutoReplyScopeType,
  AutoReplyTriggerType,
  AutoReplySendPolicy,
  EmailAutoReplyRule,
} from "@/services/email-auto-reply.service";

/* ── Drawer Props ── */
export interface AutoReplyDrawerProps {
  open: boolean;
  onClose: () => void;
  tenantId: string;
  autoReplyEnabled?: boolean;
  inline?: boolean;
}

export type ActiveRuleStatusFilter = "ALL" | "ENABLED" | "DISABLED";

export interface HolidayCondition {
  date?: string;
  startDate: string;
  endDate: string;
  name: string;
}

export interface HolidayConditions {
  timezone?: string;
  holidays?: HolidayCondition[];
  [key: string]: unknown;
}

/* ── Rule List Panel Props ── */
export interface RuleListPanelProps {
  rules: EmailAutoReplyRule[];
  loading: boolean;
  loadingMore: boolean;
  search: string;
  filtered: EmailAutoReplyRule[];
  activeStatus: ActiveRuleStatusFilter;
  totalItems: number;
  hasNext: boolean;
  selectedId?: string;
  compact?: boolean;
  togglingId?: string | null;
  onSearchChange: (q: string) => void;
  onStatusChange: (status: ActiveRuleStatusFilter) => void;
  onLoadMore: () => void;
  onEdit: (rule: EmailAutoReplyRule) => void;
  onToggle: (rule: EmailAutoReplyRule) => void;
  onDelete: (rule: EmailAutoReplyRule) => void;
  onCreate: () => void;
}

/* ── Rule Form Panel Props ── */
export interface RuleFormPanelProps {
  selectedRule: EmailAutoReplyRule | null;
  form: FormState;
  saving: boolean;
  onFormChange: (patch: Partial<FormState>) => void;
  onSave: () => void;
  onClose: () => void;
  onDelete?: (rule: EmailAutoReplyRule) => void;
  tenantId: string;
}

/* ── Delete Modal Props ── */
export interface RuleDeleteConfirmModalProps {
  ruleName: string;
  onConfirm: () => Promise<void>;
  onCancel: () => void;
}

/* ── Internal Form State ── */
export interface FormState {
  name: string;
  enabled: boolean;
  scopeType: AutoReplyScopeType;
  inboxId: string;
  channelId: string;
  triggerType: AutoReplyTriggerType;
  templateId: string;
  sendPolicy: AutoReplySendPolicy;
  cooldownMinutes: number;
  priority: number;
  conditions: Record<string, unknown>;
}

/* ── Generic option shape used by Radio/Select components ── */
export interface SelectOption<T extends string> {
  value: T;
  label: string;
  desc: string;
}
