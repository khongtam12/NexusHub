"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Empty, Progress, Skeleton, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import {
  knowledgeAnalyticsService,
  type ContentCitationRow,
} from "@/services/knowledge-analytics.service";

export function AnalyticsPage() {
  const router = useRouter();
  const [rows, setRows] = useState<ContentCitationRow[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const load = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await knowledgeAnalyticsService.getContentCitations();
      setRows(result.sort((a, b) => b.totalCitations - a.totalCitations));
    } catch (err) {
      console.error("Failed to load analytics", err);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const columns: ColumnsType<ContentCitationRow> = [
    {
      title: "Content",
      key: "title",
      render: (_, row) =>
        row.contentId ? (
          <Button type="link" className="px-0" onClick={() => router.push(`/dashboard/knowledge/contents/${row.contentId}`)}>
            {row.title || row.contentId}
          </Button>
        ) : (
          <Tooltip title="Content was deleted or is not tracked by knowledge-service">
            <span className="text-slate-500">{row.documentId}</span>
          </Tooltip>
        ),
    },
    {
      title: "Total citations",
      dataIndex: "totalCitations",
      key: "totalCitations",
      sorter: (a, b) => a.totalCitations - b.totalCitations,
    },
    {
      title: "Supported",
      key: "supportedRatio",
      render: (_, row) => (
        <Progress
          percent={Math.round(row.supportedRatio * 100)}
          size="small"
          status={row.supportedRatio < 0.5 ? "exception" : undefined}
        />
      ),
    },
    {
      title: "Unsupported",
      dataIndex: "unsupportedCount",
      key: "unsupportedCount",
      render: (count: number) => (count > 0 ? <Tag color="red">{count}</Tag> : count),
    },
    {
      title: "Conflicting",
      dataIndex: "conflictingCount",
      key: "conflictingCount",
      render: (count: number) => (count > 0 ? <Tag color="red">{count}</Tag> : count),
    },
  ];

  return (
    <div className="flex-1 overflow-y-auto p-6">
      <div className="mb-4">
        <h1 className="text-lg font-semibold text-white">Content performance</h1>
      </div>
      <p className="mb-4 text-xs text-slate-500">
        How often each article was cited by Fin AI, and how often the citation actually held up under verification.
        Unsupported/conflicting counts above zero are worth reviewing — the AI cited the article but its answer didn&apos;t
        match, which usually means the content is outdated or ambiguous.
      </p>

      {isLoading ? (
        <Skeleton active />
      ) : rows.length === 0 ? (
        <Empty description="No citations recorded yet" />
      ) : (
        <Table rowKey="documentId" columns={columns} dataSource={rows} pagination={false} />
      )}
    </div>
  );
}
