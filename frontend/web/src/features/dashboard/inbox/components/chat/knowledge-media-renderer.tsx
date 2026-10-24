"use client";

import { useEffect, useMemo, useState } from "react";
import { LoaderCircle } from "lucide-react";
import { apiClient } from "@/services/api";
import type { KnowledgeMediaAttachment, Message } from "@/services/message.service";
import { ImageModal } from "./image-modal";

const readKnowledgeMedia = (message: Message): KnowledgeMediaAttachment[] => {
  const value = message.payload?.knowledgeMedia;
  if (!Array.isArray(value)) return [];
  return value.filter((item): item is KnowledgeMediaAttachment =>
    Boolean(item) && typeof item === "object" &&
    typeof (item as KnowledgeMediaAttachment).assetId === "string" &&
    typeof (item as KnowledgeMediaAttachment).url === "string" &&
    typeof (item as KnowledgeMediaAttachment).contentType === "string"
  );
};


const toApiClientPath = (url: string) =>
  url.startsWith("/api/v1/") ? url.slice("/api/v1".length) : url;

export function KnowledgeMediaRenderer({ message }: { message: Message }) {
  const media = useMemo(() => readKnowledgeMedia(message), [message.payload]);
  const [imageUrls, setImageUrls] = useState<Record<string, string>>({});
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [selectedImageIndex, setSelectedImageIndex] = useState(0);

  useEffect(() => {
    let active = true;
    const objectUrls: string[] = [];

    Promise.all(media.slice(0, 3).map(async (item) => {
      const response = await apiClient.get(toApiClientPath(item.url), { responseType: "blob" });
      const objectUrl = URL.createObjectURL(response.data as Blob);
      objectUrls.push(objectUrl);
      return [item.assetId, objectUrl] as const;
    }))
      .then((entries) => {
        if (active) setImageUrls(Object.fromEntries(entries));
      })
      .catch(() => {
        // A missing/deleted source image must not hide the answer text.
        if (active) setImageUrls({});
      });

    return () => {
      active = false;
      objectUrls.forEach((url) => URL.revokeObjectURL(url));
    };
  }, [media]);

  if (media.length === 0) return null;

  const visibleMedia = media.slice(0, 3).filter((item) => imageUrls[item.assetId]);

  return (
    <section className="mt-2.5">
      <div className="grid max-w-[460px] grid-cols-1 gap-2 sm:grid-cols-2">
        {media.slice(0, 3).map((item, index) => {
          const imageUrl = imageUrls[item.assetId];
          return (
            <button
              type="button"
              key={`${item.assetId}:${item.url}`}
              disabled={!imageUrl}
              onClick={() => {
                const visibleIndex = visibleMedia.findIndex((current) => current.assetId === item.assetId);
                if (visibleIndex >= 0) {
                  setSelectedImageIndex(visibleIndex);
                  setIsModalOpen(true);
                }
              }}
              className="overflow-hidden rounded-lg border border-indigo-400/20 bg-black/20 text-left transition hover:border-indigo-300/60 disabled:cursor-wait"
              aria-label={`Mở ảnh nguồn trang ${item.pageNumber ?? index + 1}`}
            >
              <div className="relative h-40 w-full bg-slate-950/50 p-1">
                {imageUrl ? (
                  <img src={imageUrl} alt="Ảnh từ tài liệu nguồn" className="h-full w-full object-contain" />
                ) : (
                  <div className="flex h-full items-center justify-center text-indigo-200/70">
                    <LoaderCircle className="h-4 w-4 animate-spin" />
                  </div>
                )}
              </div>
            </button>
          );
        })}
      </div>
      <ImageModal
        isOpen={isModalOpen}
        images={visibleMedia.map((item) => ({
          url: imageUrls[item.assetId],
          fileName: item.pageNumber ? `Trang ${item.pageNumber}` : "Ảnh từ tài liệu nguồn",
        }))}
        currentIndex={selectedImageIndex}
        onClose={() => setIsModalOpen(false)}
        onSelectIndex={setSelectedImageIndex}
        senderName="Tài liệu nguồn"
        sentAt={message.sent_at}
      />
    </section>
  );
}
