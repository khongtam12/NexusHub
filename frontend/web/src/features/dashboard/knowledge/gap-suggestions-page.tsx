"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Empty, List, Popconfirm, Segmented, Skeleton, Tag } from "antd";
import { PlusOutlined, SyncOutlined } from "@ant-design/icons";
import { formatServerTime, fromNowServer } from "@/lib/datetime";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeGapSuggestionService,
  type GapDetectionRun,
  type GapSuggestionResponse,
  type GapSuggestionStatus,
} from "@/services/knowledge-gap-suggestion.service";

const RUN_POLL_INTERVAL_MS = 3000;

function describeRun(run: GapDetectionRun): string {
  const when = fromNowServer(run.finishedAt ?? run.startedAt);
  if (run.status === "RUNNING") return `Detection running (started ${fromNowServer(run.startedAt)})…`;
  if (run.status === "FAILED") return `Last run failed ${when}${run.error ? `: ${run.error}` : ""}`;
  const waiting =
    run.handoffsWaitingForReply > 0
      ? ` · ${run.handoffsWaitingForReply} handoff(s) still waiting for a teammate reply`
      : "";
  const merged = run.suggestionsMerged > 0 ? ` · ${run.suggestionsMerged} merged into existing` : "";
  return `Last run ${when} · ${run.handoffsProcessed} handoff(s) checked · ${run.suggestionsCreated} new suggestion(s)${merged}${waiting}`;
}

const FILTERS: { label: string; value: GapSuggestionStatus | "ALL" }[] = [
  { label: "New", value: "NEW" },
  { label: "Dismissed", value: "DISMISSED" },
  { label: "Promoted", value: "PROMOTED" },
  { label: "All", value: "ALL" },
];

function impactColor(score: number): string {
  if (score >= 70) return "red";
  if (score >= 40) return "gold";
  return "default";
}

export function GapSuggestionsPage() {
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const canManage = hasPermission("knowledge:manage_content");

  const [status, setStatus] = useState<GapSuggestionStatus | "ALL">("NEW");
  const [suggestions, setSuggestions] = useState<GapSuggestionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [dismissingId, setDismissingId] = useState<string | null>(null);
  const [promotingId, setPromotingId] = useState<string | null>(null);
  const [lastRun, setLastRun] = useState<GapDetectionRun | null>(null);
  const [isStartingRun, setIsStartingRun] = useState(false);
  const pollingRunId = useRef<string | null>(null);

  const loadSuggestions = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await knowledgeGapSuggestionService.listSuggestions(
        status === "ALL" ? undefined : status
      );
      setSuggestions(result.sort((a, b) => b.impactScore - a.impactScore));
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

  useEffect(() => {
    knowledgeGapSuggestionService
      .getLastRun()
      .then(setLastRun)
      .catch((err) => console.error("Failed to load last gap detection run", err));
  }, []);

  // Đang chạy → hỏi lại last-run tới khi xong, rồi báo kết quả và tải lại danh sách.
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
        loadSuggestions();
      } catch (err) {
        console.error("Failed to poll gap detection run", err);
      }
    }, RUN_POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
  }, [lastRun, loadSuggestions]);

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

  const isRunning = lastRun?.status === "RUNNING";

  const handleDismiss = async (id: string) => {
    setDismissingId(id);
    try {
      await knowledgeGapSuggestionService.dismissSuggestion(id);
      toast.success("Suggestion dismissed");
      loadSuggestions();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to dismiss");
    } finally {
      setDismissingId(null);
    }
  };

  const handlePromote = async (item: GapSuggestionResponse) => {
    setPromotingId(item.id);
    try {
      const updated = await knowledgeGapSuggestionService.promoteSuggestion(item.id);
      toast.success("Draft created from suggestion");
      if (updated.promotedContentId) {
        router.push(`/dashboard/knowledge/contents/${updated.promotedContentId}`);
      } else {
        loadSuggestions();
      }
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create content");
    } finally {
      setPromotingId(null);
    }
  };

  return (
    <div className="flex-1 overflow-y-auto p-6">
      <div className="mb-4 flex items-center justify-between gap-3">
        <h1 className="text-lg font-semibold text-white">Content gap suggestions</h1>
        {canManage && (
          <Button
            icon={<SyncOutlined spin={isRunning} />}
            loading={isStartingRun}
            disabled={isRunning}
            onClick={handleRunDetection}
          >
            {isRunning ? "Running…" : "Run detection now"}
          </Button>
        )}
      </div>
      {lastRun && (
        <p className={`mb-2 text-xs ${lastRun.status === "FAILED" ? "text-red-400" : "text-slate-400"}`}>
          {describeRun(lastRun)}
        </p>
      )}
      <p className="mb-4 text-xs text-slate-500">
        Questions Fin handed off to a teammate where the teammate&apos;s answer isn&apos;t covered by existing content,
        ranked by impact.
        &quot;Create content from this&quot; creates an internal draft pre-filled with the topic and sample questions,
        pending review before it&apos;s published. Detection runs automatically every hour and only looks at
        handoffs older than 2 hours, so teammates have time to reply.
      </p>

      <Segmented
        className="mb-4"
        value={status}
        onChange={(v) => setStatus(v as GapSuggestionStatus | "ALL")}
        options={FILTERS}
      />

      {isLoading ? (
        <Skeleton active />
      ) : suggestions.length === 0 ? (
        <Empty description="No suggestions" />
      ) : (
        <List
          dataSource={suggestions}
          renderItem={(item) => (
            <List.Item
              key={item.id}
              actions={
                item.status === "NEW" && canManage
                  ? [
                      <Button
                        key="create"
                        size="small"
                        icon={<PlusOutlined />}
                        loading={promotingId === item.id}
                        onClick={() => handlePromote(item)}
                      >
                        Create content from this
                      </Button>,
                      <Popconfirm
                        key="dismiss"
                        title="Dismiss this suggestion?"
                        onConfirm={() => handleDismiss(item.id)}
                      >
                        <Button size="small" loading={dismissingId === item.id}>
                          Dismiss
                        </Button>
                      </Popconfirm>,
                    ]
                  : item.status === "PROMOTED" && item.promotedContentId
                    ? [
                        <Button
                          key="view"
                          size="small"
                          type="link"
                          onClick={() => router.push(`/dashboard/knowledge/contents/${item.promotedContentId}`)}
                        >
                          View content
                        </Button>,
                      ]
                    : []
              }
            >
              <List.Item.Meta
                title={
                  <div className="flex items-center gap-2">
                    <span className="text-slate-100">{item.suggestedTopic}</span>
                    <Tag color={impactColor(item.impactScore)}>Impact {item.impactScore}</Tag>
                    <Tag>{item.questionCount} question{item.questionCount === 1 ? "" : "s"}</Tag>
                    <Tag>{item.status}</Tag>
                  </div>
                }
                description={
                  <div className="text-xs text-slate-500">
                    <div>
                      Detected {formatServerTime(item.detectedAt)}
                      {item.lastSeenAt && item.lastSeenAt !== item.detectedAt && (
                        <> · Last asked {fromNowServer(item.lastSeenAt)}</>
                      )}
                    </div>
                    {item.sampleQueries.length > 0 && (
                      <div className="mt-1">
                        Sample questions: {item.sampleQueries.slice(0, 3).join(" · ")}
                      </div>
                    )}
                  </div>
                }
              />
            </List.Item>
          )}
        />
      )}
    </div>
  );
}
