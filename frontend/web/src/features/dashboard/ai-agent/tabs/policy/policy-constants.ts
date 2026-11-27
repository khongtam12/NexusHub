import type { PolicyRule } from "@/services/fin-ai-test-lab.service";

export type PolicyAction = PolicyRule["action"];

export interface PolicyActionDefinition {
  action: PolicyAction;
  label: string;
  shortLabel: string;
  description: string;
  result: string;
  stage: PolicyRule["stage"];
  priority: number;
}

export const POLICY_ACTIONS: Record<PolicyAction, PolicyActionDefinition> = {
  FORCE_HANDOFF: {
    action: "FORCE_HANDOFF",
    label: "Transfer to a teammate",
    shortLabel: "Transfer",
    description: "Use this when a person should take over the conversation.",
    result: "The AI stops and sends the conversation to your support team.",
    stage: "PRE",
    priority: 100,
  },
  BLOCK: {
    action: "BLOCK",
    label: "Do not let the AI answer",
    shortLabel: "Do not answer",
    description:
      "Use this for requests the AI must refuse or must never handle.",
    result: "The AI stops before preparing an answer.",
    stage: "PRE",
    priority: 90,
  },
  REDACT: {
    action: "REDACT",
    label: "Protect sensitive information",
    shortLabel: "Protect data",
    description:
      "Use this when an AI draft may contain credentials or private data.",
    result:
      "The draft is not sent and the conversation is transferred for review.",
    stage: "POST",
    priority: 80,
  },
};

let draftRuleSequence = 0;

export function emptyRule(action: PolicyAction = "FORCE_HANDOFF"): PolicyRule {
  draftRuleSequence += 1;
  const definition = POLICY_ACTIONS[action];
  return {
    code: `policy-${draftRuleSequence}`,
    name: "",
    description: "",
    stage: definition.stage,
    action,
    phrases: [],
    priority: definition.priority,
    enabled: true,
  };
}

export function patchForPolicyAction(
  action: PolicyAction,
): Partial<PolicyRule> {
  const definition = POLICY_ACTIONS[action];
  return { action, stage: definition.stage, priority: definition.priority };
}
const FRIENDLY_POLICY_NAMES: Record<string, string> = {
  otp_pin_redact_post: "Sensitive security codes (OTP, PIN, CVV)",
  "otp-pin-redact-post": "Sensitive security codes (OTP, PIN, CVV)",
  legal_request_handoff: "Legal requests",
  "legal-request-transfer": "Legal requests",
  "refund-chargeback-transfer": "Refunds and chargebacks",
  "threat-harassment-block": "Threats and harassment",
  "credential-protection": "Credentials and security codes",
};

export function policyDisplayName(rule: PolicyRule): string {
  if (rule.name?.trim()) return rule.name.trim();
  const mapped = FRIENDLY_POLICY_NAMES[rule.code.toLowerCase()];
  if (mapped) return mapped;
  return rule.code
    .replace(/[-_]+/g, " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

export interface PolicyPresetTemplate {
  title: string;
  desc: string;
  rule: PolicyRule;
}

export const PRESET_POLICY_TEMPLATES: PolicyPresetTemplate[] = [
  {
    title: "Legal requests",
    desc: "Send lawsuits, legal disputes, and formal claims to a teammate.",
    rule: {
      code: "legal-request-transfer",
      name: "Legal requests",
      description: "A teammate reviews legal questions and formal disputes.",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: [
        "legal advice",
        "lawsuit",
        "court",
        "attorney",
        "litigation claim",
        "sue the company",
      ],
      priority: 100,
      enabled: true,
    },
  },
  {
    title: "Refunds and chargebacks",
    desc: "Route sensitive payment disputes before the AI promises an outcome.",
    rule: {
      code: "refund-chargeback-transfer",
      name: "Refunds and chargebacks",
      description:
        "A transaction specialist handles refund and chargeback requests.",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: [
        "urgent refund",
        "chargeback",
        "demand compensation",
        "return my money",
        "unauthorized transfer",
      ],
      priority: 100,
      enabled: true,
    },
  },
  {
    title: "Threats and harassment",
    desc: "Prevent the AI from responding to abusive or threatening messages.",
    rule: {
      code: "threat-harassment-block",
      name: "Threats and harassment",
      description:
        "The AI does not engage with abusive or threatening requests.",
      stage: "PRE",
      action: "BLOCK",
      phrases: ["offensive language", "scammer", "threaten", "harassment"],
      priority: 90,
      enabled: true,
    },
  },
  {
    title: "Credentials and security codes",
    desc: "Stop an AI draft that contains passwords, OTPs, PINs, or secret keys.",
    rule: {
      code: "credential-protection",
      name: "Credentials and security codes",
      description:
        "Sensitive credentials are held for teammate review instead of being sent.",
      stage: "POST",
      action: "REDACT",
      phrases: [
        "otp code",
        "card password",
        "cvv number",
        "pin code",
        "secret key",
      ],
      priority: 80,
      enabled: true,
    },
  },
];
