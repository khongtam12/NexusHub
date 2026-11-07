export type KnowledgeReturnContext = "test-lab" | "inbox";

const RETURN_LABELS: Record<KnowledgeReturnContext, string> = {
  "test-lab": "Back to test conversation",
  inbox: "Back to conversation",
};

export function buildKnowledgeContentHref(
  contentId: string,
  options?: {
    returnTo?: string;
    returnContext?: KnowledgeReturnContext;
  },
): string {
  const path = `/dashboard/knowledge/contents/${encodeURIComponent(contentId)}`;
  if (!options?.returnTo || !options.returnContext) return path;

  const query = new URLSearchParams({
    returnTo: options.returnTo,
    returnContext: options.returnContext,
  });
  return `${path}?${query.toString()}`;
}

export function getSafeDashboardReturnPath(value: string | null): string | null {
  if (!value || value.length > 2048 || value.includes("\\")) return null;

  try {
    const base = "https://nexushub.local";
    const url = new URL(value, base);
    if (url.origin !== base) return null;
    if (url.pathname !== "/dashboard" && !url.pathname.startsWith("/dashboard/")) return null;
    return `${url.pathname}${url.search}${url.hash}`;
  } catch {
    return null;
  }
}

export function getKnowledgeReturnLabel(value: string | null): string {
  if (value === "test-lab" || value === "inbox") return RETURN_LABELS[value];
  return "Back to knowledge";
}
