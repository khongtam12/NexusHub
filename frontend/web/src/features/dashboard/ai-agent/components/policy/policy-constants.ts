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
    title: "Legal advice & court complaints",
    desc: "Hand off immediately when a question about the law or legal action is detected.",
    rule: {
      code: "legal-advice-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["legal advice", "lawsuit", "court", "lawyer", "legal complaint"],
      priority: 100,
      enabled: true,
    },
  },
  {
    title: "Sensitive refund requests",
    desc: "Stops the AI from promising refunds and hands financial transactions to an agent.",
    rule: {
      code: "sensitive-refund-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["urgent refund", "demand compensation", "give my money back", "transfer scam"],
      priority: 90,
      enabled: true,
    },
  },
  {
    title: "Block harassment & abusive language",
    desc: "Fully blocks abusive questions and refuses to respond.",
    rule: {
      code: "profanity-harassment-block",
      stage: "PRE",
      action: "BLOCK",
      phrases: ["swearing", "insult", "scammer", "threat"],
      priority: 95,
      enabled: true,
    },
  },
  {
    title: "Protect secrets & OTP",
    desc: "Checks output before sending and hides sensitive security information.",
    rule: {
      code: "otp-pin-redact-post",
      stage: "POST",
      action: "REDACT",
      phrases: ["otp code", "card password", "cvv number", "pin code"],
      priority: 80,
      enabled: true,
    },
  },
];
