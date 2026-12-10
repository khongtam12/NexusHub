"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { Button, Skeleton, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import { ArrowLeftOutlined, LinkOutlined } from "@ant-design/icons";
import { usePermissions } from "@/hooks/use-permissions";
import { knowledgeContentService, type ContentSummaryResponse } from "@/services/knowledge-content.service";
import { knowledgeSourceService, type ConnectorKind, type SourceResponse } from "@/services/knowledge-source.service";
import { SourceSyncRunsPanel } from "./components/source-sync-runs-panel";
import { QUALITY_REASONS, syncErrorMessage } from "./lib/crawl-quality";

const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  PDF_UPLOAD: "PDF",
  WEBSITE_CRAWL: "Website",
  GITHUB: "GitHub",
};

const STATUS_COLORS: Record<string, string> = { DRAFT: "default", PUBLISHED: "green", ARCHIVED: "red" };
const SOURCE_STATUS_LABELS: Record<SourceResponse["syncStatus"], string> = {
  ACTIVE: "Up to date",
  BROKEN: "Needs attention",
  UNVERIFIED: "Not checked yet",
};

const PAGE_SIZE = 20;

export function SourceDetailPage() {
  const timezone = useWorkspaceTimezone();
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const canManage = hasPermission("knowledge:manage_sources");

  const [source, setSource] = useState<SourceResponse | null>(null);
  const [isLoadingSource, setIsLoadingSource] = useState(true);

  const [contents, setContents] = useState<ContentSummaryResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [isLoadingContents, setIsLoadingContents] = useState(true);
  const [changedOnly, setChangedOnly] = useState(false);

  useEffect(() => {
    let cancelled = false;
    knowledgeSourceService
      .listSources()
      .then((all) => {
        if (cancelled) return;
        setSource(all.find((s) => s.id === params.id) ?? null);
      })
      .finally(() => {
        if (!cancelled) setIsLoadingSource(false);
      });
    return () => {
      cancelled = true;
    };
  }, [params.id]);

  const loadContents = useCallback(async () => {
    setIsLoadingContents(true);
    try {
      const result = await knowledgeContentService.searchContent({
        sourceId: params.id,
        hasPendingChange: changedOnly ? true : undefined,
        page,
        size: PAGE_SIZE,
        sort: "updatedAt,desc",
      });
      setContents(result.items || []);
      setTotalElements(result.totalElements || 0);
    } catch (err) {
      console.error("Failed to load pages for this source", err);
    } finally {
      setIsLoadingContents(false);
    }
  }, [params.id, page, changedOnly]);

  useEffect(() => {
    queueMicrotask(() => void loadContents());
  }, [loadContents]);

  const columns: ColumnsType<ContentSummaryResponse> = [
    {
      title: "Title",
      key: "title",
      render: (_, c) => (
        <Button
          type="link"
          className="!h-auto !p-0 !text-left"
          onClick={() => router.push(`/dashboard/knowledge/contents/${c.id}`)}
        >
          {c.title || "Untitled"}
        </Button>
      ),
    },
    {
      title: "Status",
      key: "status",
      width: 110,
      render: (_, c) => <Tag color={STATUS_COLORS[c.status]}>{c.status}</Tag>,
    },
    {
      title: "Review",
      key: "reviewStatus",
      width: 130,
      render: (_, c) => {
        if (c.reviewStatus !== "PENDING_REVIEW") return c.reviewStatus;
        const reason = c.qualityFlag ? QUALITY_REASONS[c.qualityFlag] : null;
        return (
          <span className="flex flex-wrap gap-1">
            <Tag color="orange">Needs review</Tag>
            {reason && (
              <Tooltip title={reason.description}>
                <Tag color="volcano">{reason.label}</Tag>
              </Tooltip>
            )}
          </span>
        );
      },
    },
    {
      title: "Site status",
      key: "hasPendingChange",
      width: 140,
      render: (_, c) => (c.hasPendingChange ? <Tag color="gold">Changed on site</Tag> : null),
    },
    {
      title: "Source page",
      key: "externalRef",
      render: (_, c) =>
        c.externalRef ? (
          <a
            href={c.externalRef}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1 text-orange-300 hover:text-orange-200"
          >
            <LinkOutlined className="text-xs" />
            <span className="max-w-[320px] truncate">{c.externalRef}</span>
          </a>
        ) : (
          <span className="text-slate-500">—</span>
        ),
    },
    {
      title: "Updated",
      dataIndex: "updatedAt",
      key: "updatedAt",
      width: 160,
      render: (value?: string | null) => formatWorkspaceTimestamp(value, timezone),
    },
  ];

  if (isLoadingSource) {
    return (
      <div className="flex-1 overflow-y-auto p-6">
        <Skeleton active paragraph={{ rows: 4 }} />
      </div>
    );
  }

  if (!source) {
    return (
      <div className="flex-1 overflow-y-auto p-6">
        <Button icon={<ArrowLeftOutlined />} onClick={() => router.push("/dashboard/knowledge/sources/manage")}>
          Back
        </Button>
        <p className="mt-4 text-slate-400">Source not found.</p>
      </div>
    );
  }

  return (
    <div className="flex-1 overflow-y-auto p-6">
      <div className="mb-4 flex items-center gap-3">
        <Button type="text" icon={<ArrowLeftOutlined />} onClick={() => router.push("/dashboard/knowledge/sources/manage")} />
        <h1 className="text-lg font-semibold text-white">{source.name}</h1>
        <Tag>{CONNECTOR_LABELS[source.connectorKind]}</Tag>
        {source.syncStatus === "BROKEN" && syncErrorMessage(source.publicErrorCode, source.lastError) ? (
          <Tooltip title={syncErrorMessage(source.publicErrorCode, source.lastError)}>
            <Tag color="red">{SOURCE_STATUS_LABELS[source.syncStatus]}</Tag>
          </Tooltip>
        ) : (
          <Tag color={source.syncStatus === "ACTIVE" ? "green" : "default"}>
            {SOURCE_STATUS_LABELS[source.syncStatus]}
          </Tag>
        )}
        {source.pendingChangeCount > 0 && (
          <Tooltip title="The source site changed on these pages, but they are PUBLISHED so the system won't overwrite them. Click to filter.">
            <Tag
              color="gold"
              className="cursor-pointer"
              onClick={() => {
                setPage(0);
                setChangedOnly((prev) => !prev);
              }}
            >
              {changedOnly ? "Showing " : ""}
              {source.pendingChangeCount} pages changed at the source
            </Tag>
          </Tooltip>
        )}
      </div>

      <section className="mb-6">
        <h2 className="mb-1 text-sm font-medium text-slate-200">Content update history</h2>
        <p className="mb-3 text-xs text-slate-500">
          See when this source was checked and whether new content was copied into Knowledge.
        </p>
        <SourceSyncRunsPanel sourceId={source.id} sourceName={source.name} canSync={canManage} />
      </section>

      <section>
        <h2 className="mb-2 text-sm font-medium text-slate-300">
          Crawled pages {totalElements > 0 && <span className="text-slate-500">({totalElements})</span>}
        </h2>
        <Table<ContentSummaryResponse>
          rowKey="id"
          columns={columns}
          dataSource={contents}
          loading={isLoadingContents}
          pagination={{
            current: page + 1,
            pageSize: PAGE_SIZE,
            total: totalElements,
            showSizeChanger: false,
            onChange: (nextPage) => setPage(nextPage - 1),
          }}
        />
      </section>
    </div>
  );
}
