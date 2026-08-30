"use client";

import { useEffect, useState } from "react";
import { Empty, Skeleton, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import { formatServerTime } from "@/lib/datetime";
import { knowledgeSourceService, type SourceSyncRunResponse, type SourceSyncRunStatus } from "@/services/knowledge-source.service";

interface SourceSyncRunsPanelProps {
  sourceId: string;
  // Bump để ép tải lại từ ngoài (vd. sau khi 1 lần sync mới vừa hoàn tất).
  refreshKey?: number;
}

const STATUS_COLORS: Record<SourceSyncRunStatus, string> = {
  PENDING: "default",
  RUNNING: "blue",
  SUCCEEDED: "green",
  PARTIAL: "orange",
  FAILED: "red",
};

// Giai đoạn E2 (knowledge-w1-master-execution-plan-v1.0.md, nối D7) --
// lịch sử run, mới nhất trước. Tự poll khi có run đang PENDING/RUNNING để
// danh sách tự cập nhật mà không cần người dùng bấm refresh tay.
export function SourceSyncRunsPanel({ sourceId, refreshKey }: SourceSyncRunsPanelProps) {
  const [runs, setRuns] = useState<SourceSyncRunResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;

    const load = async () => {
      try {
        const data = await knowledgeSourceService.listRuns(sourceId, 10);
        if (cancelled) return;
        setRuns(data);
        setIsLoading(false);
        const hasActive = data.some((r) => r.status === "PENDING" || r.status === "RUNNING");
        if (hasActive) {
          timer = setTimeout(load, 2000);
        }
      } catch {
        if (!cancelled) setIsLoading(false);
      }
    };
    setIsLoading(true);
    load();

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [sourceId, refreshKey]);

  if (isLoading) return <Skeleton active paragraph={{ rows: 3 }} />;
  if (runs.length === 0) return <Empty description="No sync runs yet" styles={{ image: { height: 48 } }} />;

  const columns: ColumnsType<SourceSyncRunResponse> = [
    {
      title: "Status",
      key: "status",
      width: 110,
      render: (_, run) => {
        const tag = <Tag color={STATUS_COLORS[run.status]}>{run.status}</Tag>;
        return run.lastError ? <Tooltip title={run.lastError}>{tag}</Tooltip> : tag;
      },
    },
    {
      title: "Progress",
      key: "progress",
      render: (_, run) =>
        // Bất biến pagesFound = created+updated+unchanged+skipped+failed
        // (Xác nhận #6 Giai đoạn D) -- hiển thị đúng công thức đó, không suy
        // ra 1 con số % giả (backend không trả %, chỉ trả từng cột).
        run.status === "PENDING" ? (
          <span className="text-slate-500">Queued…</span>
        ) : (
          <span className="text-xs text-slate-300">
            {run.pagesCreated + run.pagesUpdated + run.pagesUnchanged + run.pagesSkipped + run.pagesFailed} /{" "}
            {run.pagesFound || "?"} pages
            {run.pagesCreated > 0 && ` · ${run.pagesCreated} new`}
            {run.pagesUpdated > 0 && ` · ${run.pagesUpdated} updated`}
            {run.pagesUnchanged > 0 && ` · ${run.pagesUnchanged} unchanged`}
            {run.pagesFailed > 0 && ` · ${run.pagesFailed} failed`}
            {run.pagesMissing > 0 && ` · ${run.pagesMissing} missing`}
          </span>
        ),
    },
    {
      title: "Triggered by",
      dataIndex: "triggeredBy",
      key: "triggeredBy",
      width: 120,
      render: (value: string) => (value === "SCHEDULER" ? <Tag>Scheduled</Tag> : value),
    },
    {
      title: "Started",
      dataIndex: "startedAt",
      key: "startedAt",
      width: 150,
      render: (value?: string | null) => formatServerTime(value),
    },
  ];

  return <Table<SourceSyncRunResponse> rowKey="id" size="small" columns={columns} dataSource={runs} pagination={false} />;
}
