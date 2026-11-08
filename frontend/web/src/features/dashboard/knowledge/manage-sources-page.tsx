"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Modal, Table, Tag, Tooltip } from "antd";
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

const STATUS_LABELS: Record<SourceResponse["syncStatus"], string> = {
  ACTIVE: "Up to date",
  BROKEN: "Needs attention",
  UNVERIFIED: "Not checked yet",
};

function isGithubConnected(source: SourceResponse): boolean {
  try {
    const config = JSON.parse(source.config) as { connectionId?: string };
    return Boolean(config.connectionId);
  } catch {
    return false;
  }
}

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

  const [activeRuns, setActiveRuns] = useState<Record<string, string>>({});

  const seedActiveRun = (sourceId?: string, runId?: string) => {
    if (sourceId && runId) {
      setActiveRuns((prev) => ({ ...prev, [sourceId]: runId }));
    }
  };

  const seedActiveRuns = (runs?: Array<{ sourceId: string; runId: string }>) => {
    if (!runs?.length) return;
    setActiveRuns((prev) => ({
      ...prev,
      ...Object.fromEntries(runs.map(({ sourceId, runId }) => [sourceId, runId])),
    }));
  };

  useEffect(() => {
    const justCreatedSourceId = searchParams.get("justCreatedSourceId");
    const justCreatedRunId = searchParams.get("justCreatedRunId");
    if (justCreatedSourceId && justCreatedRunId) {
      queueMicrotask(() => seedActiveRun(justCreatedSourceId, justCreatedRunId));
      const nextParams = new URLSearchParams(searchParams);
      nextParams.delete("justCreatedSourceId");
      nextParams.delete("justCreatedRunId");
      router.replace(`/dashboard/knowledge/sources/manage?${nextParams.toString()}`);
    }
  }, [router, searchParams]);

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
    queueMicrotask(() => void loadSources());
  }, [loadSources]);

  const visibleSources = connectorFilter ? sources.filter((s) => s.connectorKind === connectorFilter) : sources;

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
          {}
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
          Content status
          <Tooltip title="Shows whether this source was checked successfully. This is separate from whether individual articles are published.">
            <InfoCircleOutlined className="cursor-help text-slate-400" />
          </Tooltip>
        </span>
      ),
      key: "syncStatus",
      render: (_, source) => {
        const tag = <Tag color={STATUS_COLORS[source.syncStatus]}>{STATUS_LABELS[source.syncStatus]}</Tag>;
        return source.syncStatus === "BROKEN" && source.lastError ? (
          <Tooltip title={source.lastError}>{tag}</Tooltip>
        ) : (
          tag
        );
      },
    },
    {
      title: "Progress / Last checked",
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
            {source.lastSyncedAt ? formatServerTime(source.lastSyncedAt) : "Not checked yet"}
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
          <span className="text-slate-500">Check this source to create content</span>
        ),
    },
    {
      title: "",
      key: "actions",
      width: 180,
      render: (_, source) =>
        canManage && (
          <div className="flex items-center gap-2">
            <Tooltip title="Check for content updates now">
              <Button
                size="small"
                icon={<ReloadOutlined />}
                loading={Boolean(activeRuns[source.id])}
                disabled={Boolean(activeRuns[source.id])}
                onClick={() => handleSync(source)}
              />
            </Tooltip>
            <Tooltip title="View update history">
              <Button size="small" icon={<HistoryOutlined />} onClick={() => setHistorySource(source)} />
            </Tooltip>
            <Tooltip title="Edit">
              <Button size="small" icon={<EditOutlined />} onClick={() => setEditingSource(source)} />
            </Tooltip>
            <Tooltip title="Delete source">
              <Button
                size="small"
                danger
                icon={<DeleteOutlined />}
                onClick={() => setDeletingSource(source)}
              />
            </Tooltip>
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

      {}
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
          onCreated={(sourceId, runId, startedRuns) => {
            setShowCreateModal(false);
            seedActiveRun(sourceId, runId);
            seedActiveRuns(startedRuns);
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
        title={historySource ? `Update history — ${historySource.name}` : "Update history"}
        open={historySource !== null}
        onCancel={() => setHistorySource(null)}
        footer={null}
        width={720}
      >
        {historySource && (
          <SourceSyncRunsPanel
            sourceId={historySource.id}
            sourceName={historySource.name}
            canSync={canManage}
            onSyncStarted={(runId) => seedActiveRun(historySource.id, runId)}
          />
        )}
      </Modal>
    </div>
  );
}
