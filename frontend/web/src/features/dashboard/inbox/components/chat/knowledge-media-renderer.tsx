"use client";

import { useEffect, useState } from "react";
import { ImageIcon, LoaderCircle, MapPin } from "lucide-react";
import { apiClient } from "@/services/api";
import type { KnowledgeMediaAttachment, Message } from "@/services/message.service";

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

function KnowledgeImage({ item }: { item: KnowledgeMediaAttachment }) {
  const [imageUrl, setImageUrl] = useState<string>();
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    let objectUrl: string | undefined;

    apiClient.get(item.url, { responseType: "blob" })
      .then((response) => {
        objectUrl = URL.createObjectURL(response.data as Blob);
        if (active) setImageUrl(objectUrl);
      })
      .catch(() => {
        if (active) setFailed(true);
      });

    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [item.url]);

  if (failed) return null;

  return (
    <div className="overflow-hidden rounded-lg border border-indigo-400/20 bg-black/20">
      <div className="relative h-28 w-full bg-slate-950/50">
        {imageUrl ? (
          <img src={imageUrl} alt={item.label || "Ảnh từ tài liệu nguồn"} className="h-full w-full object-cover" />
        ) : (
          <div className="flex h-full items-center justify-center text-indigo-200/70">
            <LoaderCircle className="h-4 w-4 animate-spin" />
          </div>
        )}
      </div>
      <div className="space-y-0.5 px-2 py-1.5">
        <p className="truncate text-[10px] font-semibold text-indigo-100">{item.label || "Ảnh từ tài liệu"}</p>
        {item.pageNumber && (
          <p className="flex items-center gap-1 text-[9px] text-indigo-200/65">
            <MapPin className="h-2.5 w-2.5" /> Trang {item.pageNumber}
          </p>
        )}
      </div>
    </div>
  );
}

export function KnowledgeMediaRenderer({ message }: { message: Message }) {
  const media = readKnowledgeMedia(message);
  if (media.length === 0) return null;

  return (
    <section className="mt-2.5 border-t border-indigo-400/20 pt-2.5">
      <div className="mb-2 flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wide text-indigo-200/90">
        <ImageIcon className="h-3.5 w-3.5" /> Ảnh từ tài liệu nguồn
      </div>
      <div className="grid max-w-[360px] grid-cols-1 gap-2 sm:grid-cols-2">
        {media.slice(0, 3).map((item) => <KnowledgeImage key={`${item.assetId}:${item.url}`} item={item} />)}
      </div>
    </section>
  );
}
