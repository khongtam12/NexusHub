"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  Button,
  Checkbox,
  Empty,
  List,
  Modal,
  Popconfirm,
  Segmented,
  Select,
  Skeleton,
  Tag,
  TreeSelect,
} from "antd";
import { MessageOutlined, PlusOutlined, RollbackOutlined, SyncOutlined } from "@ant-design/icons";
import { fromNowServer } from "@/lib/datetime";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { buildFolderTreeData } from "@/features/dashboard/knowledge/lib/folder-tree";
import {
  knowledgeGapSuggestionService,
  notifyGapSuggestionsChanged,
  type GapDetectionRun,
  type GapSuggestionResponse,
  type GapSuggestionStatus,
} from "@/services/knowledge-gap-suggestion.service";

const RUN_POLL_INTERVAL_MS = 3000;
const PAGE_SIZE = 20;
const COLLAPSED_SAMPLE_COUNT = 3;

type SortKey = "impact" | "lastSeen" | "detected";

const SORT_OPTIONS: { label: string; value: SortKey }[] = [
  { label: "Highest impact", value: "impact" },
  { label: "Most recently asked", value: "lastSeen" },
  { label: "Newest", value: "detected" },
];

const FILTERS: { label: string; value: GapSuggestionStatus | "ALL" }[] = [
  { label: "New", value: "NEW" },
  { label: "Dismissed", value: "DISMISSED" },
  { label: "Promoted", value: "PROMOTED" },
  { label: "All", value: "ALL" },
];

function describeRun(run: GapDetectionRun): string {
  const when = fromNowServer(run.finishedAt ?? run.startedAt);
  if (run.status === "RUNNING") return `Detection running (started ${fromNowServer(run.startedAt)})…`;
  if (run.status === "FAILED") return `Last run failed ${when}${run.error ? `: ${run.error}` : ""}`;
  const merged = run.suggestionsMerged > 0 ? ` · ${run.suggestionsMerged} merged into existing` : "";
  const skipped = run.clustersSkippedAsDismissed + run.clustersSkippedAsPromoted;
  const skippedText = skipped > 0 ? ` · ${skipped} skipped (already dismissed or being drafted)` : "";
  const failed = run.handoffsFailed > 0 ? ` · ${run.handoffsFailed} handoff(s) failed` : "";
  return `Last run ${when} · ${run.handoffsProcessed} handoff(s) checked · ${run.suggestionsCreated} new suggestion(s)${merged}${skippedText}${failed}`;
}

function impactColor(score: number): string {
  if (score >= 70) return "red";
  if (score >= 40) return "gold";
  return "default";
}

function compareDesc(a: string | null | undefined, b: string | null | undefined): number {
  return (b ?? "").localeCompare(a ?? "");
}

function sortSuggestions(rows: GapSuggestionResponse[], sortKey: SortKey): GapSuggestionResponse[] {
  const sorted = [...rows];
  if (sortKey === "lastSeen") {
    sorted.sort((a, b) => compareDesc(a.lastSeenAt ?? a.detectedAt, b.lastSeenAt ?? b.detectedAt));
  } else if (sortKey === "detected") {
    sorted.sort((a, b) => compareDesc(a.detectedAt, b.detectedAt));
  } else {
    sorted.sort((a, b) => b.impactScore - a.impactScore);
  }
  return sorted;
}

