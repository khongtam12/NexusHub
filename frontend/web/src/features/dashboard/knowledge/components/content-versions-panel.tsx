"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useState } from "react";
import { App, Button, Collapse, Empty, Skeleton, Tag } from "antd";
import { HistoryOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { knowledgeContentService, type ContentVersionResponse } from "@/services/knowledge-content.service";

interface ContentVersionsPanelProps {
  contentId: string;
  onRestored: () => void;
  canRestore: boolean;
  /** Changes whenever the content is saved, so the list refetches without a page reload. */
  refreshKey?: string;
}

const TRIGGER_LABELS: Record<string, string> = { PUBLISH: "Published", EDIT: "Edited", RESTORE: "Restored" };

export function ContentVersionsPanel({ contentId, onRestored, canRestore, refreshKey }:ContentVersionsPanelProps) {
  const timezone = useWorkspaceTimezone();
  const { modal } = App.useApp();
  const [loaded, setLoaded] = useState<{ contentId: string; versions: ContentVersionResponse[] } | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [restoringId, setRestoringId] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    knowledgeContentService
      .listVersions(contentId)
      .then((data) => {
        if (!cancelled) setLoaded({ contentId, versions: data });
      })
      .catch(() => {
        if (!cancelled) setLoaded({ contentId, versions: [] });
      });
    return () => {
      cancelled = true;
    };
  }, [contentId, reloadKey, refreshKey]);

  const isLoading = loaded?.contentId !== contentId;
  const versions = loaded?.versions ?? [];

  const handleRestore = async (version: ContentVersionResponse) => {
    setRestoringId(version.id);
    try {
      await knowledgeContentService.restoreVersion(contentId, version.id);
      toast.success(`Restored to the "${version.titleSnapshot}" version`);
      setReloadKey((key) => key + 1);
      onRestored();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to restore this version");
    } finally {
      setRestoringId(null);
    }
  };

  if (isLoading) return <Skeleton active paragraph={{ rows: 3 }} />;
  if (versions.length === 0) {
    return <Empty description="No published versions yet" styles={{ image: { height: 48 } }} />;
  }

  return (
    <Collapse
      accordion
      size="small"
      items={versions.map((v, index) => ({
        key: v.id,
        label: (
          <div className="flex items-center justify-between gap-2 text-xs">
            <span className="text-slate-200">{v.titleSnapshot}</span>
            {index === 0 && <Tag color="green">Latest</Tag>}
          </div>
        ),
        children: (
          <div className="space-y-2 text-xs text-slate-400">
            <div className="flex items-center justify-between">
              <span>
                {TRIGGER_LABELS[v.triggerType ?? "PUBLISH"]} {formatWorkspaceTimestamp(v.createdAt, timezone)} by{" "}
                {v.editedBy}
              </span>
              {canRestore && index > 0 && (
                <Button
                  size="small"
                  icon={<HistoryOutlined />}
                  loading={restoringId === v.id}
                  onClick={() =>
                    modal.confirm({
                      title: `Restore to "${v.titleSnapshot}"?`,
                      content: "The current content will be replaced by this version. You can restore another version later.",
                      okText: "Restore",
                      onOk: () => handleRestore(v),
                    })
                  }
                >
                  Restore
                </Button>
              )}
            </div>
            <pre className="max-h-48 overflow-y-auto whitespace-pre-wrap rounded bg-black/20 p-2 text-slate-300">
              {v.bodySnapshot}
            </pre>
          </div>
        ),
      }))}
    />
  );
}
