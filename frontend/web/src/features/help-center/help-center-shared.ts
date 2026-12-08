import type { PublicContentSummary } from "@/services/knowledge-public.service";

export const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export const UNCATEGORIZED_SLUG = "uncategorized";

export function collectionHref(tenantId: string, folderId: string | null): string {
  return `/help/${tenantId}/collections/${folderId ?? UNCATEGORIZED_SLUG}`;
}

export function collectionIdFromSlug(slug: string): string | null {
  return slug === UNCATEGORIZED_SLUG ? null : slug;
}

export function articleCountLabel(count: number): string {
  return `${count} ${count === 1 ? "article" : "articles"}`;
}

export function sortByPublishedDesc(items: PublicContentSummary[]): PublicContentSummary[] {
  return [...items].sort((a, b) => (b.publishedAt ?? "").localeCompare(a.publishedAt ?? ""));
}

export function articleHref(tenantId: string, contentId: string): string {
  return `/help/${tenantId}/${contentId}`;
}
