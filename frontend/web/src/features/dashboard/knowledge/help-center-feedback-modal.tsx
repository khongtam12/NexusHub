"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useState } from "react";
import { Button, Empty, Modal, Progress, Skeleton, Tag } from "antd";
import { helpCenterFeedbackReasonLabel } from "@/constants/help-center-feedback";
import {
  knowledgeAnalyticsService,
  type HelpCenterArticleFeedback,
} from "@/services/knowledge-analytics.service";

type Props = {
  contentId: string;
  title: string | null;
  days: number | null;
  onClose: () => void;
};

export function HelpCenterFeedbackModal({ contentId, title, days, onClose }: Props) {
  const timezone = useWorkspaceTimezone();
  const [feedback, setFeedback] = useState<HelpCenterArticleFeedback | null>(null);
  const [failed, setFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    let cancelled = false;
    knowledgeAnalyticsService
      .getHelpCenterArticleFeedback(contentId, days)
      .then((data) => {
        if (cancelled) return;
        setFeedback(data);
        setFailed(false);
      })
      .catch((err) => {
        if (cancelled) return;
        console.error("Failed to load article feedback", err);
        setFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, [contentId, days, reloadKey]);

  const retry = () => {
    setFailed(false);
    setFeedback(null);
    setReloadKey((k) => k + 1);
  };

  return (
    <Modal
      open
      title={`Not helpful feedback — ${title || contentId}`}
      onCancel={onClose}
      footer={null}
      width={640}
    >
      {failed ? (
        <Empty description="Failed to load feedback">
          <Button onClick={retry}>Retry</Button>
        </Empty>
      ) : !feedback ? (
        <Skeleton active />
      ) : feedback.notHelpfulCount === 0 ? (
        <Empty description="No 👎 votes in this period" />
      ) : (
        <>
          <div className="mb-5 space-y-2">
            {feedback.reasons.map((row) => (
              <div key={row.reason ?? "none"} className="flex items-center gap-3">
                <span className="w-48 shrink-0 text-sm">{helpCenterFeedbackReasonLabel(row.reason)}</span>
                <Progress
                  className="!m-0 flex-1"
                  percent={Math.round((row.count / feedback.notHelpfulCount) * 100)}
                  size="small"
                  format={() => String(row.count)}
                />
              </div>
            ))}
          </div>
          <div className="mb-2 text-xs text-slate-500">
            Latest comments{feedback.comments.length >= 50 ? " (50 most recent)" : ""}
          </div>
          {feedback.comments.length === 0 ? (
            <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No comments in this period" />
          ) : (
            <ul className="max-h-80 space-y-3 overflow-y-auto pr-1">
              {feedback.comments.map((item, index) => (
                <li key={`${item.submittedAt}-${index}`} className="rounded-md border border-white/10 p-3">
                  <div className="mb-1 flex items-center justify-between gap-2">
                    <Tag>{helpCenterFeedbackReasonLabel(item.reason)}</Tag>
                    <span className="text-[11px] text-slate-500">{formatWorkspaceTimestamp(item.submittedAt, timezone)}</span>
                  </div>
                  <p className="whitespace-pre-wrap break-words text-sm">{item.comment}</p>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </Modal>
  );
}
