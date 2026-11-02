"use client";

import { useEffect, useMemo, useState } from "react";
import { FileDown, LoaderCircle } from "lucide-react";
import { ImageModal } from "@/features/dashboard/inbox/components/chat/image-modal";
import { apiClient } from "@/services/api";

export interface KnowledgeMediaItem {
  assetId: string;
  url: string;
  contentType: string;
  label?: string;
  pageNumber?: number | null;
}

interface LoadedMedia extends KnowledgeMediaItem { objectUrl: string; }

const toApiClientPath = (url: string) => url.startsWith("/api/v1/") ? url.slice("/api/v1".length) : url;
const isImage = (item: KnowledgeMediaItem) => item.contentType.toLowerCase().startsWith("image/");

export function KnowledgeMediaGallery({ media, sentAt, maxItems = 6 }: {
  media: KnowledgeMediaItem[];
  sentAt?: string;
  maxItems?: number;
}) {
  const visible = useMemo(() => media.slice(0, maxItems), [media, maxItems]);
  const [loaded, setLoaded] = useState<Record<string, LoadedMedia>>({});
  const [failed, setFailed] = useState<Set<string>>(new Set());
  const [selectedImageIndex, setSelectedImageIndex] = useState(0);
  const [isModalOpen, setIsModalOpen] = useState(false);

  useEffect(() => {
    let active = true;
    const objectUrls: string[] = [];
    Promise.allSettled(visible.map(async (item) => {
      const response = await apiClient.get(toApiClientPath(item.url), { responseType: "blob" });
      const objectUrl = URL.createObjectURL(response.data as Blob);
      objectUrls.push(objectUrl);
      return { ...item, objectUrl };
    })).then((results) => {
      if (!active) return;
      const nextLoaded: Record<string, LoadedMedia> = {};
      const nextFailed = new Set<string>();
      results.forEach((result, index) => {
        const item = visible[index];
        if (result.status === "fulfilled") nextLoaded[item.assetId] = result.value;
        else nextFailed.add(item.assetId);
      });
      setLoaded(nextLoaded);
      setFailed(nextFailed);
    });
    return () => {
      active = false;
      objectUrls.forEach((url) => URL.revokeObjectURL(url));
    };
  }, [visible]);

  if (!visible.length) return null;
  const loadedImages = visible.filter(isImage).map((item) => loaded[item.assetId]).filter((item): item is LoadedMedia => Boolean(item));

  return (
    <section className="mt-2.5" aria-label="Media from knowledge sources">
      <div className="grid max-w-[560px] grid-cols-1 gap-2 sm:grid-cols-2">
        {visible.map((item) => {
          const resolved = loaded[item.assetId];
          if (isImage(item)) return (
            <button type="button" key={item.assetId} disabled={!resolved}
              onClick={() => {
                const index = loadedImages.findIndex((image) => image.assetId === item.assetId);
                if (index >= 0) { setSelectedImageIndex(index); setIsModalOpen(true); }
              }}
              className="group relative h-40 overflow-hidden rounded-xl border border-white/10 bg-black/25 transition hover:border-indigo-300/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-300 disabled:cursor-wait"
              aria-label="Open source image">
              {resolved ? <img src={resolved.objectUrl} alt="Image from a knowledge source" className="h-full w-full object-contain transition duration-200 group-hover:scale-[1.02]" />
                : failed.has(item.assetId) ? <span className="flex h-full items-center justify-center px-4 text-xs text-rose-300">Image is no longer available</span>
                : <span className="flex h-full items-center justify-center text-slate-300"><LoaderCircle className="h-4 w-4 animate-spin" /></span>}
            </button>
          );
          return (
            <a key={item.assetId} href={resolved?.objectUrl} download={item.label || "knowledge-attachment"}
              aria-disabled={!resolved} onClick={(event) => { if (!resolved) event.preventDefault(); }}
              className="flex min-h-16 items-center gap-3 rounded-xl border border-white/10 bg-black/20 px-3 py-2.5 text-left transition hover:border-indigo-300/50">
              {resolved ? <FileDown className="h-5 w-5 shrink-0 text-indigo-200" /> : <LoaderCircle className="h-5 w-5 shrink-0 animate-spin text-slate-400" />}
              <span className="min-w-0"><span className="block truncate text-xs font-medium text-slate-100">{item.label || "Source attachment"}</span><span className="block text-[10px] uppercase tracking-wide text-slate-400">{item.contentType || "file"}</span></span>
            </a>
          );
        })}
      </div>
      <ImageModal isOpen={isModalOpen} images={loadedImages.map((item) => ({ url: item.objectUrl }))}
        currentIndex={selectedImageIndex} onClose={() => setIsModalOpen(false)} onSelectIndex={setSelectedImageIndex}
        senderName="Knowledge source" sentAt={sentAt} />
    </section>
  );
}
