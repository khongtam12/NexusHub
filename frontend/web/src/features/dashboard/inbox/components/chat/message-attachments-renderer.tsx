"use client";

import { useState } from "react";
import { Attachment, Message, resolveMessageTimestamp } from "@/services/message.service";
import { ImageModal } from "./image-modal";

interface MessageAttachmentsRendererProps {
  message: Message;
}

const getFileUrl = (att: Attachment, s3BaseUrl?: string) =>
  att.file_url ||
  (att as unknown as Record<string, string>).fileUrl ||
  (att as unknown as Record<string, string>).url ||
  (att.storage_key ? `${s3BaseUrl || ""}/${att.storage_key}` : "");

const isBodyInlineAttachment = (att: Attachment) =>
  Boolean(att.inline && att.content_id);

const isFailedUpload = (att: Attachment) => att.upload_status === "FAILED";

const attachmentKind = (att: Attachment) =>
  (att.attachment_kind || att.facebook_type || "").toLowerCase();

const isStickerAttachment = (att: Attachment) =>
  !isBodyInlineAttachment(att) &&
  (attachmentKind(att) === "sticker" ||
    att.file_name?.toLowerCase().includes("sticker") ||
    Boolean(att.facebook_payload?.sticker_id));

const attachmentIdentity = (att: Attachment, s3BaseUrl?: string) =>
  getFileUrl(att, s3BaseUrl) || att.content_id || att.id || att.file_name || "";

const normalizeAttachments = (attachments: Attachment[], s3BaseUrl?: string) => {
  const byIdentity = new Map<string, Attachment>();

  attachments.forEach((att, index) => {
    const key = attachmentIdentity(att, s3BaseUrl) || `attachment-${index}`;
    const existing = byIdentity.get(key);
    if (!existing || (!isStickerAttachment(existing) && isStickerAttachment(att))) {
      byIdentity.set(key, att);
    }
  });

  return Array.from(byIdentity.values());
};

const isImageAttachment = (att: Attachment) =>
  !isBodyInlineAttachment(att) &&
  !isStickerAttachment(att) &&
  (att.mime_type?.startsWith("image/") ||
    /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || ""));

const isVideoAttachment = (att: Attachment) =>
  !isBodyInlineAttachment(att) &&
  (att.mime_type?.startsWith("video/") ||
    /\.(mp4|webm|mov)$/i.test(att.file_name || ""));

const isAudioAttachment = (att: Attachment) =>
  !isBodyInlineAttachment(att) &&
  (attachmentKind(att) === "audio" ||
    att.mime_type?.startsWith("audio/") ||
    /\.(mp3|ogg|wav|m4a|webm)$/i.test(att.file_name || ""));

const isDocumentAttachment = (att: Attachment) =>
  !isBodyInlineAttachment(att) &&
  !isStickerAttachment(att) &&
  !att.mime_type?.startsWith("image/") &&
  !att.mime_type?.startsWith("video/") &&
  !isAudioAttachment(att) &&
  !/\.(png|jpg|jpeg|gif|webp|svg|mp4|webm|mov)$/i.test(att.file_name || "");

const isGeneratedFacebookFileName = (name?: string) =>
  Boolean(name?.trim().match(/^facebook-(file|image|sticker|video|audio)-\d+/i));

const shouldHideFileName = (att: Attachment) =>
  isStickerAttachment(att) || isGeneratedFacebookFileName(att.file_name);

const displayFileName = (att: Attachment) => {
  const name = att.file_name?.trim();
  if (shouldHideFileName(att)) {
    return "";
  }
  if (!name || /^facebook-file-\d+$/i.test(name)) {
    return "Tệp đính kèm từ Facebook";
  }
  return name;
};