export function GapSuggestionsPage() {
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const canManage = hasPermission("knowledge:manage_content");
  const { folders } = useKnowledgeFolders();
  const folderTreeData = useMemo(() => buildFolderTreeData(folders), [folders]);

  const [status, setStatus] = useState<GapSuggestionStatus | "ALL">("NEW");
  const [sortKey, setSortKey] = useState<SortKey>("impact");
  const [page, setPage] = useState(1);
  const [suggestions, setSuggestions] = useState<GapSuggestionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [expandedIds, setExpandedIds] = useState<Set<string>>(new Set());
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [busyId, setBusyId] = useState<string | null>(null);
  const [isBulkDismissing, setIsBulkDismissing] = useState(false);
  const [promoteTarget, setPromoteTarget] = useState<GapSuggestionResponse | null>(null);
  const [promoteFolderId, setPromoteFolderId] = useState<string | null>(null);
  const [isPromoting, setIsPromoting] = useState(false);
  const [lastRun, setLastRun] = useState<GapDetectionRun | null>(null);
  const [isStartingRun, setIsStartingRun] = useState(false);
  const pollingRunId = useRef<string | null>(null);

  const loadSuggestions = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await knowledgeGapSuggestionService.listSuggestions(
        status === "ALL" ? undefined : status
      );
      setSuggestions(result);
      setSelectedIds((prev) => new Set(result.filter((r) => prev.has(r.id)).map((r) => r.id)));
    } catch (err) {
      console.error("Failed to load gap suggestions", err);
    } finally {
      setIsLoading(false);
    }
  }, [status]);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    loadSuggestions();
  }, [loadSuggestions]);

  const refreshAfterChange = useCallback(() => {
    loadSuggestions();
    notifyGapSuggestionsChanged();
  }, [loadSuggestions]);

  useEffect(() => {
    if (!canManage) return;
    knowledgeGapSuggestionService
      .getLastRun()
      .then(setLastRun)
      .catch((err) => console.error("Failed to load last gap detection run", err));
  }, [canManage]);

  useEffect(() => {
    if (lastRun?.status !== "RUNNING") return;
    pollingRunId.current = lastRun.id;
    const timer = window.setInterval(async () => {
      try {
        const latest = await knowledgeGapSuggestionService.getLastRun();
        if (!latest || latest.status === "RUNNING") return;
        setLastRun(latest);
        if (latest.id === pollingRunId.current) {
          if (latest.status === "SUCCEEDED") {
            toast.success(
              `Detection finished: ${latest.suggestionsCreated} new, ${latest.suggestionsMerged} merged`
            );
          } else {
            toast.error(latest.error ? `Detection failed: ${latest.error}` : "Detection failed");
          }
        }
        refreshAfterChange();
      } catch (err) {
        console.error("Failed to poll gap detection run", err);
      }
    }, RUN_POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [lastRun, refreshAfterChange]);

  const sortedSuggestions = useMemo(() => sortSuggestions(suggestions, sortKey), [suggestions, sortKey]);
  const selectableIds = useMemo(
    () => sortedSuggestions.filter((s) => s.status === "NEW").map((s) => s.id),
    [sortedSuggestions]
  );
  const canBulkSelect = canManage && selectableIds.length > 0;
  const allSelected = canBulkSelect && selectableIds.every((id) => selectedIds.has(id));
  const isRunning = lastRun?.status === "RUNNING";

  const changeStatus = (value: GapSuggestionStatus | "ALL") => {
    setStatus(value);
    setPage(1);
    setSelectedIds(new Set());
  };

  const toggleSet = (setter: typeof setSelectedIds, id: string) =>
    setter((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const handleRunDetection = async () => {
    setIsStartingRun(true);
    try {
      setLastRun(await knowledgeGapSuggestionService.runDetection());
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to start detection");
    } finally {
      setIsStartingRun(false);
    }
  };

  const runRowAction = async (id: string, action: () => Promise<unknown>, success: string, failure: string) => {
    setBusyId(id);
    try {
      await action();
      toast.success(success);
      refreshAfterChange();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : failure);
    } finally {
      setBusyId(null);
    }
  };

  const handleBulkDismiss = async () => {
    setIsBulkDismissing(true);
    try {
      const count = await knowledgeGapSuggestionService.bulkDismiss([...selectedIds]);
      toast.success(`Dismissed ${count} suggestion(s)`);
      setSelectedIds(new Set());
      refreshAfterChange();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to dismiss suggestions");
    } finally {
      setIsBulkDismissing(false);
    }
  };

  const openPromote = (item: GapSuggestionResponse) => {
    setPromoteFolderId(null);
    setPromoteTarget(item);
  };

  const handlePromote = async () => {
    if (!promoteTarget) return;
    setIsPromoting(true);
    try {
      const updated = await knowledgeGapSuggestionService.promoteSuggestion(promoteTarget.id, promoteFolderId);
      toast.success("Draft created from suggestion");
      notifyGapSuggestionsChanged();
      setPromoteTarget(null);
      if (updated.promotedContentId) {
        router.push(`/dashboard/knowledge/contents/${updated.promotedContentId}`);
      } else {
        loadSuggestions();
      }
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create content");
    } finally {
      setIsPromoting(false);
    }
  };

  const actionsFor = (item: GapSuggestionResponse) => {
    if (item.status === "PROMOTED" && item.promotedContentId) {
      return [
        <Button
          key="view"
          size="small"
          type="link"
          onClick={() => router.push(`/dashboard/knowledge/contents/${item.promotedContentId}`)}
        >
          View content
        </Button>,
      ];
    }
    if (!canManage) return [];
    if (item.status === "NEW") {
      return [
        <Button key="create" size="small" icon={<PlusOutlined />} onClick={() => openPromote(item)}>
          Create content from this
        </Button>,
        <Popconfirm
          key="dismiss"
          title="Dismiss this suggestion?"
          onConfirm={() =>
            runRowAction(
              item.id,
              () => knowledgeGapSuggestionService.dismissSuggestion(item.id),
              "Suggestion dismissed",
              "Failed to dismiss"
            )
          }
        >
          <Button size="small" loading={busyId === item.id}>
            Dismiss
          </Button>
        </Popconfirm>,
      ];
    }
    if (item.status === "DISMISSED") {
      return [
        <Button
          key="restore"
          size="small"
          icon={<RollbackOutlined />}
          loading={busyId === item.id}
          onClick={() =>
            runRowAction(
              item.id,
              () => knowledgeGapSuggestionService.restoreSuggestion(item.id),
              "Suggestion restored to New",
              "Failed to restore"
            )
          }
        >
          Restore
        </Button>,
      ];
    }
    return [];
  };

  const renderDetails = (item: GapSuggestionResponse) => {
    const expanded = expandedIds.has(item.id);
    const samples = expanded ? item.sampleQueries : item.sampleQueries.slice(0, COLLAPSED_SAMPLE_COUNT);
    const hasMore =
      item.sampleQueries.length > COLLAPSED_SAMPLE_COUNT || (item.conversationIds?.length ?? 0) > 0;
    return (
      <div className="text-xs text-slate-500">
        <div>
          Detected {formatWorkspaceTimestamp(item.detectedAt, timezone)}
          {item.lastSeenAt && item.lastSeenAt !== item.detectedAt && (
            <> · Last asked {fromNowServer(item.lastSeenAt)}</>
          )}
        </div>
        {samples.length > 0 && (
          <ul className="mt-1 list-disc space-y-0.5 pl-4 text-slate-400">
            {samples.map((query) => (
              <li key={query}>{query}</li>
            ))}
          </ul>
        )}
        {expanded && item.conversationIds.length > 0 && (
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <span>Conversations:</span>
            {item.conversationIds.map((conversationId, index) => (
              <Link
                key={conversationId}
                href={`/dashboard/inbox?conversationId=${encodeURIComponent(conversationId)}`}
                className="inline-flex items-center gap-1 text-orange-300 hover:text-orange-200"
              >
                <MessageOutlined />#{index + 1}
              </Link>
            ))}
          </div>
        )}
        {hasMore && (
          <button
            type="button"
            className="mt-1 text-slate-400 underline-offset-2 hover:text-white hover:underline"
            onClick={() => toggleSet(setExpandedIds, item.id)}
          >
            {expanded
              ? "Show less"
              : `Show all ${item.sampleQueries.length} question(s) and ${item.conversationIds.length} conversation(s)`}
          </button>
        )}
      </div>
    );
  };

  return (
    <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 text-white">
              <path d="M9 18h6" />
              <path d="M10 22h4" />
              <path d="M15.09 14c.18-.98.65-1.74 1.41-2.5A4.65 4.65 0 0 0 18 8 6 6 0 0 0 6 8c0 1 .23 2.23 1.5 3.5A4.61 4.61 0 0 1 8.91 14" />
            </svg>
          </span>
          <h1 className="text-lg font-bold tracking-tight text-white">Content gap suggestions</h1>
        </div>
        {canManage && (
          <button
            type="button"
            disabled={isRunning || isStartingRun}
            onClick={handleRunDetection}
            className="flex cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500 disabled:cursor-not-allowed disabled:opacity-50"
          >
            <SyncOutlined spin={isRunning || isStartingRun} className="text-xs" />
            <span>{isRunning ? "Running…" : "Run detection now"}</span>
          </button>
        )}
      </div>

      <div className="flex-1 overflow-y-auto p-6">
      {lastRun && (
        <p className={`mb-2 text-xs ${lastRun.status === "FAILED" ? "text-red-400" : "text-slate-400"}`}>
          {describeRun(lastRun)}
        </p>
      )}
      <p className="mb-4 text-xs text-slate-500">
        Questions Fin handed off to a teammate where the teammate&apos;s answer isn&apos;t covered by existing content,
        grouped by topic and ranked by impact (number of questions, fading when nobody has asked for a while).
        &quot;Create content from this&quot; creates a draft article with Fin AI enabled, pre-filled with the topic and
        sample questions; publish it to let Fin use it. Detection runs automatically every hour and only looks at
        handoffs older than 24 hours, so teammates have time to reply.
      </p>

      <div className="mb-4 flex flex-wrap items-center gap-3">
        <Segmented value={status} onChange={(v) => changeStatus(v as GapSuggestionStatus | "ALL")} options={FILTERS} />
        <Select<SortKey>
          value={sortKey}
          onChange={(value) => {
            setSortKey(value);
            setPage(1);
          }}
          options={SORT_OPTIONS}
          style={{ width: 200 }}
        />
        {canBulkSelect && (
          <>
            <Checkbox
              checked={allSelected}
              indeterminate={!allSelected && selectedIds.size > 0}
              onChange={(e) => setSelectedIds(e.target.checked ? new Set(selectableIds) : new Set())}
            >
              Select all new
            </Checkbox>
            {selectedIds.size > 0 && (
              <Popconfirm
                title={`Dismiss ${selectedIds.size} suggestion(s)?`}
                onConfirm={handleBulkDismiss}
              >
                <Button size="small" loading={isBulkDismissing}>
                  Dismiss selected ({selectedIds.size})
                </Button>
              </Popconfirm>
            )}
          </>
        )}
      </div>

      {isLoading ? (
        <Skeleton active />
      ) : sortedSuggestions.length === 0 ? (
        <Empty description="No suggestions" />
      ) : (
        <List
          dataSource={sortedSuggestions}
          pagination={
            sortedSuggestions.length > PAGE_SIZE
              ? { current: page, pageSize: PAGE_SIZE, onChange: setPage, showSizeChanger: false }
              : false
          }
          renderItem={(item) => (
            <List.Item key={item.id} actions={actionsFor(item)}>
              <List.Item.Meta
                avatar={
                  canManage && item.status === "NEW" ? (
                    <Checkbox
                      checked={selectedIds.has(item.id)}
                      onChange={() => toggleSet(setSelectedIds, item.id)}
                      aria-label={`Select ${item.suggestedTopic}`}
                    />
                  ) : undefined
                }
                title={
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="text-slate-100">{item.suggestedTopic}</span>
                    <Tag color={impactColor(item.impactScore)}>Impact {item.impactScore}</Tag>
                    <Tag>
                      {item.questionCount} question{item.questionCount === 1 ? "" : "s"}
                    </Tag>
                    <Tag>{item.status}</Tag>
                    {item.status === "DISMISSED" && (item.askedSinceDismissed ?? 0) > 0 && (
                      <Tag color="orange">
                        Asked {item.askedSinceDismissed} time{item.askedSinceDismissed === 1 ? "" : "s"} since dismissed
                      </Tag>
                    )}
                  </div>
                }
                description={renderDetails(item)}
              />
            </List.Item>
          )}
        />
      )}

      <Modal
        title="Create content from suggestion"
        open={promoteTarget !== null}
        onCancel={() => setPromoteTarget(null)}
        onOk={handlePromote}
        okText="Create draft"
        confirmLoading={isPromoting}
      >
        <p className="mb-3 text-sm text-slate-400">
          A draft article titled <strong>{promoteTarget?.suggestedTopic}</strong> will be created with the sample
          questions and Fin AI enabled. Fin only uses it after you publish it.
        </p>
        <label className="mb-1 block text-xs text-slate-500">Folder</label>
        <TreeSelect
          style={{ width: "100%" }}
          value={promoteFolderId ?? undefined}
          onChange={(value) => setPromoteFolderId((value as string | undefined) ?? null)}
          treeData={folderTreeData}
          placeholder="No folder (root)"
          allowClear
          treeDefaultExpandAll
          showSearch
          treeNodeFilterProp="title"
        />
      </Modal>
      </div>
    </div>
  );
}
