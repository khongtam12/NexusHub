"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import type { PublicFileUrl } from "@/services/knowledge-public.service";

const WIDE_SCREEN = "(min-width: 768px)";

function subscribe(onChange: () => void) {
  const query = window.matchMedia(WIDE_SCREEN);
  query.addEventListener("change", onChange);
  return () => query.removeEventListener("change", onChange);
}

/**
 * Phones cannot show a PDF in a frame (Android Chrome renders nothing, iOS only the first page), so the
 * embedded viewer is used on wide screens only; elsewhere the file card's View button opens the PDF.
 */
export function useWideScreen(): boolean {
  return useSyncExternalStore(subscribe, () => window.matchMedia(WIDE_SCREEN).matches, () => false);
}

interface HelpCenterPdfViewerProps {
  title: string;
  loadViewUrl: (signal: AbortSignal) => Promise<PublicFileUrl>;
}

export function HelpCenterPdfViewer({ title, loadViewUrl }: HelpCenterPdfViewerProps) {
  const [url, setUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    // Loaded once: the frame keeps the document after the short-lived link expires, and swapping the
    // link would reload the PDF and lose the reader's place.
    loadViewUrl(controller.signal)
      .then(({ url: signed }) => {
        const link = new URL(signed);
        if (link.protocol !== "https:" || link.username || link.password) throw new Error("Unsafe file link");
        setUrl(link.href);
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [loadViewUrl]);

  if (failed) {
    return (
      <p className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-6 text-center text-sm text-slate-500">
        The preview could not be loaded. Use the buttons above to view or download the file.
      </p>
    );
  }

  return (
    <div className="h-[75vh] min-h-[480px] overflow-hidden rounded-xl border border-slate-200 bg-slate-100">
      {url ? (
        <iframe src={url} title={`${title} (PDF)`} referrerPolicy="no-referrer" className="h-full w-full border-0" />
      ) : (
        <div className="flex h-full items-center justify-center text-sm text-slate-500">Loading preview…</div>
      )}
    </div>
  );
}
