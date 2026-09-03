"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Modal, Popconfirm, Table, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import {
  ArrowLeftOutlined,
  EditOutlined,
  HistoryOutlined,
  InfoCircleOutlined,
  LockOutlined,
  PlusOutlined,
  ReloadOutlined,
  DeleteOutlined,
} from "@ant-design/icons";
import { formatServerTime } from "@/lib/datetime";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeSourceService,
  type ConnectorKind,
  type SourceResponse,
  type SourceSyncRunResponse,
} from "@/services/knowledge-source.service";
import { CreateSourceModal } from "./components/create-source-modal";
import { EditSourceModal } from "./components/edit-source-modal";
import { DeleteSourceDialog } from "./components/delete-source-dialog";
import { SourceProgressCell } from "./components/source-progress-cell";
import { SourceSyncRunsPanel } from "./components/source-sync-runs-panel";
import { GithubConnectionPanel } from "./components/github-connection-panel";
import { GithubRepoPickerModal } from "./components/github-repo-picker-modal";
import { GithubEntryChoiceModal } from "./components/github-entry-choice-modal";
import { useGithubSourceEntry } from "./hooks/use-github-source-entry";

const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  PDF_UPLOAD: "PDF",
  WEBSITE_CRAWL: "Website",
  GITHUB: "GitHub",
};

const STATUS_COLORS: Record<SourceResponse["syncStatus"], string> = {
  ACTIVE: "green",
  BROKEN: "red",
  UNVERIFIED: "default",
};

