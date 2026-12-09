"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useState } from "react";
import Link from "next/link";
import { Button, Skeleton, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import { ReloadOutlined, SyncOutlined } from "@ant-design/icons";

import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  knowledgeSourceService,
  type SourceSyncRunResponse,
  type SourceSyncRunStatus,
} from "@/services/knowledge-source.service";
import { useTeammateNames } from "../hooks/use-teammate-names";
import { QUALITY_REVIEW_HREF, describeSkipReasons, syncErrorMessage } from "../lib/crawl-quality";

interface SourceSyncRunsPanelProps {
  sourceId: string;
  sourceName?: string;
  refreshKey?: number;
  canSync?: boolean;
  onSyncStarted?: (runId: string) => void;
}

const STATUS_LABELS: Record<SourceSyncRunStatus, string> = {
  PENDING: "Waiting",
  RUNNING: "Checking",
  SUCCEEDED: "Up to date",
  PARTIAL: "Review needed",
  FAILED: "Failed",
};

const STATUS_COLORS: Record<SourceSyncRunStatus, string> = {
  PENDING: "default",
  RUNNING: "blue",
  SUCCEEDED: "green",
  PARTIAL: "orange",
  FAILED: "red",
};

function progressSummary(run: SourceSyncRunResponse): string {
  if (run.status === "PENDING") return "Waiting to start";
  if (run.status === "RUNNING" && run.pagesFound === 0) return "Looking for content…";

  const checked = run.pagesCreated
    + run.pagesUpdated
    + run.pagesUnchanged
    + run.pagesSkipped
    + run.pagesFailed;
  const details: string[] = [];
  if (run.pagesCreated > 0) details.push(`${run.pagesCreated} added`);
  if (run.pagesUpdated > 0) details.push(`${run.pagesUpdated} updated`);
  if (run.pagesUnchanged > 0) details.push(`${run.pagesUnchanged} unchanged`);
  if (run.pagesFlagged > 0) details.push(`${run.pagesFlagged} need review`);
  const skipped = describeSkipReasons(run.skipReasons);
  if (skipped) details.push(`skipped: ${skipped}`);
  if (run.pagesFailed > 0) details.push(`${run.pagesFailed} failed`);
  if (run.pagesMissing > 0) details.push(`${run.pagesMissing} no longer found`);
  if (run.imagesMirrored > 0) details.push(`${run.imagesMirrored} images copied`);

  const total = run.pagesFound || checked;
  const lead = `${checked}/${total || "?"} ${total === 1 ? "page" : "pages"} checked`;
  return details.length > 0 ? `${lead} · ${details.join(" · ")}` : lead;
}

export function SourceSyncRunsPanel({
  sourceId,
  sourceName,
  refreshKey,
  canSync = false,
  onSyncStarted,
}: SourceSyncRunsPanelProps) {
  const timezone = useWorkspaceTimezone();
  const [runs, setRuns] = useState<SourceSyncRunResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [isStarting, setIsStarting] = useState(false);
  const [localRefreshKey, setLocalRefreshKey] = useState(0);
  const { resolve } = useTeammateNames();

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;

    const load = async () => {
      try {
        const data = await knowledgeSourceService.listRuns(sourceId, 10);
        if (cancelled) return;
        setRuns(data);
        setLoadFailed(false);
        setIsLoading(false);
        const hasActive = data.some((run) => run.status === "PENDING" || run.status === "RUNNING");
        if (hasActive) timer = setTimeout(load, 2000);
      } catch {
        if (!cancelled) {
          setLoadFailed(true);
          setIsLoading(false);
        }
      }
    };

    queueMicrotask(() => {
      if (cancelled) return;
      setIsLoading(true);
      void load();
    });
    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [sourceId, refreshKey, localRefreshKey]);

  const startSync = async () => {
    setIsStarting(true);
    try {
      const { runId } = await knowledgeSourceService.syncSource(sourceId);
      onSyncStarted?.(runId);
      setLocalRefreshKey((current) => current + 1);
      toast.success(`Checking ${sourceName ? `"${sourceName}"` : "this source"} for updates.`);
    } catch (error) {
      toast.error(error instanceof ApiError ? error.message : "The source could not be checked.");
    } finally {
      setIsStarting(false);
    }
  };

  if (isLoading) return <Skeleton active paragraph={{ rows: 3 }} />;

  if (loadFailed) {
    return (
      <div className="rounded-xl border border-amber-500/20 bg-amber-500/[0.06] px-5 py-6 text-center">
        <p className="text-sm font-medium text-amber-200">Update history could not be loaded</p>
        <p className="mt-1 text-xs text-slate-400">Check the service connection, then try again.</p>
        <Button className="mt-4" icon={<ReloadOutlined />} onClick={() => setLocalRefreshKey((key) => key + 1)}>
          Try again
        </Button>
      </div>
    );
  }

  const columns: ColumnsType<SourceSyncRunResponse> = [
    {
      title: "Result",
      key: "status",
      width: 120,
      render: (_, run) => {
        const tag = <Tag color={STATUS_COLORS[run.status]}>{STATUS_LABELS[run.status]}</Tag>;
        const message = syncErrorMessage(run.publicErrorCode, run.lastError);
        return message ? <Tooltip title={message}>{tag}</Tooltip> : tag;
      },
    },
    {
      title: "What changed",
      key: "progress",
      render: (_, run) => (
        <span className="text-xs leading-5 text-slate-300">
          {progressSummary(run)}
          {run.pagesFlagged > 0 && (
            <>
              {" · "}
              <Link href={QUALITY_REVIEW_HREF} className="text-orange-400 hover:text-orange-300">
                Review flagged pages
              </Link>
            </>
          )}
        </span>
      ),
    },
    {
      title: "Started by",
      dataIndex: "triggeredBy",
      key: "triggeredBy",
      width: 145,
      render: (value: string) =>
        value === "SCHEDULER"
          ? <Tag>Automatic schedule</Tag>
          : <span className="text-xs text-slate-300">{resolve(value)}</span>,
    },
    {
      title: "Started",
      dataIndex: "startedAt",
      key: "startedAt",
      width: 150,
      render: (value?: string | null) => <span className="text-xs text-slate-300">{formatWorkspaceTimestamp(value, timezone)}</span>,
    },
  ];

  if (runs.length === 0) {
    return (
      <div className="rounded-xl border border-dashed border-slate-600 bg-slate-900/40 px-6 py-9 text-center">
        <span className="mx-auto flex h-11 w-11 items-center justify-center rounded-full bg-blue-500/10 text-blue-300">
          <SyncOutlined className="text-lg" />
        </span>
        <h3 className="mt-4 text-sm font-semibold text-white">This source has not been checked yet</h3>
        <p className="mx-auto mt-2 max-w-md text-xs leading-5 text-slate-400">
          Check it once to copy the latest pages, files, and images into Knowledge. You can then review the content before the AI uses it.
        </p>
        {canSync && (
          <Button type="primary" className="mt-5" icon={<SyncOutlined />} loading={isStarting} onClick={() => void startSync()}>
            Check for content now
          </Button>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 rounded-lg border border-white/8 bg-white/[0.025] px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
        <p className="max-w-xl text-xs leading-5 text-slate-400">
          Each check copies new or changed content into Knowledge. Existing published content is never overwritten without review.
        </p>
        {canSync && (
          <Button icon={<SyncOutlined />} loading={isStarting} onClick={() => void startSync()}>
            Check for updates
          </Button>
        )}
      </div>
      <Table<SourceSyncRunResponse> rowKey="id" size="small" columns={columns} dataSource={runs} pagination={false} />
    </div>
  );
}
