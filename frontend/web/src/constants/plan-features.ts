export const PLAN_FEATURES = {
  coreInbox: "CORE_INBOX",
  finAiAgent: "FIN_AI_AGENT",
  knowledgeBase: "KNOWLEDGE_BASE",
  publicHelpCenter: "PUBLIC_HELP_CENTER",
  reporting: "REPORTING",
  outbound: "OUTBOUND",
  contactManagement: "CONTACT_MANAGEMENT",
  multipleTeamInboxes: "MULTIPLE_TEAM_INBOXES",
  roundRobinAssignment: "ROUND_ROBIN_ASSIGNMENT",
  balancedAssignment: "BALANCED_ASSIGNMENT",
  officeHours: "OFFICE_HOURS",
  assignmentLimits: "ASSIGNMENT_LIMITS",
  workflowsPrivateHelpCenter: "WORKFLOWS_PRIVATE_HC",
  skillBasedRouting: "SKILL_BASED_ROUTING",
  slaPolicies: "SLA_POLICIES",
  multibrand: "MULTIBRAND",
  ssoHipaa: "SSO_HIPAA",
} as const;

export type PlanFeatureKey = (typeof PLAN_FEATURES)[keyof typeof PLAN_FEATURES];

export const PLAN_FEATURE_LABELS: Record<string, string> = {
  CORE_INBOX: "Team inbox",
  FIN_AI_AGENT: "Fin AI Agent",
  KNOWLEDGE_BASE: "Knowledge base",
  PUBLIC_HELP_CENTER: "Public Help Center",
  REPORTING: "Reports",
  OUTBOUND: "Outbound messaging",
  CONTACT_MANAGEMENT: "Contacts and companies",
  MULTIPLE_TEAM_INBOXES: "Multiple team inboxes",
  ROUND_ROBIN_ASSIGNMENT: "Round-robin assignment",
  BALANCED_ASSIGNMENT: "Balanced workload assignment",
  OFFICE_HOURS: "Office hours",
  ASSIGNMENT_LIMITS: "Assignment limits",
  WORKFLOWS_PRIVATE_HC: "Workflows and private Help Center",
  SKILL_BASED_ROUTING: "Skill-based routing",
  SLA_POLICIES: "SLA policies",
  MULTIBRAND: "Multiple brands",
  SSO_HIPAA: "SSO and compliance controls",
  MAX_AGENTS: "Active teammates",
  MAX_CHANNELS: "Connected channels",
  MAX_TEAM_INBOXES: "Team inboxes",
  MAX_BRANDS: "Brands",
  MAX_KB_SIZE_MB: "Knowledge storage",
};

export interface PlanTierConfig {
  subtitle: string;
  isPopular?: boolean;
  inheritedFrom?: string;
  curatedFeatures: Array<{ key: string; label: string; isHighlight?: boolean }>;
}

export interface PlanFeatureModuleItem {
  key: PlanFeatureKey;
  label: string;
  hint: string;
  isPageAccess?: boolean;
}

export interface PlanFeatureModuleGroup {
  id: string;
  title: string;
  description: string;
  pageFeatureKey?: PlanFeatureKey;
  pageLabel?: string;
  items: PlanFeatureModuleItem[];
}

