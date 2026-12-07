"use client";

import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { toast } from "@/components/ui/toast";

interface ImageModalProps {
  isOpen: boolean;
  images: { url: string; fileName?: string; date?: string; senderName?: string; sentAt?: string }[];
  currentIndex: number;
  onClose: () => void;
  onSelectIndex: (index: number) => void;
  senderName?: string;
  sentAt?: string;
  privateImage?: boolean;
  onImageError?: () => void;
}

// 🎨 Modern SVG Vector Icons
const IconX = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
  </svg>
);
const IconMaximize = () => (
  <svg className="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <rect x="3" y="3" width="18" height="18" rx="2" />
  </svg>
);
const IconRestore = () => (
  <svg className="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M8 3v3a2 2 0 01-2 2H3m18 0h-3a2 2 0 01-2-2V3m0 18v-3a2 2 0 012-2h3M3 16h3a2 2 0 012 2v3" />
  </svg>
);
const IconExternalWindow = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M10 6H6a2 2 0 00-2 2v10a2 2 0 002 2h10a2 2 0 002-2v-4M14 4h6m0 0v6m0-6L10 14" />
  </svg>
);
const IconChevronUp = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M5 15l7-7 7 7" />
  </svg>
);
const IconChevronDown = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
  </svg>
);
const IconZoomIn = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <circle cx="11" cy="11" r="8" />
    <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-4.35-4.35M11 8v6M8 11h6" />
  </svg>
);
const IconZoomOut = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <circle cx="11" cy="11" r="8" />
    <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-4.35-4.35M8 11h6" />
  </svg>
);
const IconRotate = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M4 4v5h5M20 20v-5h-5M4 9a9 9 0 0115.3-3.3M20 15a9 9 0 01-15.3 3.3" />
  </svg>
);
const IconDownload = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3" />
  </svg>
);
const IconShare = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M8.684 13.342C8.886 12.938 9 12.482 9 12c0-.482-.114-.938-.316-1.342m0 2.684a3 3 0 110-2.684m0 2.684l6.632 3.316m-6.632-6l6.632-3.316m0 0a3 3 0 105.367-2.684 3 3 0 00-5.367 2.684zm0 9.316a3 3 0 105.368 2.684 3 3 0 00-5.368-2.684z" />
  </svg>
);
const IconHeart = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M4.318 6.318a4.5 4.5 0 000 6.364L12 20.364l7.682-7.684a4.5 4.5 0 00-6.364-6.364L12 7.636l-1.318-1.318a4.5 4.5 0 00-6.364 0z" />
  </svg>
);
const IconSidebar = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <rect x="3" y="3" width="18" height="18" rx="2" />
    <path strokeLinecap="round" strokeLinejoin="round" d="M15 3v18" />
  </svg>
);
const IconMore = () => (
  <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
    <circle cx="12" cy="12" r="1.5" />
    <circle cx="12" cy="5" r="1.5" />
    <circle cx="12" cy="19" r="1.5" />
  </svg>
);

