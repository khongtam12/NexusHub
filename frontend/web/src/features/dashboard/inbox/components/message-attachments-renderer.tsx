"use client";

import { useState } from "react";
import { Attachment, Message } from "@/services/message.service";
import { ImageModal } from "./image-modal";

interface MessageAttachmentsRendererProps {
  message: Message;
}

const getFileUrl = (att: Attachment, s3BaseUrl?: string) =>
  att.file_url ||
  (att as unknown as Record<string, string>).fileUrl ||
  (att as unknown as Record<string, string>).url ||
  (att.storage_key ? `${s3BaseUrl || ""}/${att.storage_key}` : "");

const isImageAttachment = (att: Attachment) =>
  !att.inline &&
  (att.mime_type?.startsWith("image/") ||
    /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || ""));

const isVideoAttachment = (att: Attachment) =>
  !att.inline &&
  (att.mime_type?.startsWith("video/") ||
    /\.(mp4|webm|mov)$/i.test(att.file_name || ""));

const isDocumentAttachment = (att: Attachment) =>
  !att.inline &&
  !att.mime_type?.startsWith("image/") &&
  !att.mime_type?.startsWith("video/") &&
  !/\.(png|jpg|jpeg|gif|webp|svg|mp4|webm|mov)$/i.test(att.file_name || "");

export function MessageAttachmentsRenderer({
  message,
}: MessageAttachmentsRendererProps) {
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [selectedImgIndex, setSelectedImgIndex] = useState(0);
  const s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL;
  const attachments = message.attachments || [];
  const imageAttachments = attachments.filter(isImageAttachment);
  const videoAttachments = attachments.filter(isVideoAttachment);
  const documentAttachments = attachments.filter(isDocumentAttachment);

  if (attachments.length === 0) {
    return null;
  }

  return (
    <div className="mt-2.5 pt-2 border-t border-white/10 space-y-2">
      {imageAttachments.length > 0 && (
        <div
          className={[
            "grid gap-1 rounded-lg overflow-hidden bg-black/30 p-1 border border-white/10 max-w-[220px]",
            imageAttachments.length === 1 ? "grid-cols-1" : "grid-cols-2",
          ].join(" ")}
        >
          {imageAttachments.slice(0, 4).map((att, index) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            const isFourthAndMore = index === 3 && imageAttachments.length > 4;
            const remainingCount = imageAttachments.length - 4;

            return (
              <a
                key={att.id || index}
                href={fileUrl || "#"}
                onClick={(e) => {
                  e.preventDefault();
                  setSelectedImgIndex(index);
                  setIsModalOpen(true);
                }}
                className={[
                  "relative group block overflow-hidden rounded bg-black/40 cursor-pointer",
                  imageAttachments.length === 1 ? "h-32 w-full" : "h-20 w-full",
                ].join(" ")}
              >
                <img
                  src={fileUrl}
                  alt={att.file_name}
                  className="h-full w-full object-cover transition-transform duration-200 group-hover:scale-105"
                />
                {isFourthAndMore ? (
                  <div className="absolute inset-0 bg-black/75 flex flex-col items-center justify-center text-white font-bold transition group-hover:bg-black/85">
                    <span className="text-sm">+{remainingCount + 1}</span>
                    <span className="text-[9px] opacity-80">xem tất cả</span>
                  </div>
                ) : (
                  <div className="absolute inset-0 bg-black/0 group-hover:bg-black/20 transition-all flex items-end p-1">
                    <span className="text-[9px] text-white opacity-0 group-hover:opacity-100 truncate font-medium drop-shadow-md">
                      {att.file_name}
                    </span>
                  </div>
                )}
              </a>
            );
          })}
        </div>
      )}

      {imageAttachments.length > 0 && (
        <ImageModal
          isOpen={isModalOpen}
          images={imageAttachments.map((att) => ({
            url: getFileUrl(att, s3BaseUrl),
            fileName: att.file_name,
          }))}
          currentIndex={selectedImgIndex}
          onClose={() => setIsModalOpen(false)}
          onSelectIndex={setSelectedImgIndex}
          senderName={message.sender_name || (message.sender_type === "CUSTOMER" ? "Khách hàng" : "Agent")}
          sentAt={new Date(message.sent_at).toISOString()}
        />
      )}

      {videoAttachments.length > 0 && (
        <div className="space-y-2">
          {videoAttachments.map((att) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            return (
              <div
                key={att.id || att.file_name}
                className="rounded-xl bg-black/40 border border-white/10 overflow-hidden"
              >
                <video controls preload="metadata" className="w-full max-h-80 bg-black">
                  <source src={fileUrl} type={att.mime_type || "video/mp4"} />
                  Trình duyệt của bạn không hỗ trợ video.
                </video>
                <div className="px-3 py-2 text-xs flex items-center justify-between gap-3">
                  <div className="truncate font-semibold">{att.file_name}</div>
                  {fileUrl && (
                    <a
                      href={fileUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-sky-300 hover:text-white"
                    >
                      Mở
                    </a>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      {documentAttachments.length > 0 && (
        <div className="space-y-1.5">
          {documentAttachments.map((att) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            return (
              <div
                key={att.id || att.file_name}
                className="rounded-xl bg-black/30 p-2 text-xs border border-white/10 overflow-hidden"
              >
                <a
                  href={fileUrl || "#"}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center gap-2 hover:opacity-90 transition"
                >
                  <span className="text-lg">📎</span>
                  <div className="flex-1 truncate">
                    <div className="font-semibold truncate">{att.file_name}</div>
                    <div className="text-[10px] opacity-70">
                      {(att.file_size_byte / 1024).toFixed(1)} KB
                    </div>
                  </div>
                  {fileUrl && fileUrl !== "#" && (
                    <span className="text-xs bg-white/10 px-2 py-1 rounded-md font-medium">
                      Mở ↗
                    </span>
                  )}
                </a>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
