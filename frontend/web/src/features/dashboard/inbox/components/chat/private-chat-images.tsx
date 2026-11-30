"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { Attachment, PrivateChatAttachmentLink } from "@/services/message.service";
import { loadAttachmentLinks } from "../../utils/signed-attachment-links";
import { ImageModal } from "./image-modal";

export function PrivateChatImages({ messageId, attachments, previewFiles }: {
  messageId?: string;
  attachments: Attachment[];
  previewFiles?: File[];
}) {
  const root = useRef<HTMLDivElement>(null);
  const request = useRef<AbortController | null>(null);
  const retried = useRef(false);
  const [links, setLinks] = useState<PrivateChatAttachmentLink[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [failed, setFailed] = useState(false);
  const [selected, setSelected] = useState<number | null>(null);
  const [previews, setPreviews] = useState<string[]>([]);
  const [shown, setShown] = useState<Record<string, string>>({});
  useEffect(() => {
    const urls = previewFiles?.map((file) => URL.createObjectURL(file)) ?? [];
    setPreviews(urls);
    return () => urls.forEach((url) => URL.revokeObjectURL(url));
  }, [previewFiles]);

  const load = useCallback(async (force = false) => {
    if (!messageId || request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setFailed(false);
    try {
      // Shared, batched and cached with the other attachment renderers of this conversation.
      const next = await loadAttachmentLinks(messageId, { force });
      if (!controller.signal.aborted) {
        setLinks(next);
        setLoaded(true);
        setFailed(next.length === 0);
      }
    } catch {
      if (!controller.signal.aborted) {
        setLinks([]);
        setFailed(true);
      }
    } finally {
      if (request.current === controller) request.current = null;
    }
  }, [messageId]);

  useEffect(() => {
    const element = root.current;
    if (!element || !messageId) return;
    const observer = new IntersectionObserver(([entry]) => {
      if (entry?.isIntersecting) {
        observer.disconnect();
        void load();
      }
    }, { rootMargin: "160px" });
    observer.observe(element);
    return () => {
      observer.disconnect();
      request.current?.abort();
      request.current = null;
    };
  }, [load, messageId]);

  const onImageError = () => {
    if (request.current) return;
    if (retried.current) {
      setFailed(true);
      return;
    }
    retried.current = true;
    void load(true);
  };
  const files = attachments.length ? attachments : (previewFiles ?? []).map((file, index) => ({
    id: `preview-${index}`, file_name: file.name,
  }));
  const images = files.map((att, index) => {
    const link = links.find((entry) => entry.id === att.id);
    const preview = previews[index];
    const remote = link?.url || "";
    return { id: att.id, url: remote && shown[att.id] === remote && !failed ? remote : preview || remote,
      remote, preview, expiresAt: link?.expiresAt, fileName: att.file_name };
  });
  const select = (index: number) => {
    const expiresAt = images[index]?.expiresAt;
    if (expiresAt && Date.parse(expiresAt) <= Date.now()) {
      retried.current = false;
      void load(true);
    }
    setSelected(index);
  };

  return (
    <div ref={root} className="space-y-1">
      <div className={`grid max-w-[220px] gap-1 ${images.length > 1 ? "grid-cols-2" : "grid-cols-1"}`}>
        {images.map((img, index) => (
          <button key={index} type="button" onClick={() => select(index)}
            disabled={!messageId || !img.url || failed}
            className="relative h-24 overflow-hidden rounded bg-black/30 text-xs text-slate-400">
            {img.preview && (failed || shown[img.id] !== img.remote) && (
              // eslint-disable-next-line @next/next/no-img-element
              <img src={img.preview} alt={img.fileName} className="absolute inset-0 h-full w-full object-cover" />
            )}
            {img.remote && !failed ? (
              // Signed URLs are browser-only and must not go through the Next image optimiser.
              // eslint-disable-next-line @next/next/no-img-element
              <img src={img.remote} alt={img.preview && shown[img.id] !== img.remote ? "" : img.fileName}
                referrerPolicy="no-referrer"
                className={`relative h-full w-full object-cover ${img.preview && shown[img.id] !== img.remote ? "opacity-0" : ""}`}
                onLoad={() => setShown((prev) => ({ ...prev, [img.id]: img.remote }))} onError={onImageError} />
            ) : !img.preview && (failed || loaded ? "Image unavailable" : "Loading image…")}
          </button>
        ))}
      </div>
      {failed && (
        <button type="button" className="text-xs underline" onClick={() => { retried.current = false; void load(true); }}>
          Try again
        </button>
      )}
      <ImageModal isOpen={selected !== null && !failed} images={images} currentIndex={selected ?? 0}
        onClose={() => setSelected(null)} onSelectIndex={select} privateImage onImageError={onImageError} />
    </div>
  );
}