export function ImageModal({
  isOpen,
  images,
  currentIndex,
  onClose,
  onSelectIndex,
  senderName,
  sentAt,
  privateImage,
  onImageError,
}: ImageModalProps) {
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);
  const [isMaximized, setIsMaximized] = useState(false);
  const [showSidebar, setShowSidebar] = useState(true);

  // Position state (Centered initially)
  const [position, setPosition] = useState<{ x: number; y: number } | null>(null);
  const modalRef = useRef<HTMLDivElement>(null);
  const isDraggingRef = useRef(false);
  const dragStartRef = useRef<{ x: number; y: number }>({ x: 0, y: 0 });

  useEffect(() => {
    setZoom(1);
    setRotation(0);
  }, [currentIndex, isOpen]);

  // Center window on open
  useEffect(() => {
    if (isOpen && typeof window !== "undefined") {
      const w = 880;
      const h = 580;
      const initialX = Math.max(20, (window.innerWidth - w) / 2);
      const initialY = Math.max(20, (window.innerHeight - h) / 2);
      setPosition({ x: initialX, y: initialY });
    }
  }, [isOpen]);

  // Keyboard navigation
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (!isOpen) return;
      if (e.key === "Escape") onClose();
      if (e.key === "ArrowLeft" || e.key === "ArrowUp") {
        if (currentIndex > 0) onSelectIndex(currentIndex - 1);
      }
      if (e.key === "ArrowRight" || e.key === "ArrowDown") {
        if (currentIndex < images.length - 1) onSelectIndex(currentIndex + 1);
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [isOpen, currentIndex, images.length, onClose, onSelectIndex]);

  // 60FPS Drag Handlers
  const handleMouseDown = (e: React.MouseEvent) => {
    if (isMaximized) return;
    isDraggingRef.current = true;
    const currentX = position?.x ?? 100;
    const currentY = position?.y ?? 100;
    dragStartRef.current = { x: e.clientX - currentX, y: e.clientY - currentY };
  };

  useEffect(() => {
    const handleMouseMove = (e: MouseEvent) => {
      if (!isDraggingRef.current || !modalRef.current) return;
      const rawX = e.clientX - dragStartRef.current.x;
      const rawY = e.clientY - dragStartRef.current.y;

      // Giữ cho thanh Header luôn nằm trong tầm nhìn (không bị kéo lọt lên trên đỉnh màn hình)
      const constrainedY = Math.max(10, Math.min(rawY, window.innerHeight - 80));
      const constrainedX = Math.max(-500, Math.min(rawX, window.innerWidth - 100));

      setPosition({ x: constrainedX, y: constrainedY });
    };

    const handleMouseUp = () => {
      isDraggingRef.current = false;
    };

    window.addEventListener("mousemove", handleMouseMove);
    window.addEventListener("mouseup", handleMouseUp);
    return () => {
      window.removeEventListener("mousemove", handleMouseMove);
      window.removeEventListener("mouseup", handleMouseUp);
    };
  }, []);

  // Mở cửa sổ Trình duyệt Pop-out Độc lập (Cho phép kéo sang Monitor 2 hoặc ra ngoài Desktop!)
  const handlePopoutWindow = () => {
    if (privateImage || typeof window === "undefined" || images.length === 0) return;
    const currentImg = images[currentIndex] || images[0];
    const w = 960;
    const h = 640;
    const left = Math.max(0, (window.screen.width - w) / 2);
    const top = Math.max(0, (window.screen.height - h) / 2);

    window.open(
      currentImg.url,
      "ImageViewerPopout",
      `width=${w},height=${h},left=${left},top=${top},resizable=yes,scrollbars=no,status=no,toolbar=no,menubar=no`
    );
  };

  if (!isOpen || images.length === 0 || typeof document === "undefined") return null;

  const currentImg = images[currentIndex] || images[0];
  const title = currentImg.fileName || "Attached image";

  return createPortal(
    <>
      {/* Keep chat interactive while the image viewer is open. */}



      {/* Floating Draggable Window Container */}
      <div
        ref={modalRef}
        style={
          isMaximized
            ? undefined
            : position
              ? { left: `${position.x}px`, top: `${position.y}px` }
              : { left: "50%", top: "50%", transform: "translate(-50%, -50%)" }
        }
        className={[
          "fixed z-[9999] flex flex-col bg-[#202020] text-white rounded-xl shadow-2xl border border-white/15 overflow-hidden select-none pointer-events-auto",
          isMaximized ? "inset-3 w-auto h-auto rounded-xl" : "w-[880px] h-[580px]",
        ].join(" ")}
      >
        {/* Header Title Bar (Draggable) */}
        <div
          onMouseDown={handleMouseDown}
          className="flex items-center justify-between px-4 py-2 bg-[#2d2d2d] border-b border-white/10 cursor-move shrink-0"
        >
          <div className="flex items-center gap-2 truncate">
            <span className="text-sm">🖼️</span>
            <span className="text-xs font-semibold truncate text-slate-200">
              {title}
            </span>
          </div>

          {/* Window Action Controls: Pop-out, Minimize/Maximize, Close */}
          <div className="flex items-center gap-1.5">
            {!privateImage && <button
              onClick={handlePopoutWindow}
              className="h-7 px-2 rounded-lg bg-sky-500/20 hover:bg-sky-500/30 text-sky-300 flex items-center gap-1 text-[11px] font-medium transition border border-sky-500/30"
              title="Open separate browser window (allows dragging outside the desktop viewport)"
            >
              <IconExternalWindow />
              <span>Separate window</span>
            </button>}
            <button
              onClick={() => setIsMaximized(!isMaximized)}
              className="h-7 w-7 hover:bg-white/10 rounded-lg flex items-center justify-center text-slate-400 hover:text-white transition"
              title={isMaximized ? "Restore" : "Maximize"}
            >
              {isMaximized ? <IconRestore /> : <IconMaximize />}
            </button>
            <button
              onClick={onClose}
              className="h-7 w-7 hover:bg-red-500/80 rounded-lg flex items-center justify-center text-white transition font-bold"
              title="Close (Esc)"
            >
              <IconX />
            </button>
          </div>
        </div>

        {/* Main Stage Grid: Image View (Left) + Vertical Sidebar (Right) */}
        <div className="flex flex-1 min-h-0 bg-[#191919]">
          {/* Main Stage Area */}
          <div className="relative flex-1 flex flex-col justify-between overflow-hidden bg-[#181818]">
            {/* Zalo Style Vertical Pill Capsule Arrows for Navigation */}
            {images.length > 1 && (
              <div className="absolute right-4 top-1/2 -translate-y-1/2 flex flex-col bg-black/60 backdrop-blur-md rounded-full border border-white/10 z-20 overflow-hidden shadow-2xl">
                <button
                  disabled={currentIndex === 0}
                  onClick={() => onSelectIndex(currentIndex - 1)}
                  className="h-9 w-9 flex items-center justify-center text-white hover:bg-white/20 disabled:opacity-30 disabled:hover:bg-transparent transition"
                  title="Previous image"
                >
                  <IconChevronUp />
                </button>
                <div className="h-px bg-white/10 w-full" />
                <button
                  disabled={currentIndex === images.length - 1}
                  onClick={() => onSelectIndex(currentIndex + 1)}
                  className="h-9 w-9 flex items-center justify-center text-white hover:bg-white/20 disabled:opacity-30 disabled:hover:bg-transparent transition"
                  title="Next image"
                >
                  <IconChevronDown />
                </button>
              </div>
            )}

            {/* Central Display Image */}
            <div className="flex-1 flex items-center justify-center p-6 overflow-hidden">
              <img
                src={currentImg.url}
                referrerPolicy={privateImage ? "no-referrer" : undefined}
                onError={onImageError}
                alt={title}
                style={{
                  transform: `scale(${zoom}) rotate(${rotation}deg)`,
                  transition: "transform 0.15s ease-out",
                }}
                className="max-h-full max-w-full object-contain drop-shadow-2xl rounded"
              />
            </div>

            {/* Bottom Toolbar */}
            <div className="flex items-center justify-between px-4 py-2.5 bg-[#252525] border-t border-white/5 shrink-0">
              {/* Left: User Avatar & Name */}
              <div className="flex items-center gap-2.5">
                <div className="h-7 w-7 rounded-full bg-sky-600 border border-sky-400/30 flex items-center justify-center text-xs font-bold text-white shadow">
                  🎧
                </div>
                <div className="leading-tight">
                  <div className="text-xs font-semibold text-slate-100">{senderName || "Customer"}</div>
                  {sentAt && <div className="text-[10px] text-slate-400">{sentAt}</div>}
                </div>
              </div>

              {/* Center: Action Toolbar */}
              <div className="flex items-center gap-3 text-slate-300">
                {!privateImage && <button
                  className="hover:text-white transition p-1 rounded hover:bg-white/5"
                  title="Copy image link"
                  onClick={() => {
                    navigator.clipboard
                      .writeText(currentImg.url)
                      .then(() => toast.success("Image link copied"))
                      .catch(() => toast.error("Could not copy the image link"));
                  }}
                >
                  <IconShare />
                </button>}

                {!privateImage && <a
                  href={currentImg.url}
                  download={currentImg.fileName || "image"}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="hover:text-emerald-400 transition p-1 rounded hover:bg-white/5"
                  title="Download"
                >
                  <IconDownload />
                </a>}

                <div className="h-4 w-px bg-white/20" />

                <button
                  onClick={() => setZoom((z) => Math.min(z + 0.25, 3))}
                  className="hover:text-sky-400 transition p-1 rounded hover:bg-white/5"
                  title="Zoom in"
                >
                  <IconZoomIn />
                </button>
                <button
                  onClick={() => setZoom((z) => Math.max(z - 0.25, 0.5))}
                  className="hover:text-sky-400 transition p-1 rounded hover:bg-white/5"
                  title="Zoom out"
                >
                  <IconZoomOut />
                </button>
                <button
                  onClick={() => setRotation((r) => (r + 90) % 360)}
                  className="hover:text-sky-400 transition p-1 rounded hover:bg-white/5"
                  title="Rotate image"
                >
                  <IconRotate />
                </button>
              </div>

              {/* Right: Controls & Toggle Sidebar */}
              <div className="flex items-center gap-2 text-slate-400">
                <button
                  type="button"
                  disabled
                  className="p-1 rounded opacity-40 cursor-not-allowed"
                  title="Reactions on images are coming soon"
                >
                  <IconHeart />
                </button>
                <button
                  onClick={() => setShowSidebar(!showSidebar)}
                  className={`transition p-1 rounded hover:bg-white/5 ${
                    showSidebar ? "text-sky-400" : "hover:text-white"
                  }`}
                  title="Show/hide the image list on the right"
                >
                  <IconSidebar />
                </button>
                <button
                  onClick={onClose}
                  className="px-2 py-1 rounded bg-red-500/20 hover:bg-red-600 text-red-300 hover:text-white transition text-[11px] font-semibold border border-red-500/30 flex items-center gap-1 ml-1"
                  title="Close image viewer (Esc)"
                >
                  <IconX />
                <span>Close</span>
                </button>
              </div>
            </div>
          </div>

          {/* Right Vertical Thumbnail Sidebar (Zalo Style) */}
          {showSidebar && (
            <div className="w-48 flex flex-col bg-[#242424] border-l border-white/5 shrink-0 p-3">
              <div className="text-[11px] text-slate-400 font-semibold mb-2 flex justify-between items-center">
                <span>Today</span>
                <span className="text-[10px] text-slate-500">{images.length} images</span>
              </div>

              <div className="flex-1 overflow-y-auto space-y-2.5 pr-1 no-scrollbar">
                {images.map((img, idx) => (
                  <button
                    key={idx}
                    onClick={() => onSelectIndex(idx)}
                    className={[
                      "w-full rounded-lg overflow-hidden border-2 transition block relative group text-left",
                      idx === currentIndex
                        ? "border-sky-500 ring-2 ring-sky-500/30 opacity-100"
                        : "border-transparent opacity-60 hover:opacity-100",
                    ].join(" ")}
                  >
                    <img src={img.url} alt="Thumb" referrerPolicy={privateImage ? "no-referrer" : undefined}
                      className="h-20 w-full object-cover rounded-md" />
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    </>,
    document.body
  );
}
