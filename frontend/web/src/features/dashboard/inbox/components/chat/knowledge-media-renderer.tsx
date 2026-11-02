"use client";

import { useMemo } from "react";
import { KnowledgeMediaGallery } from "@/components/media/knowledge-media-gallery";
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

export function KnowledgeMediaRenderer({ message }: { message: Message }) {
  const media = useMemo(() => readKnowledgeMedia(message), [message.payload]);
  return <KnowledgeMediaGallery media={media.map((item) => ({
    assetId: item.assetId, url: item.url, contentType: item.contentType,
    label: item.label ?? undefined, pageNumber: item.pageNumber,
  }))} sentAt={message.sent_at} maxItems={6} />;
}
