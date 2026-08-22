"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Popconfirm, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import { ArrowLeftOutlined, PlusOutlined, ReloadOutlined, DeleteOutlined } from "@ant-design/icons";
import dayjs from "dayjs";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeSourceService,
  type ConnectorKind,
  type SourceResponse,
} from "@/services/knowledge-source.service";
import { CreateSourceModal } from "./components/create-source-modal";

const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  PDF_UPLOAD: "PDF",
  WEBSITE_CRAWL: "Website",
  CONFLUENCE: "Confluence",
  NOTION: "Notion",
  GURU: "Guru",
  ZENDESK: "Zendesk",
};

const STATUS_COLORS: Record<SourceResponse["syncStatus"], string> = {
  ACTIVE: "green",
  BROKEN: "red",
  UNVERIFIED: "default",
};

// F2 (knowledge-f2-sources-tabs-plan-v0.1.md §5 F2.5) -- bảng phẳng cũ ở
// `/dashboard/knowledge/sources` chuyển nguyên trạng vào đây, trở thành
// màn chi tiết phía sau CTA "Manage" của trang tổng quan theo tab kênh.
// Chỉ thêm 1 việc: đọc `?connectorKind=` từ URL để lọc client-side (dữ
// liệu đã tải đủ trường qua listSources(), không cần đổi backend).
export function ManageSourcesPage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const connectorFilter = searchParams.get("connectorKind") as ConnectorKind | null;
  const { hasPermission } = usePermissions();
  const canManage = hasPermission("knowledge:manage_sources");

  const [sources, setSources] = useState<SourceResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [syncingId, setSyncingId] = useState<string | null>(null);
  const [deletingId, setDeletingId] = useState<string | null>(null);
  const [lastSyncedContentId, setLastSyncedContentId] = useState<string | null>(null);

  const loadSources = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await knowledgeSourceService.listSources();
      setSources(result);
    } catch (err) {
      console.error("Failed to load sources", err);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadSources();
  }, [loadSources]);

  const visibleSources = connectorFilter ? sources.filter((s) => s.connectorKind === connectorFilter) : sources;

  const handleSync = async (source: SourceResponse) => {
    setSyncingId(source.id);
    try {
      const result = await knowledgeSourceService.syncSource(source.id);
      switch (result.outcome) {
        case "CREATED":
        case "UPDATED": {
          const verb = result.outcome === "CREATED" ? "Created" : "Updated";
          toast.success(`${verb} content from "${source.name}"`);
          if (result.contentId) {
            setLastSyncedContentId(result.contentId);
          }
          break;
        }
        case "SKIPPED_ALREADY_PUBLISHED":
          toast.warning(result.message || "Already up to date, skipped");
          break;
        case "FAILED":
          toast.error(result.message || "Sync failed");
          break;
      }
      loadSources();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Sync failed");
    } finally {
      setSyncingId(null);
    }
  };

  const handleDelete = async (id: string) => {
    setDeletingId(id);
    try {
      await knowledgeSourceService.deleteSource(id);
      toast.success("Source deleted");
      loadSources();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to delete source");
    } finally {
      setDeletingId(null);
    }
  };

  const columns: ColumnsType<SourceResponse> = [
    { title: "Name", dataIndex: "name", key: "name" },
    {
      title: "Type",
      dataIndex: "connectorKind",
      key: "connectorKind",
      render: (kind: ConnectorKind) => <Tag>{CONNECTOR_LABELS[kind]}</Tag>,
    },
    {
      title: "Status",
      key: "syncStatus",
      render: (_, source) => {
        const tag = <Tag color={STATUS_COLORS[source.syncStatus]}>{source.syncStatus}</Tag>;
        return source.syncStatus === "BROKEN" && source.lastError ? (
          <Tooltip title={source.lastError}>{tag}</Tooltip>
        ) : (
          tag
        );
      },
    },
    {
      title: "Last synced",
      dataIndex: "lastSyncedAt",
      key: "lastSyncedAt",
      render: (value?: string | null) => (value ? dayjs(value).format("YYYY-MM-DD HH:mm") : "Never"),
    },
    {
      // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1 mục 5) --
      // link cố định, không phụ thuộc banner tạm thời `lastSyncedContentId`
      // (mất ngay khi tắt/reload trang).
      title: "Content",
      key: "content",
      render: (_, source) =>
        source.lastContentId ? (
          <Button
            size="small"
            type="link"
            className="!px-0"
            onClick={() => router.push(`/dashboard/knowledge/contents/${source.lastContentId}`)}
          >
            Open content
          </Button>
        ) : (
          <span className="text-slate-500">Not synced yet</span>
        ),
    },
    {
      title: "",
      key: "actions",
      width: 140,
      render: (_, source) =>
        canManage && (
          <div className="flex items-center gap-2">
            <Tooltip title="Sync now">
              <Button
                size="small"
                icon={<ReloadOutlined />}
                loading={syncingId === source.id}
                onClick={() => handleSync(source)}
              />
            </Tooltip>
            <Popconfirm
              title="Delete this source?"
              description="Already-created content will not be deleted."
              onConfirm={() => handleDelete(source.id)}
              okButtonProps={{ danger: true }}
            >
              <Button size="small" danger icon={<DeleteOutlined />} loading={deletingId === source.id} />
            </Popconfirm>
          </div>
        ),
    },
  ];

  return (
    <div className="flex-1 overflow-y-auto p-6">
      <div className="mb-4 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Button
            type="text"
            icon={<ArrowLeftOutlined />}
            onClick={() => router.push("/dashboard/knowledge/sources")}
          />
          <h1 className="text-lg font-semibold text-white">
            {connectorFilter ? `Manage sources — ${CONNECTOR_LABELS[connectorFilter]}` : "Manage sources"}
          </h1>
        </div>
        {canManage && (
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setShowCreateModal(true)}>
            New source
          </Button>
        )}
      </div>

      {lastSyncedContentId && (
        <div className="mb-4 flex items-center justify-between rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-4 py-2 text-sm text-emerald-300">
          <span>Sync produced new content.</span>
          <div className="flex items-center gap-3">
            <Button
              size="small"
              type="link"
              onClick={() => router.push(`/dashboard/knowledge/contents/${lastSyncedContentId}`)}
            >
              View content
            </Button>
            <button
              type="button"
              className="text-emerald-300/70 hover:text-emerald-200"
              onClick={() => setLastSyncedContentId(null)}
            >
              ✕
            </button>
          </div>
        </div>
      )}

      <Table
        rowKey="id"
        tableLayout="fixed"
        columns={columns}
        dataSource={visibleSources}
        loading={isLoading}
        pagination={false}
      />

      {showCreateModal && (
        <CreateSourceModal
          initialConnectorKind={connectorFilter ?? undefined}
          onClose={() => setShowCreateModal(false)}
          onCreated={() => {
            setShowCreateModal(false);
            loadSources();
          }}
        />
      )}
    </div>
  );
}
