import type { PolicyRule } from "@/services/fin-ai-test-lab.service";

export const emptyRule = (): PolicyRule => ({
  code: "",
  stage: "PRE",
  action: "FORCE_HANDOFF",
  phrases: [],
  priority: 50,
  enabled: true,
});

export interface PolicyPresetTemplate {
  title: string;
  desc: string;
  rule: PolicyRule;
}

export const PRESET_POLICY_TEMPLATES: PolicyPresetTemplate[] = [
  {
    title: "Legal Advisory & Litigation Escalation",
    desc: "Immediately transfers conversation upon detecting questions involving lawsuits, attorneys, or legal disputes.",
    rule: {
      code: "legal-advice-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["legal advice", "lawsuit", "court", "attorney", "litigation claim", "sue the company"],
      priority: 100,
      enabled: true,
    },
  },
  {
    title: "Sensitive Refund & Chargeback Request",
    desc: "Prevents AI from making unauthorized refund promises; transfers directly to human transaction specialists.",
    rule: {
      code: "sensitive-refund-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["urgent refund", "chargeback", "demand compensation", "return my money", "unauthorized transfer"],
      priority: 90,
      enabled: true,
    },
  },
  {
    title: "Profanity & Harassment Block",
    desc: "Strictly blocks hostile queries containing abusive language, threats, or harassment.",
    rule: {
      code: "profanity-harassment-block",
      stage: "PRE",
      action: "BLOCK",
      phrases: ["profanity", "offensive language", "scammer", "threaten", "harassment"],
      priority: 95,
      enabled: true,
    },
  },
  {
    title: "Confidential Credentials & OTP Redaction",
    desc: "Inspects output before sending, automatically masking passwords, OTP codes, and credit card numbers.",
    rule: {
      code: "otp-pin-redact-post",
      stage: "POST",
      action: "REDACT",
      phrases: ["otp code", "card password", "cvv number", "pin code", "secret key"],
      priority: 80,
      enabled: true,
    },
  },
];