const formatFileSize = (size?: number) => {
  if (!size || size <= 0) return "";
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / (1024 * 1024)).toFixed(1)} MB`;
};

export function MessageAttachmentsRenderer({
  message,
}: MessageAttachmentsRendererProps) {
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [selectedImgIndex, setSelectedImgIndex] = useState(0);
  const s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL;
  const attachments = normalizeAttachments(message.attachments || [], s3BaseUrl);
  const audioAttachments = attachments.filter(isAudioAttachment);
  const failedAttachments = attachments.filter((att) => isFailedUpload(att) && !isAudioAttachment(att));
  const loadedAttachments = attachments.filter((att) => !isFailedUpload(att));
  const stickerAttachments = loadedAttachments.filter(isStickerAttachment);
  const imageAttachments = loadedAttachments.filter(isImageAttachment);
  const videoAttachments = loadedAttachments.filter(isVideoAttachment);
  const documentAttachments = loadedAttachments.filter(isDocumentAttachment);

  if (attachments.length === 0) {
    return null;
  }

  return (
    <div className="mt-2.5 pt-2 border-t border-white/10 space-y-2">
      {stickerAttachments.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {stickerAttachments.map((att, index) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            return (
              <a
                key={att.id || index}
                href={fileUrl || "#"}
                target="_blank"
                rel="noopener noreferrer"
                className="group relative block w-fit rounded-2xl border border-white/10 bg-black/20 p-2 transition hover:bg-white/10"
              >
                <img
                  src={fileUrl}
                  alt="Sticker"
                  className="max-h-24 max-w-24 object-contain"
                />
                <span className="absolute -bottom-1 -right-1 rounded-full bg-sky-500/90 px-1.5 py-0.5 text-[9px] font-bold text-white shadow">
                  Sticker
                </span>
              </a>
            );
          })}
        </div>
      )}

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
                onClick={(event) => {
                  event.preventDefault();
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
                  alt={displayFileName(att)}
                  className="h-full w-full object-cover transition-transform duration-200 group-hover:scale-105"
                />
                {isFourthAndMore ? (
                  <div className="absolute inset-0 bg-black/75 flex flex-col items-center justify-center text-white font-bold transition group-hover:bg-black/85">
                    <span className="text-sm">+{remainingCount + 1}</span>
                    <span className="text-[9px] opacity-80">view all</span>
                  </div>
                ) : displayFileName(att) ? (
                  <div className="absolute inset-0 bg-black/0 group-hover:bg-black/20 transition-all flex items-end p-1">
                    <span className="text-[9px] text-white opacity-0 group-hover:opacity-100 truncate font-medium drop-shadow-md">
                      {displayFileName(att)}
                    </span>
                  </div>
                ) : null}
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
            fileName: displayFileName(att),
          }))}
          currentIndex={selectedImgIndex}
          onClose={() => setIsModalOpen(false)}
          onSelectIndex={setSelectedImgIndex}
          senderName={message.sender_name || (message.sender_type === "CUSTOMER" ? "Customer" : "Agent")}
          sentAt={new Date(resolveMessageTimestamp(message.sent_at, message.created_at)).toISOString()}
        />
      )}

      {videoAttachments.length > 0 && (
        <div className="space-y-2">
          {videoAttachments.map((att) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            const isFacebookVideo = att.facebook_type?.toLowerCase() === "video";
            const videoLabel = displayFileName(att);
            return (
              <div
                key={att.id || att.file_name}
                className="rounded-xl bg-black/40 border border-white/10 overflow-hidden"
              >
                <video controls preload="metadata" className="w-full max-h-80 bg-black">
                  <source src={fileUrl} type={att.mime_type || "video/mp4"} />
                  Your browser does not support video.
                </video>
                <div className={`px-3 py-2 text-xs flex items-center gap-3 ${isFacebookVideo ? "justify-end" : "justify-between"}`}>
                  {!isFacebookVideo && <div className="truncate font-semibold">{videoLabel}</div>}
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

      {audioAttachments.length > 0 && (
        <div className="space-y-2">
          {audioAttachments.map((att, index) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            const failed = att.upload_status === "FAILED";
            const isFacebookVoice = att.facebook_type?.toLowerCase() === "audio";
            const audioLabel = displayFileName(att);
            return (
              <div key={att.id || index} className="rounded-xl border border-white/10 bg-black/30 p-3">
                {!isFacebookVoice && (audioLabel || formatFileSize(att.file_size_byte)) && (
                  <div className="mb-2 flex items-center gap-2 text-xs font-semibold">
                    <span aria-hidden="true">🎙️</span>
                    {audioLabel && <span className="truncate">{audioLabel}</span>}
                    {formatFileSize(att.file_size_byte) && <span className="ml-auto opacity-60">{formatFileSize(att.file_size_byte)}</span>}
                  </div>
                )}
                {failed ? (
                  <p className="text-xs text-rose-300">
                    {isFacebookVoice
                      ? "Không thể tải tin nhắn thoại từ Facebook."
                      : att.upload_error || "Không thể tải tệp âm thanh."}
                  </p>
                ) : fileUrl ? (
                  <audio controls preload="metadata" className="w-full">
                    <source src={fileUrl} type={att.mime_type || "audio/mpeg"} />
                    Trình duyệt không hỗ trợ phát âm thanh.
                  </audio>
                ) : (
                  <p className="text-xs opacity-60">Đang chuẩn bị tin nhắn thoại…</p>
                )}
              </div>
            );
          })}
        </div>
      )}

      {failedAttachments.length > 0 && (
        <div className="space-y-1.5">
          {failedAttachments.map((att, index) => (
            <div
              key={att.id || index}
              className="rounded-xl border border-rose-400/30 bg-rose-500/10 p-2 text-xs"
            >
              <div className="font-semibold truncate">{displayFileName(att) || "Tệp đính kèm"}</div>
              <div className="text-[11px] text-rose-300">
                {att.upload_error || "Không tải được tệp đính kèm."}
              </div>
            </div>
          ))}
        </div>
      )}

      {documentAttachments.length > 0 && (
        <div className="space-y-1.5">
          {documentAttachments.map((att) => {
            const fileUrl = getFileUrl(att, s3BaseUrl);
            const sizeText = formatFileSize(att.file_size_byte);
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
                  <span className="text-lg">&#128206;</span>
                  <div className="flex-1 truncate">
                    <div className="font-semibold truncate">{displayFileName(att) || "Tệp đính kèm"}</div>
                    {sizeText && <div className="text-[10px] opacity-70">{sizeText}</div>}
                  </div>
                  {fileUrl && fileUrl !== "#" && (
                    <span className="text-xs bg-white/10 px-2 py-1 rounded-md font-medium">
                      Mở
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
