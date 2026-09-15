"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeContentService,
  type ContentSummaryResponse,
  type SearchContentParams,
} from "@/services/knowledge-content.service";
import { ContentFilters, DEFAULT_CONTENT_FILTERS, type ContentFiltersValue } from "./components/content-filters";
import { ContentTable } from "./components/content-table";
import { BulkActionToolbar } from "./components/bulk-action-toolbar";
import { NewContentEntryModal } from "./components/new-content-entry-modal";
import { SavedViewsDropdown } from "./components/saved-views-dropdown";

const PAGE_SIZE = 20;
const DEEP_LINK_TYPES = new Set(["PUBLIC_ARTICLE", "INTERNAL_ARTICLE", "SNIPPET"]);

type ContentSectionParams = Omit<SearchContentParams, "page" | "size">;

function ContentSection({
  title,
  emptyHint,
  hideWhenEmpty,
  params,
  reloadKey,
  onSelectContent,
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
      const result = await knowledgeContentService.searchContent({ ...params, page, size: PAGE_SIZE });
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
        <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-400">{title}</h2>
        {totalElements > 0 && <span className="text-xs text-slate-500">{totalElements} item(s)</span>}
      </div>
      <ContentTable
        contents={contents}
        isLoading={isLoading}
        onSelectContent={onSelectContent}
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

  const seedBoolParam = (key: string) => (searchParams.get(key) === "true" ? "true" : "ANY");
  const [filters, setFilters] = useState<ContentFiltersValue>(() => {
    const type = searchParams.get("type");
    return {
      ...DEFAULT_CONTENT_FILTERS,
      type: type && DEEP_LINK_TYPES.has(type) ? type : DEFAULT_CONTENT_FILTERS.type,
      finEnabled: seedBoolParam("finEnabled"),
      copilotEnabled: seedBoolParam("copilotEnabled"),
      helpcenterEnabled: seedBoolParam("helpcenterEnabled"),
    };
  });
  const [selectedRowKeys, setSelectedRowKeys] = useState<string[]>([]);
  const [showEntryModal, setShowEntryModal] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [contentById, setContentById] = useState<Record<string, ContentSummaryResponse>>({});
  const handleContentsLoaded = useCallback((rows: ContentSummaryResponse[]) => {
    setContentById((prev) => {
      const next = { ...prev };
      for (const row of rows) next[row.id] = row;
      return next;
    });
  }, []);
  const selectedContents = useMemo(
    () => selectedRowKeys.map((id) => contentById[id]).filter((c): c is ContentSummaryResponse => c != null),
    [selectedRowKeys, contentById]
  );

  const baseParams = useMemo(
    (): ContentSectionParams => ({
      q: filters.search || undefined,
      type: filters.type !== "ANY" ? (filters.type as ContentSummaryResponse["type"]) : undefined,
      status: filters.status !== "ANY" ? (filters.status as ContentSummaryResponse["status"]) : undefined,
      finEnabled: filters.finEnabled !== "ANY" ? filters.finEnabled === "true" : undefined,
      copilotEnabled: filters.copilotEnabled !== "ANY" ? filters.copilotEnabled === "true" : undefined,
      helpcenterEnabled: filters.helpcenterEnabled !== "ANY" ? filters.helpcenterEnabled === "true" : undefined,
      locale: filters.locale !== "ANY" ? filters.locale : undefined,
      reviewStatus:
        filters.reviewStatus !== "ANY" ? (filters.reviewStatus as ContentSummaryResponse["reviewStatus"]) : undefined,
      connectorKind:
        filters.connectorKind !== "ANY" ? (filters.connectorKind as ContentSectionParams["connectorKind"]) : undefined,
      folderId: folderId || undefined,
      sort: "updatedAt,desc",
    }),
    [filters, folderId]
  );

  const articlesParams = useMemo((): ContentSectionParams => ({ ...baseParams, sourceNot: "IMPORT" }), [baseParams]);
  const documentsParams = useMemo((): ContentSectionParams => ({ ...baseParams, source: "IMPORT" }), [baseParams]);

  const goToContent = useCallback((id: string) => router.push(`/dashboard/knowledge/contents/${id}`), [router]);

  const handleSelectionChange = useCallback((tableIds: string[], nextKeys: string[]) => {
    setSelectedRowKeys((prev) => {
      const tableIdSet = new Set(tableIds);
      return [...prev.filter((id) => !tableIdSet.has(id)), ...nextKeys];
    });
  }, []);

  const handleBulkDone = useCallback(() => setReloadKey((k) => k + 1), []);

  return (
    <div className="p-6">
      <div className="mb-4 flex items-center justify-between">
        <h1 className="text-lg font-semibold text-white">
          {folderId ? "Folder content" : "All content"}
        </h1>
        <div className="flex items-center gap-2">
          {(hasPermission("knowledge:manage_content") || hasPermission("knowledge:manage_sources")) && (
            <Button type="primary" icon={<PlusOutlined />} onClick={() => setShowEntryModal(true)}>
              New content
            </Button>
          )}
        </div>
      </div>

      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <ContentFilters value={filters} onChange={setFilters} />
        <SavedViewsDropdown currentFilters={filters} onApply={setFilters} />
      </div>

      <BulkActionToolbar
        selectedIds={selectedRowKeys}
        selectedContents={selectedContents}
        onDone={handleBulkDone}
        onClearSelection={() => setSelectedRowKeys([])}
      />

      {}
      <ContentSection
        title="Articles"
        emptyHint="No articles found"
        hideWhenEmpty={false}
        params={articlesParams}
        reloadKey={reloadKey}
        onSelectContent={goToContent}
        selectedRowKeys={selectedRowKeys}
        onSelectionChange={handleSelectionChange}
        onContentsLoaded={handleContentsLoaded}
      />
      <ContentSection
        title="Documents"
        emptyHint="No documents found"
        hideWhenEmpty
        params={documentsParams}
        reloadKey={reloadKey}
        onSelectContent={goToContent}
        selectedRowKeys={selectedRowKeys}
        onSelectionChange={handleSelectionChange}
        onContentsLoaded={handleContentsLoaded}
      />

      {showEntryModal && (
        <NewContentEntryModal folderId={folderId} onClose={() => setShowEntryModal(false)} />
      )}
    </div>
  );
}
