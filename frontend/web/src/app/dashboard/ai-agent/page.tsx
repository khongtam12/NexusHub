import { AIAgentPageFeature } from "@/features/dashboard/ai-agent/ai-agent-page";
import type { AgentTab } from "@/features/dashboard/ai-agent/types";

const AGENT_TABS = new Set<AgentTab>([
  "overview",
  "knowledge",
  "instructions",
  "policies",
  "attributes",
  "handoff",
  "workflows",
  "test",
  "release",
  "quality",
  "settings",
]);

export default async function AIAgentPage({
  searchParams,
}: {
  searchParams: Promise<{ tab?: string; runId?: string }>;
}) {
  const query = await searchParams;
  const requestedTab = query.tab;
  const initialTab = requestedTab && AGENT_TABS.has(requestedTab as AgentTab)
    ? requestedTab as AgentTab
    : "overview";

  return (
    <AIAgentPageFeature
      initialTab={initialTab}
      initialTestRunId={initialTab === "test" ? query.runId : undefined}
    />
  );
}
