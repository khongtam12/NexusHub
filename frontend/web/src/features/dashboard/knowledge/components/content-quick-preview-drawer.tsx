"use client";

import { useEffect, useState } from "react";
import { Button, Drawer, Segmented, Spin, Tag } from "antd";
import {
  CopyOutlined,
  ExportOutlined,
  FilePdfOutlined,
  LinkOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import {
  knowledgeContentService,
  type ContentResponse,
} from "@/services/knowledge-content.service";
import { PdfOriginalPreview } from "./pdf-original-preview";

const STATUS_COLORS: Record<string, string> = {
  DRAFT: "default",
  PUBLISHED: "green",
  ARCHIVED: "red",
};

function toPlainCopyText(body: string | null | undefined): string {
  if (!body) return "";
  return body
    .replace(/<br\s*\/?>/gi, "\n")
    .replace(/<\/(p|div|li|h[1-6]|tr)>/gi, "\n")
    .replace(/<[^>]+>/g, "")
    .replace(/&nbsp;/gi, " ")
    .replace(/&amp;/gi, "&")
    .replace(/&lt;/gi, "<")
    .replace(/&gt;/gi, ">")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

interface ContentQuickPreviewDrawerProps {
  contentId: string | null;
  onClose: () => void;
  onOpenFullPage: (id: string) => void;
}

export function ContentQuickPreviewDrawer({
  contentId,
  onClose,
  onOpenFullPage,
}: ContentQuickPreviewDrawerProps) {
  const timezone = useWorkspaceTimezone();
  const activeWorkspaceId = useActiveWorkspace();
  const [content, setContent] = useState<ContentResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [pdfTab, setPdfTab] = useState<"original" | "extracted">("original");

  useEffect(() => {
    if (!contentId) {
      setContent(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setPdfTab("original");
    knowledgeContentService
      .getContent(contentId)
      .then((res) => {
        if (!cancelled) setContent(res);
      })
      .catch(() => {
        if (!cancelled) {
          setContent(null);
          toast.error("Failed to load content preview.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contentId]);

  const plainBody = toPlainCopyText(content?.body);
  const isPdf =
    content?.source === "IMPORT" && content?.connectorKind === "PDF_UPLOAD";
  const showCopyText = Boolean(plainBody) && (!isPdf || pdfTab === "extracted");
  const helpCenterUrl =
    content &&
    activeWorkspaceId &&
    content.type === "PUBLIC_ARTICLE" &&
    content.status === "PUBLISHED" &&
    content.helpcenterEnabled
      ? `${typeof window !== "undefined" ? window.location.origin : ""}/help/${activeWorkspaceId}/${content.id}`
      : null;

  const handleCopy = async () => {
    if (!plainBody) return;
    try {
      await navigator.clipboard.writeText(plainBody);
      toast.success("Copied content text to clipboard.");
    } catch {
      toast.error("Could not copy to clipboard.");
    }
  };

  const handleCopyLink = async () => {
    if (!helpCenterUrl) return;
    try {
      await navigator.clipboard.writeText(helpCenterUrl);
      toast.success("Copied Help Center link to clipboard.");
    } catch {
      toast.error("Could not copy link.");
    }
  };

  return (
    <Drawer
      open={Boolean(contentId)}
      onClose={onClose}
      width={760}
      title={
        <div className="flex items-center gap-2 min-w-0">
          {isPdf && <FilePdfOutlined className="text-red-400 shrink-0" />}
          <span className="truncate font-semibold text-white">
            {content?.title || (loading ? "Loading..." : "Quick preview")}
          </span>
        </div>
      }
      extra={
        content && (
          <div className="flex items-center gap-2">
            {helpCenterUrl && (
              <Button
                size="small"
                icon={<LinkOutlined />}
                onClick={handleCopyLink}
              >
                Copy link
              </Button>
            )}
            {showCopyText && (
              <Button size="small" icon={<CopyOutlined />} onClick={handleCopy}>
                Copy text
              </Button>
            )}
            <Button
              size="small"
              type="primary"
              icon={<ExportOutlined />}
              onClick={() => {
                const targetId = content.id;
                onClose();
                onOpenFullPage(targetId);
              }}
            >
              Open full page
            </Button>
          </div>
        )
      }
      styles={{
        body: {
          display: "flex",
          flexDirection: "column",
          padding: "16px 20px",
          overflow: "hidden",
        },
      }}
    >
      {loading ? (
        <div className="flex flex-1 items-center justify-center">
          <Spin />
        </div>
      ) : !content ? (
        <div className="flex flex-1 items-center justify-center text-sm text-slate-400">
          Could not load this document.
        </div>
      ) : (
        <div className="flex min-h-0 flex-1 flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 pb-3 text-xs text-slate-400">
            <div className="flex flex-wrap items-center gap-2">
              <Tag color={STATUS_COLORS[content.status]} className="!m-0">
                {content.status}
              </Tag>
              {content.finEnabled && (
                <Tag color="orange" className="!m-0">
                  Fin AI
                </Tag>
              )}
              {content.copilotEnabled && (
                <Tag color="blue" className="!m-0">
                  Copilot
                </Tag>
              )}
              <span>
                Updated {formatWorkspaceTimestamp(content.updatedAt, timezone)}
              </span>
            </div>
            {isPdf && (
              <Segmented
                size="small"
                value={pdfTab}
                onChange={(val) => setPdfTab(val as "original" | "extracted")}
                options={[
                  { label: "Original PDF", value: "original" },
                  { label: "Extracted text", value: "extracted" },
                ]}
              />
            )}
          </div>

          {isPdf && pdfTab === "original" ? (
            <div className="min-h-0 flex-1 overflow-hidden rounded-lg border border-white/10 bg-white/[0.02]">
              <PdfOriginalPreview
                key={content.id}
                contentId={content.id}
                title={content.title}
                onShowExtracted={() => setPdfTab("extracted")}
              />
            </div>
          ) : (
            <div className="min-h-0 flex-1 overflow-y-auto rounded-lg border border-white/10 bg-[#0d0e14] p-4">
              {plainBody ? (
                <div className="whitespace-pre-wrap text-sm leading-relaxed text-slate-200">
                  {plainBody}
                </div>
              ) : (
                <p className="text-sm text-slate-500">
                  No text content available.
                </p>
              )}
            </div>
          )}
        </div>
      )}
    </Drawer>
  );
}
