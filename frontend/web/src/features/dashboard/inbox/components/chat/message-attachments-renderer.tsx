"use client";

import { useEffect, useRef, useState } from "react";
import { Pause, Play } from "lucide-react";
import { Attachment, Message, isPrivateChatAttachment, resolveMessageTimestamp } from "@/services/message.service";
import { ImageModal } from "./image-modal";
import { PrivateChatImages } from "./private-chat-images";

function formatAudioTime(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return "0:00";
  const mins = Math.floor(seconds / 60);
  const secs = Math.floor(seconds % 60);
  return `${mins}:${secs.toString().padStart(2, "0")}`;
}

function VoiceMessagePlayer({
  src,
  mimeType,
  label,
  sizeText,
}: {
  src: string;
  mimeType?: string;
  label?: string;
  sizeText?: string;
}) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [playbackRate, setPlaybackRate] = useState<1 | 1.5 | 2>(1);
  const [hasError, setHasError] = useState(false);

  useEffect(() => {
    const audio = audioRef.current;
    if (!audio) return;
    audio.playbackRate = playbackRate;
  }, [playbackRate]);

  const togglePlay = async () => {
    const audio = audioRef.current;
    if (!audio) return;
    if (isPlaying) {
      audio.pause();
      setIsPlaying(false);
      return;
    }
    try {
      setHasError(false);
      await audio.play();
      setIsPlaying(true);
    } catch {
      setIsPlaying(false);
      setHasError(true);
    }
  };

  const handleSeek = (e: React.ChangeEvent<HTMLInputElement>) => {
    const audio = audioRef.current;
    const next = Number(e.target.value);
    setCurrentTime(next);
    if (audio && Number.isFinite(next)) {
      audio.currentTime = next;
    }
  };

  const cycleSpeed = () => {
    setPlaybackRate((prev) => (prev === 1 ? 1.5 : prev === 1.5 ? 2 : 1));
  };

  const progressPct = duration > 0 ? Math.min(100, (currentTime / duration) * 100) : 0;

  return (
    <div className="min-w-[260px] sm:min-w-[300px] rounded-xl border border-white/10 bg-black/35 px-3 py-2.5">
      <audio
        ref={audioRef}
        preload="metadata"
        onLoadedMetadata={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setDuration(d);
        }}
        onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
        onEnded={() => {
          setIsPlaying(false);
          setCurrentTime(0);
        }}
        onPause={() => setIsPlaying(false)}
        onPlay={() => setIsPlaying(true)}
        onError={() => setHasError(true)}
      >
        <source src={src} type={mimeType || "audio/mp4"} />
        <source src={src} />
      </audio>

      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={togglePlay}
          aria-label={isPlaying ? "Pause voice message" : "Play voice message"}
          className="flex h-9 w-9 shrink-0 cursor-pointer items-center justify-center rounded-full bg-sky-500 text-white shadow transition hover:bg-sky-400 active:scale-95"
        >
          {isPlaying ? <Pause className="h-4 w-4 fill-current" /> : <Play className="h-4 w-4 translate-x-[1px] fill-current" />}
        </button>

        <div className="min-w-0 flex-1 space-y-1.5">
          <div className="relative flex items-center">
            <input
              type="range"
              min={0}
              max={duration || 1}
              step={0.05}
              value={Math.min(currentTime, duration || 1)}
              onChange={handleSeek}
              aria-label="Seek voice message"
              className="h-1.5 w-full cursor-pointer appearance-none rounded-full bg-white/15 accent-sky-400"
              style={{
                background: `linear-gradient(to right, rgb(56 189 248) ${progressPct}%, rgba(255,255,255,0.16) ${progressPct}%)`,
              }}
            />
          </div>

          <div className="flex items-center justify-between gap-2 text-[11px] text-slate-300/80">
            <span className="font-mono tabular-nums">
              {formatAudioTime(currentTime)} / {formatAudioTime(duration)}
            </span>
            <div className="flex items-center gap-2">
              {label && <span className="max-w-[110px] truncate opacity-75">{label}</span>}
              {sizeText && <span className="opacity-60">{sizeText}</span>}
              <button
                type="button"
                onClick={cycleSpeed}
                title="Playback speed"
                className="cursor-pointer rounded-md bg-white/10 px-1.5 py-0.5 text-[10px] font-semibold text-white transition hover:bg-white/20"
              >
                {playbackRate}x
              </button>
            </div>
          </div>
        </div>
      </div>

      {hasError && (
        <p className="mt-2 text-[11px] text-rose-300">
          Unable to play this audio file in your browser.{" "}
          <a href={src} target="_blank" rel="noopener noreferrer" className="underline hover:text-white">
            Open file
          </a>
        </p>
      )}
    </div>
  );
}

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

