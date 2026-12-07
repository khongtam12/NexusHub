"use client";

import { useEffect, useState } from "react";
import { Button, Spin } from "antd";
import { ExportOutlined, FilePdfOutlined, ReloadOutlined } from "@ant-design/icons";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { knowledgeContentService } from "@/services/knowledge-content.service";

interface PdfOriginalPreviewProps {
  contentId: string;
  title: string;
  onShowExtracted: () => void;
}

export function PdfOriginalPreview(props: PdfOriginalPreviewProps) {
  const workspaceId = useActiveWorkspace();
  return <PdfOriginalViewer key={`${workspaceId}:${props.contentId}`} {...props} />;
}

function PdfOriginalViewer({ contentId, title, onShowExtracted }: PdfOriginalPreviewProps) {
  const [preview, setPreview] = useState<{ url: string; expiresAt: number } | null>(null);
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

  const retry = () => {
    setPreview(null);
    setStatus("loading");
    setLoadAttempt((value) => value + 1);
  };

  if (status === "error") {
    return (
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
  }

  if (status === "loading" || !preview) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 text-sm text-slate-400">
        <Spin />
        <span>Loading original PDF...</span>
      </div>
    );
  }

  // The toolbar sits above the iframe: the browser's own PDF toolbar draws over
  // anything layered on top of the frame.
  return (
    <div className="flex h-full w-full flex-col">
      <div className="flex shrink-0 justify-end border-b border-white/8 px-2 py-1">
        <Button
          size="small"
          type="text"
          icon={<ExportOutlined />}
          href={preview.url}
          target="_blank"
          rel="noopener noreferrer"
          onClick={(event) => {
            if (Date.now() >= preview.expiresAt) event.preventDefault();
          }}
        >
          Open in new tab
        </Button>
      </div>
      <iframe
        src={preview.url}
        title={`Original PDF - ${title}`}
        referrerPolicy="no-referrer"
        className="min-h-0 w-full flex-1 border-0"
      />
    </div>
  );
}
