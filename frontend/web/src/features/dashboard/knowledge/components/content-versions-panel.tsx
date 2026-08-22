"use client";

import { useEffect, useState } from "react";
import { Collapse, Empty, Skeleton, Tag } from "antd";
import dayjs from "dayjs";
import { knowledgeContentService, type ContentVersionResponse } from "@/services/knowledge-content.service";

interface ContentVersionsPanelProps {
  contentId: string;
}

// Chỉ ghi version mỗi lần publish (không ghi mỗi lần lưu draft -- xem
// KnowledgeContentVersion.java), nên danh sách này là lịch sử các lần
// PUBLISHED, không phải mọi thay đổi.
export function ContentVersionsPanel({ contentId }: ContentVersionsPanelProps) {
  const [versions, setVersions] = useState<ContentVersionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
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
  }, [contentId]);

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
            <div>Published {dayjs(v.createdAt).format("YYYY-MM-DD HH:mm")}</div>
            <div>By {v.editedBy}</div>
            <pre className="max-h-48 overflow-y-auto whitespace-pre-wrap rounded bg-black/20 p-2 text-slate-300">
              {v.bodySnapshot}
            </pre>
          </div>
        ),
      }))}
    />
  );
}