const isGeneratedSocialFileName = (name?: string) =>
  Boolean(name?.trim().match(/^(facebook|instagram)-(file|image|sticker|video|audio)-\d+/i));

const shouldHideFileName = (att: Attachment) =>
  isStickerAttachment(att) || isGeneratedSocialFileName(att.file_name);

const displayFileName = (att: Attachment) => {
  const name = att.file_name?.trim();
  if (shouldHideFileName(att)) {
    return "";
  }
  if (/^facebook-file-\d+$/i.test(name || "")) {
    return "Tệp đính kèm từ Facebook";
  }
  if (/^instagram-file-\d+$/i.test(name || "")) {
    return "Tệp đính kèm từ Instagram";
  }
  if (!name) {
    return "Tệp đính kèm";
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
  const privateAttachments = (message.attachments || []).filter(isPrivateChatAttachment);
  const attachments = normalizeAttachments((message.attachments || []).filter((att) => !isPrivateChatAttachment(att)), s3BaseUrl);
  const audioAttachments = attachments.filter(isAudioAttachment);
  const failedAttachments = attachments.filter((att) => isFailedUpload(att) && !isAudioAttachment(att));
  const loadedAttachments = attachments.filter((att) => !isFailedUpload(att));
  const stickerAttachments = loadedAttachments.filter(isStickerAttachment);
  const imageAttachments = loadedAttachments.filter(isImageAttachment);
  const videoAttachments = loadedAttachments.filter(isVideoAttachment);
  const documentAttachments = loadedAttachments.filter(isDocumentAttachment);

  if (attachments.length === 0 && privateAttachments.length === 0 && !message.localImageSend) {
    return null;
  }

  return (
    <div className="mt-2.5 pt-2 border-t border-white/10 space-y-2">
      {(privateAttachments.length > 0 || message.localImageSend) && (
        <PrivateChatImages key={message.localImageSend?.id || message.id}
          messageId={!message.localImageSend || message.localImageSend.phase === "saved" ? message.id : undefined}
          attachments={privateAttachments} previewFiles={message.localImageSend?.files} />
      )}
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
            const sizeText = formatFileSize(att.file_size_byte);
            if (failed) {
              return (
                <div key={att.id || index} className="min-w-[260px] rounded-xl border border-white/10 bg-black/30 p-3">
                  <p className="text-xs text-rose-300">
                    {isFacebookVoice
                      ? "Không thể tải tin nhắn thoại từ Facebook."
                      : att.upload_error || "Không thể tải tệp âm thanh."}
                  </p>
                </div>
              );
            }
            if (!fileUrl) {
              return (
                <div key={att.id || index} className="min-w-[260px] rounded-xl border border-white/10 bg-black/30 p-3">
                  <p className="text-xs opacity-60">Đang chuẩn bị tin nhắn thoại…</p>
                </div>
              );
            }
            return (
              <VoiceMessagePlayer
                key={att.id || index}
                src={fileUrl}
                mimeType={att.mime_type}
                label={!isFacebookVoice ? audioLabel : undefined}
                sizeText={sizeText}
              />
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
