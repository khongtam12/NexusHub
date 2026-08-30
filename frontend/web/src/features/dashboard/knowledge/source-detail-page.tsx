"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { Button, Skeleton, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import { ArrowLeftOutlined, LinkOutlined } from "@ant-design/icons";
import { formatServerTime } from "@/lib/datetime";
import { knowledgeContentService, type ContentSummaryResponse } from "@/services/knowledge-content.service";
import { knowledgeSourceService, type ConnectorKind, type SourceResponse } from "@/services/knowledge-source.service";
import { SourceSyncRunsPanel } from "./components/source-sync-runs-panel";

const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  PDF_UPLOAD: "PDF",
  WEBSITE_CRAWL: "Website",
  CONFLUENCE: "Confluence",
  NOTION: "Notion",
  GURU: "Guru",
  ZENDESK: "Zendesk",
};

const STATUS_COLORS: Record<string, string> = { DRAFT: "default", PUBLISHED: "green", ARCHIVED: "red" };

const PAGE_SIZE = 20;

// Giai đoạn E6 (knowledge-w1-master-execution-plan-v1.0.md, nối D) -- "trang
// chi tiết nguồn: danh sách trang đã crawl (lọc theo sourceId), trạng thái
// từng trang, link tới URL gốc". Không có GET /sources/{id} riêng ở backend
// (chỉ có list) -- tìm trong listSources() như manage-sources-page.tsx đã
// làm, dữ liệu nhỏ theo tenant nên không cần endpoint riêng cho việc này.
export function SourceDetailPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();

  const [source, setSource] = useState<SourceResponse | null>(null);
  const [isLoadingSource, setIsLoadingSource] = useState(true);

  const [contents, setContents] = useState<ContentSummaryResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [isLoadingContents, setIsLoadingContents] = useState(true);
  // Giai đoạn G0.3 (knowledge-w1-master-execution-plan-v1.0.md §DEC-1) --
  // toggle filter đi kèm badge "N trang đã thay đổi trên nguồn".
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
    loadContents();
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
      render: (_, c) => (c.reviewStatus === "PENDING_REVIEW" ? <Tag color="orange">Needs review</Tag> : c.reviewStatus),
    },
    {
      // Giai đoạn G0.3 (§DEC-1) -- đúng khuôn cột "Review" ở trên, báo trang
      // đã đổi trên site nhưng không tự ghi đè (content đang PUBLISHED).
      title: "Site status",
      key: "hasPendingChange",
      width: 140,
      render: (_, c) => (c.hasPendingChange ? <Tag color="gold">Changed on site</Tag> : null),
    },
    {
      // Giai đoạn D8 -- URL trang gốc, cùng field citation của Fin dùng.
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
      render: (value?: string | null) => formatServerTime(value),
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
        {source.syncStatus === "BROKEN" && source.lastError ? (
          <Tooltip title={source.lastError}>
            <Tag color="red">BROKEN</Tag>
          </Tooltip>
        ) : (
          <Tag color={source.syncStatus === "ACTIVE" ? "green" : "default"}>{source.syncStatus}</Tag>
        )}
        {source.pendingChangeCount > 0 && (
          // Giai đoạn G0.3 (knowledge-w1-master-execution-plan-v1.0.md
          // §DEC-1) -- G bị bỏ (không có ai/nhịp duyệt cụ thể, 2026-08-30):
          // chỉ báo, không tự ghi đè gì. Bấm để lọc đúng các trang đó.
          <Tooltip title="Site nguồn đã đổi ở những trang này, nhưng đang PUBLISHED nên hệ thống không tự ghi đè. Bấm để lọc.">
            <Tag
              color="gold"
              className="cursor-pointer"
              onClick={() => {
                setPage(0);
                setChangedOnly((prev) => !prev);
              }}
            >
              {changedOnly ? "Showing " : ""}
              {source.pendingChangeCount} trang đã thay đổi trên nguồn
            </Tag>
          </Tooltip>
        )}
      </div>

      <section className="mb-6">
        <h2 className="mb-2 text-sm font-medium text-slate-300">Sync history</h2>
        <SourceSyncRunsPanel sourceId={source.id} />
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
