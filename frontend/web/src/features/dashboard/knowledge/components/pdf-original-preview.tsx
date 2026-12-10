"use client";

import { useEffect, useState, type ReactNode } from "react";
import { Button, Spin, Tooltip } from "antd";
import {
  CompressOutlined,
  ExpandOutlined,
  ExportOutlined,
  FilePdfOutlined,
  ReloadOutlined,
} from "@ant-design/icons";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { knowledgeContentService } from "@/services/knowledge-content.service";

interface PdfOriginalPreviewProps {
  contentId: string;
  title: string;
  /** Shown on the toolbar row, left of the viewer actions. */
  heading?: ReactNode;
  onShowExtracted: () => void;
}

export function PdfOriginalPreview(props: PdfOriginalPreviewProps) {
  const workspaceId = useActiveWorkspace();
  return <PdfOriginalViewer key={`${workspaceId}:${props.contentId}`} {...props} />;
}

function PdfOriginalViewer({ contentId, title, heading, onShowExtracted }: PdfOriginalPreviewProps) {
  const [preview, setPreview] = useState<{ url: string; expiresAt: number } | null>(null);
  const [expanded, setExpanded] = useState(false);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");

  useEffect(() => {
    const controller = new AbortController();
    let timer: number | undefined;
    let renewAt = Infinity;

    async function loadPreview() {
      try {
        const { url, expiresAt } = await knowledgeContentService.getOriginalFileUrl(contentId, controller.signal);
        if (controller.signal.aborted) return;
        const link = new URL(url);
        const deadline = Date.parse(expiresAt);
        const remaining = deadline - Date.now();
        if (link.protocol !== "https:" || link.username || link.password ||
            !Number.isFinite(remaining) || remaining <= 0) {
          throw new Error("Invalid PDF preview link");
        }
        setPreview({ url: link.href, expiresAt: deadline });
        setStatus("ready");

        // Leave the current iframe visible while requesting a fresh link.
        const delay = Math.max(1_000, remaining - Math.min(10_000, remaining / 10));
        renewAt = Date.now() + delay;
        timer = window.setTimeout(renewIfDue, delay);
      } catch {
        if (!controller.signal.aborted) setStatus("error");
      }
    }

    function renewIfDue() {
      if (document.hidden || !Number.isFinite(renewAt)) return;
      window.clearTimeout(timer);
      const delay = renewAt - Date.now();
      if (delay > 0) {
        timer = window.setTimeout(renewIfDue, delay);
        return;
      }
      renewAt = Infinity; // A timer and visibility change must not both renew.
      void loadPreview();
    }

    document.addEventListener("visibilitychange", renewIfDue);
    void loadPreview();
    return () => {
      controller.abort();
      window.clearTimeout(timer);
      document.removeEventListener("visibilitychange", renewIfDue);
    };
  }, [contentId, loadAttempt]);

  useEffect(() => {
    if (!expanded) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setExpanded(false);
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [expanded]);

  const retry = () => {
    setPreview(null);
    setStatus("loading");
    setLoadAttempt((value) => value + 1);
  };

  let viewer: ReactNode;
  if (status === "error") {
    viewer = (
      <div className="flex h-full flex-col items-center justify-center gap-4 px-6 text-center">
        <div className="flex size-14 items-center justify-center rounded-2xl bg-red-500/10 text-2xl text-red-300">
          <FilePdfOutlined />
        </div>
        <div>
          <p className="font-medium text-white">Could not display the original PDF</p>
          <p className="mt-1 max-w-md text-sm text-slate-400">
            The source file may be temporarily unavailable. You can retry or continue with the extracted content.
          </p>
        </div>
        <div className="flex flex-wrap justify-center gap-2">
          <Button icon={<ReloadOutlined />} onClick={retry}>
            Retry
          </Button>
          <Button type="primary" onClick={onShowExtracted}>
            Show extracted content
          </Button>
        </div>
      </div>
    );
  } else if (status === "loading" || !preview) {
    viewer = (
      <div className="flex h-full flex-col items-center justify-center gap-3 text-sm text-slate-400">
        <Spin />
        <span>Loading original PDF...</span>
      </div>
    );
  } else {
    // "#view=FitH" asks the browser's viewer to fit the page width; the fragment
    // never reaches the server, so the signed link stays valid.
    viewer = (
      <iframe
        src={`${preview.url}#view=FitH`}
        title={`Original PDF - ${title}`}
        referrerPolicy="no-referrer"
        className="h-full w-full border-0"
      />
    );
  }

  // The actions sit above the iframe: the browser's own PDF toolbar draws over
  // anything layered on top of the frame. Expanding only restyles this wrapper,
  // so the iframe keeps its loaded document and scroll position.
  return (
    <div
      className={
        expanded
          ? "fixed inset-0 z-[200] flex flex-col gap-3 bg-[#0B0D12] p-4"
          : "flex min-h-0 flex-1 flex-col gap-3"
      }
      role={expanded ? "dialog" : undefined}
      aria-modal={expanded || undefined}
      aria-label={expanded ? `Original PDF - ${title}` : undefined}
    >
      <div className="flex shrink-0 items-center gap-2">
        <div className="min-w-0 flex-1">{heading}</div>
        {status === "ready" && preview && (
          <div className="flex shrink-0 items-center gap-1">
            <Tooltip title="Open in new tab">
              <Button
                type="text"
                icon={<ExportOutlined />}
                aria-label="Open in new tab"
                href={preview.url}
                target="_blank"
                rel="noopener noreferrer"
                onClick={(event) => {
                  if (Date.now() >= preview.expiresAt) event.preventDefault();
                }}
              />
            </Tooltip>
            <Tooltip title={expanded ? "Exit expanded view (Esc)" : "Expand view"}>
              <Button
                type="text"
                icon={expanded ? <CompressOutlined /> : <ExpandOutlined />}
                aria-label={expanded ? "Exit expanded view" : "Expand view"}
                aria-pressed={expanded}
                onClick={() => setExpanded((value) => !value)}
              />
            </Tooltip>
          </div>
        )}
      </div>
      <div className="min-h-0 flex-1 overflow-hidden rounded-lg border border-white/8 bg-white/[0.02]">
        {viewer}
      </div>
    </div>
  );
}
