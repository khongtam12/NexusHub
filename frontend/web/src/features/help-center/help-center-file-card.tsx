"use client";

import { useState, type ReactNode } from "react";
import axios from "axios";
import {
  DownloadOutlined,
  EyeOutlined,
  FileExcelOutlined,
  FileImageOutlined,
  FileOutlined,
  FilePdfOutlined,
  FilePptOutlined,
  FileTextOutlined,
  FileWordOutlined,
  FileZipOutlined,
  LoadingOutlined,
} from "@ant-design/icons";
import type {
  PublicFileInfo,
  PublicFileKind,
  PublicFileMode,
  PublicFileUrl,
} from "@/services/knowledge-public.service";

const KIND_ICONS: Record<PublicFileKind, { icon: ReactNode; tone: string; label: string }> = {
  pdf: { icon: <FilePdfOutlined />, tone: "bg-red-50 text-red-600", label: "PDF" },
  doc: { icon: <FileWordOutlined />, tone: "bg-blue-50 text-blue-600", label: "Document" },
  sheet: { icon: <FileExcelOutlined />, tone: "bg-emerald-50 text-emerald-600", label: "Spreadsheet" },
  slide: { icon: <FilePptOutlined />, tone: "bg-orange-50 text-orange-600", label: "Presentation" },
  image: { icon: <FileImageOutlined />, tone: "bg-violet-50 text-violet-600", label: "Image" },
  text: { icon: <FileTextOutlined />, tone: "bg-slate-100 text-slate-600", label: "Text" },
  archive: { icon: <FileZipOutlined />, tone: "bg-amber-50 text-amber-600", label: "Archive" },
  other: { icon: <FileOutlined />, tone: "bg-slate-100 text-slate-600", label: "File" },
};

export function formatFileSize(bytes?: number | null): string | null {
  if (!bytes || bytes <= 0) return null;
  const units = ["B", "KB", "MB", "GB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${value >= 10 || unit === 0 ? Math.round(value) : value.toFixed(1)} ${units[unit]}`;
}

/** Signed links expire within minutes, so they are requested only when the reader clicks. */
export type FileUrlLoader = (mode: PublicFileMode) => Promise<PublicFileUrl>;

function requireHttps(url: string): string {
  const link = new URL(url);
  if (link.protocol !== "https:" || link.username || link.password) throw new Error("Unsafe file link");
  return link.href;
}

function errorMessage(error: unknown): string {
  if (axios.isAxiosError(error) && error.response?.status === 429) {
    return "Too many requests. Try again in a minute.";
  }
  return "This file is not available right now.";
}

interface HelpCenterFileCardProps {
  file: PublicFileInfo;
  loadUrl: FileUrlLoader;
  /** "inline" sits inside a paragraph of an article; "full" is the main block of a file-based article. */
  variant?: "full" | "inline";
}

export function HelpCenterFileCard({ file, loadUrl, variant = "full" }: HelpCenterFileCardProps) {
  const [busy, setBusy] = useState<PublicFileMode | null>(null);
  const [error, setError] = useState<string | null>(null);
  const kind = KIND_ICONS[file.kind] ?? KIND_ICONS.other;
  const details = [kind.label, formatFileSize(file.sizeBytes)].filter(Boolean).join(" · ");

  const open = async (mode: PublicFileMode) => {
    setError(null);
    setBusy(mode);
    // Open the tab during the click so pop-up blockers allow it, then point it at the signed link.
    const tab = mode === "view" ? window.open("", "_blank") : null;
    if (tab) tab.opener = null;
    try {
      const href = requireHttps((await loadUrl(mode)).url);
      if (tab) {
        tab.location.replace(href);
      } else {
        // Download links carry Content-Disposition: attachment, so the page stays where it is.
        const anchor = document.createElement("a");
        anchor.href = href;
        anchor.rel = "noopener noreferrer";
        document.body.appendChild(anchor);
        anchor.click();
        anchor.remove();
      }
    } catch (err) {
      tab?.close();
      setError(errorMessage(err));
    } finally {
      setBusy(null);
    }
  };

  const actions = (
    <span className="flex shrink-0 items-center gap-1.5">
      {file.previewable && (
        <button
          type="button"
          onClick={() => void open("view")}
          disabled={busy !== null}
          className="inline-flex items-center gap-1.5 rounded-md border border-slate-200 bg-white px-2.5 py-1 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-60"
        >
          {busy === "view" ? <LoadingOutlined /> : <EyeOutlined />}
          View
        </button>
      )}
      <button
        type="button"
        onClick={() => void open("download")}
        disabled={busy !== null}
        aria-label={`Download ${file.fileName}`}
        className="inline-flex items-center gap-1.5 rounded-md bg-slate-900 px-2.5 py-1 text-sm font-medium text-white hover:bg-slate-700 disabled:opacity-60"
      >
        {busy === "download" ? <LoadingOutlined /> : <DownloadOutlined />}
        Download
      </button>
    </span>
  );

  // Spans only: the inline card is rendered inside a markdown paragraph, where block elements are invalid.
  return (
    <span
      className={
        variant === "full"
          ? "flex flex-col gap-2 rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
          : "my-2 flex flex-col gap-1.5 rounded-lg border border-slate-200 bg-slate-50/60 px-3 py-2.5"
      }
    >
      <span className="flex flex-wrap items-center gap-3">
        <span
          className={`flex shrink-0 items-center justify-center rounded-lg ${kind.tone} ${
            variant === "full" ? "size-11 text-xl" : "size-9 text-lg"
          }`}
          aria-hidden
        >
          {kind.icon}
        </span>
        <span className="flex min-w-0 flex-1 flex-col">
          <span className="truncate font-medium text-slate-950" title={file.fileName}>
            {file.fileName}
          </span>
          {details && <span className="text-xs text-slate-500">{details}</span>}
        </span>
        {actions}
      </span>
      {error && (
        <span role="alert" className="text-xs text-red-600">
          {error}
        </span>
      )}
    </span>
  );
}