export const PLAN_FEATURE_MODULES: PlanFeatureModuleGroup[] = [
  {
    id: "inbox-routing",
    title: "Inbox & Conversation Routing",
    description: "Manage customer conversations and automate how chats are assigned to teammates.",
    pageFeatureKey: PLAN_FEATURES.coreInbox,
    pageLabel: "Inbox page",
    items: [
      {
        key: PLAN_FEATURES.multipleTeamInboxes,
        label: "Multiple team inboxes",
        hint: "Separate queues for different departments or teams",
      },
      {
        key: PLAN_FEATURES.roundRobinAssignment,
        label: "Round-robin assignment",
        hint: "Distribute incoming chats evenly in rotation",
      },
      {
        key: PLAN_FEATURES.balancedAssignment,
        label: "Balanced workload assignment",
        hint: "Route conversations based on active teammate capacity",
      },
      {
        key: PLAN_FEATURES.assignmentLimits,
        label: "Assignment limits",
        hint: "Cap maximum open conversations per teammate",
      },
      {
        key: PLAN_FEATURES.officeHours,
        label: "Office hours",
        hint: "Set working schedules and automated away replies",
      },
      {
        key: PLAN_FEATURES.slaPolicies,
        label: "SLA policies",
        hint: "Track first-response and resolution time targets",
      },
      {
        key: PLAN_FEATURES.skillBasedRouting,
        label: "Skill-based routing",
        hint: "Match conversations to teammates by language or expertise",
      },
    ],
  },
  {
    id: "knowledge-help-center",
    title: "Knowledge Base & Help Center",
    description: "Organize support articles for your customers, teammates, and AI agent.",
    pageFeatureKey: PLAN_FEATURES.knowledgeBase,
    pageLabel: "Knowledge page",
    items: [
      {
        key: PLAN_FEATURES.publicHelpCenter,
        label: "Public Help Center",
        hint: "Self-service help portal accessible to customers",
      },
      {
        key: PLAN_FEATURES.workflowsPrivateHelpCenter,
        label: "Workflows & private Help Center",
        hint: "Internal-only documentation and automated support flows",
      },
    ],
  },
  {
    id: "ai-outbound",
    title: "AI Agent & Outbound Messaging",
    description: "Access dedicated workspace pages for AI automation and proactive outreach.",
    items: [
      {
        key: PLAN_FEATURES.finAiAgent,
        label: "Fin AI Agent page",
        hint: "Automated instant replies powered by your knowledge base",
        isPageAccess: true,
      },
      {
        key: PLAN_FEATURES.outbound,
        label: "Outbound messaging page",
        hint: "Send targeted announcements and proactive campaigns",
        isPageAccess: true,
      },
    ],
  },
  {
    id: "crm-analytics",
    title: "Contacts, Companies & Reports",
    description: "Access customer records and workspace performance analytics pages.",
    items: [
      {
        key: PLAN_FEATURES.contactManagement,
        label: "Contacts & Companies pages",
        hint: "View and segment customer profiles and organization data",
        isPageAccess: true,
      },
      {
        key: PLAN_FEATURES.reporting,
        label: "Reports page",
        hint: "Track conversation volume, response times, and team output",
        isPageAccess: true,
      },
    ],
  },
  {
    id: "governance-security",
    title: "Workspace Administration & Security",
    description: "Advanced brand management and compliance settings.",
    items: [
      {
        key: PLAN_FEATURES.multibrand,
        label: "Multiple brands",
        hint: "Run separate brand identities and widgets in one workspace",
      },
      {
        key: PLAN_FEATURES.ssoHipaa,
        label: "SSO & compliance controls",
        hint: "Enterprise Single Sign-On and security governance",
      },
    ],
  },
];

export const PLAN_TIER_CONFIGS: Record<string, PlanTierConfig> = {
  ESSENTIAL: {
    subtitle: "Core support tools for small teams getting started",
    curatedFeatures: [
      { key: "CORE_INBOX", label: "Shared team inbox" },
      { key: "FIN_AI_AGENT", label: "Fin AI Agent & automated replies" },
      { key: "KNOWLEDGE_BASE", label: "Knowledge base & Help Center" },
      { key: "CONTACT_MANAGEMENT", label: "Contact and company management" },
      { key: "REPORTING", label: "Basic performance reports" },
    ],
  },
  ADVANCED: {
    subtitle: "Automation and routing for growing operations",
    isPopular: true,
    inheritedFrom: "Essential",
    curatedFeatures: [
      { key: "OUTBOUND", label: "Outbound messaging campaigns", isHighlight: true },
      { key: "SLA_POLICIES", label: "SLA policies & target tracking", isHighlight: true },
      { key: "ROUND_ROBIN_ASSIGNMENT", label: "Round-robin & balanced workload assignment" },
      { key: "OFFICE_HOURS", label: "Custom office hours & away rules" },
      { key: "WORKFLOWS_PRIVATE_HC", label: "Workflows & private internal Help Center" },
    ],
  },
  EXPERT: {
    subtitle: "Advanced routing, governance and scale for larger teams",
    inheritedFrom: "Advanced",
    curatedFeatures: [
      { key: "SKILL_BASED_ROUTING", label: "Skill-based conversation routing", isHighlight: true },
      { key: "MULTIBRAND", label: "Unlimited brands & dedicated portals", isHighlight: true },
      { key: "SSO_HIPAA", label: "Enterprise SSO & compliance controls", isHighlight: true },
      { key: "MULTIPLE_TEAM_INBOXES", label: "Unlimited team inboxes & 100 teammates" },
      { key: "MAX_KB_SIZE_MB", label: "10 GB Knowledge base storage" },
    ],
  },
};