// Giai đoạn B6 (D4) -- config là chuỗi JSON thô, không phải field riêng
// trên SourceResponse. Parse hỏng (không đáng lẽ xảy ra, nhưng config là dữ
// liệu tự do) -> coi như KHÔNG connected, không để lỗi hiển thị làm vỡ bảng.
function isGithubConnected(source: SourceResponse): boolean {
  try {
    const config = JSON.parse(source.config) as { connectionId?: string };
    return Boolean(config.connectionId);
  } catch {
    return false;
  }
}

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
  const [editingSource, setEditingSource] = useState<SourceResponse | null>(null);
  const [deletingSource, setDeletingSource] = useState<SourceResponse | null>(null);
  const [historySource, setHistorySource] = useState<SourceResponse | null>(null);
  // Giai đoạn B6.1 -- nút "New source" chung cũng phải qua gate này khi
  // đang lọc GITHUB, cùng lý do đã sửa ở new-content-entry-modal.tsx: bấm
  // nút quen tay không được rơi vào form gõ tay nếu đã connect (panel ngay
  // phía trên đã hiện "Connected as X" mà nút này lại không biết).
  const {
    repoPickerConnectionId,
    closeRepoPicker,
    showEntryChoice,
    closeEntryChoice,
    openGithubEntry,
    isCheckingGithubConnection,
  } = useGithubSourceEntry();

  const handleNewSourceClick = () => {
    if (connectorFilter === "GITHUB") {
      openGithubEntry();
      return;
    }
    setShowCreateModal(true);
  };

  // Giai đoạn E2 (knowledge-w1-master-execution-plan-v1.0.md, nối D7) --
  // sourceId -> runId đang theo dõi. key=runId ở SourceProgressCell (bên
  // dưới) đảm bảo đổi run thì component progress được MOUNT LẠI, không giữ
  // state cũ của run trước.
  const [activeRuns, setActiveRuns] = useState<Record<string, string>>({});

  // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D6)
  // -- gọi ngay sau khi CreateSourceModal/GithubRepoPickerModal tạo xong,
  // để SourceProgressCell hiện tiến trình NGAY, không đợi bấm "Sync now"
  // lại. sourceId/runId có thể undefined (batch PDF, hoặc sync đầu lỗi
  // thẳng) -- bỏ qua im lặng, không phải lỗi.
  const seedActiveRun = (sourceId?: string, runId?: string) => {
    if (sourceId && runId) {
      setActiveRuns((prev) => ({ ...prev, [sourceId]: runId }));
    }
  };

  // Giai đoạn B7 (D8) -- new-content-entry-modal.tsx tạo GitHub source xong
  // thì ĐIỀU HƯỚNG HẲN sang trang này (router.push), không truyền callback
  // trực tiếp được như 2 nơi ở trên -- gắn sourceId/runId vào query string,
  // đọc lại đúng 1 lần lúc mount, rồi xoá khỏi URL (tránh set lại nếu
  // người dùng reload/back sau đó).
  useEffect(() => {
    const justCreatedSourceId = searchParams.get("justCreatedSourceId");
    const justCreatedRunId = searchParams.get("justCreatedRunId");
    if (justCreatedSourceId && justCreatedRunId) {
      seedActiveRun(justCreatedSourceId, justCreatedRunId);
      const nextParams = new URLSearchParams(searchParams);
      nextParams.delete("justCreatedSourceId");
      nextParams.delete("justCreatedRunId");
      router.replace(`/dashboard/knowledge/sources/manage?${nextParams.toString()}`);
    }
    // Chỉ đọc lúc mount -- searchParams đổi liên tục do chính router.replace
    // ở đây, không được lặp lại.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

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

  // Giai đoạn E2 -- KHÔNG chờ-chặn tới khi crawl xong nữa (khác bản thích
  // ứng tối thiểu ở Giai đoạn D6): chỉ khởi động run rồi để
  // SourceProgressCell tự poll và vẽ tiến độ ngay trong bảng.
  const handleSync = async (source: SourceResponse) => {
    try {
      const { runId } = await knowledgeSourceService.syncSource(source.id);
      setActiveRuns((prev) => ({ ...prev, [source.id]: runId }));
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Sync failed");
    }
  };

  const handleSyncDone = (source: SourceResponse, run: SourceSyncRunResponse) => {
    setActiveRuns((prev) => {
      const next = { ...prev };
      delete next[source.id];
      return next;
    });
    const summary = `${run.pagesCreated} new, ${run.pagesUpdated} updated, ${run.pagesUnchanged} unchanged`;
    if (run.status === "SUCCEEDED") {
      toast.success(`Synced "${source.name}": ${summary}`);
    } else if (run.status === "PARTIAL") {
      toast.warning(`Synced "${source.name}": ${summary}, ${run.pagesFailed} failed`);
    } else if (run.status === "FAILED") {
      toast.error(run.lastError || "Sync failed");
    }
    loadSources();
  };

  const columns: ColumnsType<SourceResponse> = [
    {
      title: "Name",
      dataIndex: "name",
      key: "name",
      render: (name: string, source) => (
        <Button type="link" className="!h-auto !p-0 !text-left" onClick={() => router.push(`/dashboard/knowledge/sources/manage/${source.id}`)}>
          {name}
        </Button>
      ),
    },
    {
      title: "Type",
      key: "connectorKind",
      render: (_, source) => (
        <Tag>
          {CONNECTOR_LABELS[source.connectorKind]}
          {/* Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D4) --
              "GitHub" trần trùi trụi không phân biệt được public repo (B4,
              dán tay) với repo riêng tư qua connect account (B5) -- cả 2
              cùng connectorKind=GITHUB, chỉ khác config.connectionId. */}
          {source.connectorKind === "GITHUB" && isGithubConnected(source) && (
            <Tooltip title="Connected via GitHub account (can access private repos)">
              <LockOutlined className="ml-1" />
            </Tooltip>
          )}
        </Tag>
      ),
    },
    {
      title: (
        <span className="inline-flex items-center gap-1">
          Status
          <Tooltip title="Trạng thái ĐỒNG BỘ của nguồn này (khác trạng thái xuất bản của từng bài content nó tạo ra). ACTIVE: lần sync gần nhất chạy thành công (kể cả khi nội dung các bài vẫn đang DRAFT chờ duyệt). BROKEN: lần sync gần nhất thất bại hoàn toàn — xem lỗi ở tooltip trên badge. UNVERIFIED: nguồn vừa tạo, chưa từng chạy sync lần nào.">
            <InfoCircleOutlined className="cursor-help text-slate-400" />
          </Tooltip>
        </span>
      ),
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
      // Giai đoạn E2 -- thanh tiến độ khi có run đang chạy do CHÍNH tab này
      // khởi động; ngoài ra hiện "Last synced" như trước. Lịch sử run đầy
      // đủ (kể cả run do lịch tự động kích, Giai đoạn H) nằm ở nút History.
      title: "Progress / Last synced",
      key: "progress",
      render: (_, source) =>
        activeRuns[source.id] ? (
          <SourceProgressCell
            key={activeRuns[source.id]}
            sourceId={source.id}
            runId={activeRuns[source.id]}
            onDone={(run) => handleSyncDone(source, run)}
          />
        ) : (
          <span className="text-sm text-slate-400">
            {source.lastSyncedAt ? formatServerTime(source.lastSyncedAt) : "Never synced"}
          </span>
        ),
    },
    {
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
      width: 180,
      render: (_, source) =>
        canManage && (
          <div className="flex items-center gap-2">
            <Tooltip title="Sync now">
              <Button
                size="small"
                icon={<ReloadOutlined />}
                loading={Boolean(activeRuns[source.id])}
                disabled={Boolean(activeRuns[source.id])}
                onClick={() => handleSync(source)}
              />
            </Tooltip>
            <Tooltip title="Sync history">
              <Button size="small" icon={<HistoryOutlined />} onClick={() => setHistorySource(source)} />
            </Tooltip>
            <Tooltip title="Edit">
              <Button size="small" icon={<EditOutlined />} onClick={() => setEditingSource(source)} />
            </Tooltip>
            <Popconfirm
              title="Delete this source?"
              onConfirm={() => setDeletingSource(source)}
              okText="Continue"
              cancelText="Cancel"
            >
              <Button size="small" danger icon={<DeleteOutlined />} />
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
          <Button
            type="primary"
            icon={<PlusOutlined />}
            loading={isCheckingGithubConnection}
            onClick={handleNewSourceClick}
          >
            New source
          </Button>
        )}
      </div>

      {/* B5 P4 -- luôn hiện, KHÔNG phụ thuộc connectorFilter. Trước đây chỉ
          hiện khi filter=GITHUB (chỉ set được qua đúng 1 đường vào: thẻ
          "GitHub (connect account)" ở New content) -- vào trang này bằng
          cách khác (nút "Manage sources" thường, back, bookmark...) thì
          panel biến mất hoàn toàn, người dùng không tìm thấy đâu để quản lý
          kết nối. Phát hiện lúc người dùng test tay 2026-08-31. */}
      <GithubConnectionPanel canManage={canManage} onSourceCreated={loadSources} />

      <Table
        rowKey="id"
        tableLayout="fixed"
        columns={columns}
        dataSource={visibleSources}
        loading={isLoading}
        pagination={false}
      />

      {repoPickerConnectionId && (
        <GithubRepoPickerModal
          connectionId={repoPickerConnectionId}
          onClose={closeRepoPicker}
          onCreated={(sourceId, runId) => {
            closeRepoPicker();
            seedActiveRun(sourceId, runId);
            loadSources();
          }}
        />
      )}

      {showEntryChoice && (
        <GithubEntryChoiceModal
          onClose={closeEntryChoice}
          onChoosePublicRepo={() => {
            closeEntryChoice();
            setShowCreateModal(true);
          }}
        />
      )}

      {showCreateModal && (
        <CreateSourceModal
          initialConnectorKind={connectorFilter ?? undefined}
          onClose={() => setShowCreateModal(false)}
          onCreated={(sourceId, runId) => {
            setShowCreateModal(false);
            seedActiveRun(sourceId, runId);
            loadSources();
          }}
        />
      )}

      {editingSource && (
        <EditSourceModal
          source={editingSource}
          onClose={() => setEditingSource(null)}
          onUpdated={() => {
            setEditingSource(null);
            loadSources();
          }}
        />
      )}

      {deletingSource && (
        <DeleteSourceDialog
          source={deletingSource}
          onClose={() => setDeletingSource(null)}
          onDeleted={() => {
            setDeletingSource(null);
            loadSources();
          }}
        />
      )}

      <Modal
        title={historySource ? `Sync history — ${historySource.name}` : "Sync history"}
        open={historySource !== null}
        onCancel={() => setHistorySource(null)}
        footer={null}
        width={720}
      >
        {historySource && <SourceSyncRunsPanel sourceId={historySource.id} />}
      </Modal>
    </div>
  );
}
