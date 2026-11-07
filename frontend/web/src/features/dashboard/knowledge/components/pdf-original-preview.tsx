"use client";

import { useEffect, useState } from "react";
import { Button, Spin } from "antd";
import { FilePdfOutlined, ReloadOutlined } from "@ant-design/icons";
import { knowledgeContentService } from "@/services/knowledge-content.service";

interface PdfOriginalPreviewProps {
  contentId: string;
  title: string;
  onShowExtracted: () => void;
}

export function PdfOriginalPreview({ contentId, title, onShowExtracted }: PdfOriginalPreviewProps) {
  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");

  useEffect(() => {
    let cancelled = false;
    let createdUrl: string | null = null;

    knowledgeContentService
      .getOriginalFile(contentId)
      .then((file) => {
        if (cancelled) return;
        createdUrl = URL.createObjectURL(file);
        setObjectUrl(createdUrl);
        setStatus("ready");
      })
      .catch(() => {
        if (!cancelled) setStatus("error");
      });

    return () => {
      cancelled = true;
      if (createdUrl) URL.revokeObjectURL(createdUrl);
    };
  }, [contentId, loadAttempt]);

  const retry = () => {
    setObjectUrl(null);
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

  if (status === "loading" || !objectUrl) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 text-sm text-slate-400">
        <Spin />
        <span>Loading original PDF...</span>
      </div>
    );
  }

  return (
    <div className="relative h-full w-full">
      <iframe src={objectUrl} title={`Original PDF - ${title}`} className="h-full w-full border-0" />
      <Button
        className="absolute right-4 top-4 shadow-lg"
        href={objectUrl}
        target="_blank"
        rel="noreferrer"
      >
        Open in new tab
      </Button>
    </div>
  );
}
