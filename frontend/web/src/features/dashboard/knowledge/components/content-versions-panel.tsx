"use client";

import { useEffect, useState } from "react";
import { App, Button, Collapse, Empty, Skeleton, Tag } from "antd";
import { HistoryOutlined } from "@ant-design/icons";
import { formatServerTime } from "@/lib/datetime";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { knowledgeContentService, type ContentVersionResponse } from "@/services/knowledge-content.service";

interface ContentVersionsPanelProps {
  contentId: string;
  // Giai đoạn E4 (knowledge-w1-master-execution-plan-v1.0.md, nối C6) --
  // restore đổi title/body ở BACKEND; panel này chỉ hiển thị lịch sử, không
  // giữ state title/body của content. Gọi callback để trang cha (
  // content-editor-page.tsx) tự load() lại, thấy nội dung mới ngay.
  onRestored: () => void;
}

// Chỉ ghi version mỗi lần publish (không ghi mỗi lần lưu draft -- xem
// KnowledgeContentVersion.java), nên danh sách này là lịch sử các lần
// PUBLISHED, không phải mọi thay đổi.
const TRIGGER_LABELS: Record<string, string> = { PUBLISH: "Published", EDIT: "Edited", RESTORE: "Restored" };

export function ContentVersionsPanel({ contentId, onRestored }: ContentVersionsPanelProps) {
  const { modal } = App.useApp();
  const [versions, setVersions] = useState<ContentVersionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [restoringId, setRestoringId] = useState<string | null>(null);

  const load = () => {
    let cancelled = false;
    setIsLoading(true);
    knowledgeContentService
      .listVersions(contentId)
      .then((data) => {
        if (!cancelled) setVersions(data);
      })
      .catch(() => {
        if (!cancelled) setVersions([]);
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  };

  useEffect(load, [contentId]);

  const handleRestore = async (version: ContentVersionResponse) => {
    setRestoringId(version.id);
    try {
      await knowledgeContentService.restoreVersion(contentId, version.id);
      toast.success(`Restored to the "${version.titleSnapshot}" version`);
      load();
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
                {TRIGGER_LABELS[v.triggerType ?? "PUBLISH"]} {formatServerTime(v.createdAt)} by{" "}
                {v.editedBy}
              </span>
              {/* Bản mới nhất (index 0) chính là trạng thái hiện tại -- snapshot
                  được ghi SAU khi mutate (KnowledgeContentService.java), nên
                  restore về nó không có tác dụng nhìn thấy được. Chỉ cho restore
                  từ phần tử thứ 2 trở đi (§C6 Hai bẫy của kế hoạch). */}
              {index > 0 && (
                <Button
                  size="small"
                  icon={<HistoryOutlined />}
                  loading={restoringId === v.id}
                  onClick={() =>
                    modal.confirm({
                      title: `Restore to "${v.titleSnapshot}"?`,
                      content: "Nội dung hiện tại sẽ bị thay bằng bản này. Có thể restore lại bản khác sau.",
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
