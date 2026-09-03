import type { PublicContentSummary } from "@/services/knowledge-public.service";

export const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D30 -- nhom ao
// "Uncategorized" (folderId = null) khong co UUID, dung chuoi co dinh nay
// lam doan cuoi URL. LUU Y: no KHONG qua duoc UUID_RE -- moi cho kiem tra
// dinh dang phai loai tru no truoc.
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
