"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { BookOutlined, PlusOutlined } from "@ant-design/icons";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeContentService,
  type ContentSummaryResponse,
  type SearchContentParams,
} from "@/services/knowledge-content.service";
import {
  ContentFilters,
  DEFAULT_CONTENT_FILTERS,
  type ContentFiltersValue,
} from "./components/content-filters";
import { ContentTable } from "./components/content-table";
import { ContentQuickPreviewDrawer } from "./components/content-quick-preview-drawer";
import { BulkActionToolbar } from "./components/bulk-action-toolbar";
import { NewContentEntryModal } from "./components/new-content-entry-modal";
import { SavedViewsDropdown } from "./components/saved-views-dropdown";
import { KNOWLEDGE_LOCALE_UI_ENABLED } from "./constants/locales";
import { QUALITY_FLAGGED_FILTER } from "./lib/crawl-quality";

const PAGE_SIZE = 20;
const DEEP_LINK_TYPES = new Set([
  "PUBLIC_ARTICLE",
  "INTERNAL_ARTICLE",
  "SNIPPET",
]);

type ContentSectionParams = Omit<SearchContentParams, "page" | "size">;

function ContentSection({
  title,
  emptyHint,
  hideWhenEmpty,
  params,
  reloadKey,
  onSelectContent,
  onPreviewContent,
  selectedRowKeys,
  onSelectionChange,
  onContentsLoaded,
}: {
  title: string;
  emptyHint: string;
  hideWhenEmpty: boolean;
  params: ContentSectionParams;
  reloadKey: number;
  onSelectContent: (id: string) => void;
  onPreviewContent: (id: string) => void;
  selectedRowKeys: string[];
  onSelectionChange: (tableIds: string[], nextKeys: string[]) => void;
  onContentsLoaded: (contents: ContentSummaryResponse[]) => void;
}) {
  const [page, setPage] = useState(0);
  const [contents, setContents] = useState<ContentSummaryResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [hasLoadedOnce, setHasLoadedOnce] = useState(false);

  const paramsKey = JSON.stringify(params);

  const load = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await knowledgeContentService.searchContent({
        ...params,
        page,
        size: PAGE_SIZE,
      });
      setContents(result.items || []);
      setTotalElements(result.totalElements || 0);
      onContentsLoaded(result.items || []);
    } catch (err) {
      console.error(`Failed to load content (${title})`, err);
    } finally {
      setIsLoading(false);
      setHasLoadedOnce(true);
    }
  }, [paramsKey, reloadKey, page]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    setPage(0);
  }, [paramsKey]);

  const tableIds = useMemo(() => (contents || []).map((c) => c.id), [contents]);

  if (hideWhenEmpty && hasLoadedOnce && !isLoading && totalElements === 0) {
    return null;
  }

  return (
    <div className="mb-6">
      <div className="mb-2 flex items-center justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-400">
          {title}
        </h2>
        {totalElements > 0 && (
          <span className="text-xs text-slate-500">
            {totalElements} item(s)
          </span>
        )}
      </div>
      <ContentTable
        contents={contents}
        isLoading={isLoading}
        onSelectContent={onSelectContent}
        onPreviewContent={onPreviewContent}
        page={page}
        pageSize={PAGE_SIZE}
        totalElements={totalElements}
        onPageChange={setPage}
        selectedRowKeys={selectedRowKeys}
        onSelectionChange={(keys) => onSelectionChange(tableIds, keys)}
        emptyText={emptyHint}
      />
    </div>
  );
}