export function formatQuotaHuman(
  key: string,
  quota?: { limit: number | null; unlimited: boolean; unit?: string } | null,
): string {
  if (!quota) return "—";
  if (quota.unlimited) return "Unlimited";
  const limit = quota.limit;
  if (limit == null) return "N/A";

  switch (key) {
    case "MAX_TEAM_INBOXES":
      return limit === 1 ? "1 team inbox" : `${limit} team inboxes`;
    case "MAX_AGENTS":
      return limit === 1 ? "1 teammate" : `${limit} teammates`;
    case "MAX_BRANDS":
      return limit === 1 ? "1 brand" : `${limit} brands`;
    case "MAX_CHANNELS":
      return limit === 1 ? "1 channel" : `${limit} channels`;
    case "MAX_KB_SIZE_MB":
      if (limit >= 1024) {
        const gb = limit / 1024;
        return `${Number.isInteger(gb) ? gb : gb.toFixed(1)} GB`;
      }
      return `${limit} MB`;
    default:
      if (quota.unit && quota.unit !== "COUNT") {
        return `${limit} ${quota.unit.toLowerCase()}`;
      }
      return `${limit}`;
  }
}

export function formatQuotaMetric(
  key: string,
  quota?: { limit: number | null; unlimited: boolean; unit?: string } | null,
): { label: string; value: string } {
  const label = PLAN_FEATURE_LABELS[key] ?? key.replace(/^MAX_/, "").replaceAll("_", " ");
  return {
    label,
    value: formatQuotaHuman(key, quota),
  };
}

export const PLAN_UPGRADE_REQUIRED_EVENT = "plan-upgrade-required";

export const SETTINGS_TAB_FEATURES: Record<string, PlanFeatureKey> = {
  hours: PLAN_FEATURES.officeHours,
  slas: PLAN_FEATURES.slaPolicies,
};

const ROUTE_PLAN_FEATURES: Array<{ prefix: string; feature: PlanFeatureKey }> = [
  { prefix: "/dashboard/knowledge/help-center", feature: PLAN_FEATURES.publicHelpCenter },
  { prefix: "/dashboard/ai-agent", feature: PLAN_FEATURES.finAiAgent },
  { prefix: "/dashboard/knowledge", feature: PLAN_FEATURES.knowledgeBase },
  { prefix: "/dashboard/reports", feature: PLAN_FEATURES.reporting },
  { prefix: "/dashboard/outbound", feature: PLAN_FEATURES.outbound },
  { prefix: "/dashboard/companies", feature: PLAN_FEATURES.contactManagement },
  { prefix: "/dashboard/contacts", feature: PLAN_FEATURES.contactManagement },
  { prefix: "/dashboard/inbox", feature: PLAN_FEATURES.coreInbox },
];

export function planFeatureForRoute(pathname: string): PlanFeatureKey | null {
  return ROUTE_PLAN_FEATURES
    .filter(({ prefix }) => pathname === prefix || pathname.startsWith(`${prefix}/`))
    .sort((a, b) => b.prefix.length - a.prefix.length)[0]?.feature ?? null;
}
