export type AgentTab =
  | "overview"
  | "knowledge"
  | "instructions"
  | "policies"
  | "attributes"
  | "handoff"
  | "workflows"
  | "test"
  | "release"
  | "quality"
  | "settings";

export type AgentServiceMode = "customer-support" | "sales-lead" | "technical-support" | "product-advisor";

export type ReleaseMode = "OFF" | "SHADOW" | "LIVE";

export interface ReadinessItem {
  id: string;
  label: string;
  detail: string;
  state: "ready" | "review" | "danger";
  targetTab?: AgentTab;
}