export function KnowledgePage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const folderId = searchParams.get("folderId");
  const { hasPermission } = usePermissions();
  const canAuthor =
    hasPermission("knowledge:draft_articles") ||
    hasPermission("knowledge:manage_content") ||
    hasPermission("knowledge:publish_articles");

  const seedBoolParam = (key: string) =>
    searchParams.get(key) === "true" ? "true" : "ANY";
  const [filters, setFilters] = useState<ContentFiltersValue>(() => {
    const type = searchParams.get("type");
    return {
      ...DEFAULT_CONTENT_FILTERS,
      status: canAuthor ? DEFAULT_CONTENT_FILTERS.status : "PUBLISHED",
      type:
        type && DEEP_LINK_TYPES.has(type) ? type : DEFAULT_CONTENT_FILTERS.type,
      finEnabled: seedBoolParam("finEnabled"),
      copilotEnabled: seedBoolParam("copilotEnabled"),
      helpcenterEnabled: seedBoolParam("helpcenterEnabled"),
      tagIds: searchParams.getAll("tagId").filter(Boolean),
      reviewStatus:
        searchParams.get("review") === "quality"
          ? QUALITY_FLAGGED_FILTER
          : DEFAULT_CONTENT_FILTERS.reviewStatus,
    };
  });
  const [selectedRowKeys, setSelectedRowKeys] = useState<string[]>([]);
  const [previewContentId, setPreviewContentId] = useState<string | null>(null);
  const [showEntryModal, setShowEntryModal] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [contentById, setContentById] = useState<
    Record<string, ContentSummaryResponse>
  >({});
  const handleContentsLoaded = useCallback((rows: ContentSummaryResponse[]) => {
    setContentById((prev) => {
      const next = { ...prev };
      for (const row of rows) next[row.id] = row;
      return next;
    });
  }, []);
  const selectedContents = useMemo(
    () =>
      selectedRowKeys
        .map((id) => contentById[id])
        .filter((c): c is ContentSummaryResponse => c != null),
    [selectedRowKeys, contentById],
  );

  const baseParams = useMemo(
    (): ContentSectionParams => ({
      q: filters.search || undefined,
      type:
        filters.type !== "ANY"
          ? (filters.type as ContentSummaryResponse["type"])
          : undefined,
      status:
        filters.status !== "ANY"
          ? (filters.status as ContentSummaryResponse["status"])
          : undefined,
      finEnabled:
        filters.finEnabled !== "ANY"
          ? filters.finEnabled === "true"
          : undefined,
      copilotEnabled:
        filters.copilotEnabled !== "ANY"
          ? filters.copilotEnabled === "true"
          : undefined,
      helpcenterEnabled:
        filters.helpcenterEnabled !== "ANY"
          ? filters.helpcenterEnabled === "true"
          : undefined,
      // A saved view may still carry a locale; ignore it while the filter is hidden.
      locale: KNOWLEDGE_LOCALE_UI_ENABLED && filters.locale !== "ANY" ? filters.locale : undefined,
      reviewStatus:
        filters.reviewStatus !== "ANY" &&
        filters.reviewStatus !== QUALITY_FLAGGED_FILTER
          ? (filters.reviewStatus as ContentSummaryResponse["reviewStatus"])
          : undefined,
      qualityFlagged:
        filters.reviewStatus === QUALITY_FLAGGED_FILTER ? true : undefined,
      connectorKind:
        filters.connectorKind !== "ANY"
          ? (filters.connectorKind as ContentSectionParams["connectorKind"])
          : undefined,
      tagIds: filters.tagIds.length > 0 ? filters.tagIds : undefined,
      folderId: folderId || undefined,
      sort: "updatedAt,desc",
    }),
    [filters, folderId],
  );

  const handleQuickStatus = (nextStatus: string) => {
    setFilters((prev) => ({ ...prev, status: nextStatus }));
  };

  const goToContent = useCallback(
    (id: string) => router.push(`/dashboard/knowledge/contents/${id}`),
    [router],
  );

  const handleSelectionChange = useCallback(
    (tableIds: string[], nextKeys: string[]) => {
      setSelectedRowKeys((prev) => {
        const tableIdSet = new Set(tableIds);
        return [...prev.filter((id) => !tableIdSet.has(id)), ...nextKeys];
      });
    },
    [],
  );

  const handleBulkDone = useCallback(() => setReloadKey((k) => k + 1), []);

  return (
    <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <BookOutlined className="text-sm text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold tracking-tight text-white leading-tight">
              {folderId ? "Folder content" : "All content"}
            </h1>
            <p className="text-xs text-slate-400">
              Manual articles and imported documents available to Fin AI,
              Copilot, and Help Center.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {(hasPermission("knowledge:manage_content") ||
            hasPermission("knowledge:manage_sources")) && (
            <button
              type="button"
              onClick={() => setShowEntryModal(true)}
              className="flex cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500"
            >
              <PlusOutlined className="text-xs" />
              <span>New content</span>
            </button>
          )}
        </div>
      </div>

      <div className="flex-1 overflow-y-auto p-6">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <div className="inline-flex rounded-lg border border-white/10 bg-[#14151b] p-0.5 text-xs">
            {[
              { label: "All", value: "ANY" },
              { label: "Published", value: "PUBLISHED" },
              { label: "Drafts", value: "DRAFT" },
              { label: "Archived", value: "ARCHIVED" },
            ].map((tab) => (
              <button
                key={tab.value}
                type="button"
                onClick={() => handleQuickStatus(tab.value)}
                className={`rounded-md px-3 py-1 font-medium transition cursor-pointer ${
                  filters.status === tab.value
                    ? "bg-slate-800 text-white shadow-sm"
                    : "text-slate-400 hover:text-slate-200"
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
          <SavedViewsDropdown currentFilters={filters} onApply={setFilters} />
        </div>

        <div className="mb-4">
          <ContentFilters value={filters} onChange={setFilters} hideStatus />
        </div>

        <BulkActionToolbar
          selectedIds={selectedRowKeys}
          selectedContents={selectedContents}
          onDone={handleBulkDone}
          onClearSelection={() => setSelectedRowKeys([])}
        />

        <ContentSection
          title={folderId ? "Folder content" : "All content"}
          emptyHint="No articles or documents found"
          hideWhenEmpty={false}
          params={baseParams}
          reloadKey={reloadKey}
          onSelectContent={goToContent}
          onPreviewContent={setPreviewContentId}
          selectedRowKeys={selectedRowKeys}
          onSelectionChange={handleSelectionChange}
          onContentsLoaded={handleContentsLoaded}
        />
      </div>

      <ContentQuickPreviewDrawer
        contentId={previewContentId}
        onClose={() => setPreviewContentId(null)}
        onOpenFullPage={goToContent}
      />

      {showEntryModal && (
        <NewContentEntryModal
          folderId={folderId}
          onClose={() => setShowEntryModal(false)}
        />
      )}
    </div>
  );
}
