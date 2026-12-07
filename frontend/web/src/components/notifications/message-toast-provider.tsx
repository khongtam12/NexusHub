"use client";

import React, {
  createContext,
  useContext,
  useState,
  useCallback,
  ReactNode,
} from "react";
import { Avatar } from "@/components/ui/avatar";
import {
  InstagramBrandIcon,
  TelegramBrandIcon,
} from "@/components/icons/channel-brand-icons";

export interface MessageToast {
  id: string;
  conversationId: string;
  contactName: string;
  contactAvatarUrl?: string;
  channelType?: string;
  content: string;
  sentAt?: string;
}

interface MessageToastContextType {
  showToast: (toast: Omit<MessageToast, "id">) => void;
  removeToast: (id: string) => void;
}

const MessageToastContext = createContext<MessageToastContextType | null>(null);

export function useMessageToast() {
  const context = useContext(MessageToastContext);
  if (!context) {
    throw new Error(
      "useMessageToast must be used within a MessageToastProvider",
    );
  }
  return context;
}

interface MessageToastProviderProps {
  children: ReactNode;
  onSelectConversation?: (convId: string, channelType?: string) => void;
}

export function MessageToastProvider({
  children,
  onSelectConversation,
}: MessageToastProviderProps) {
  const [toasts, setToasts] = useState<MessageToast[]>([]);

  const removeToast = useCallback((id: string) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const showToast = useCallback(
    (toastData: Omit<MessageToast, "id">) => {
      const id = `toast-${Date.now()}-${Math.random().toString(36).substring(2, 6)}`;
      const newToast: MessageToast = { ...toastData, id };

      setToasts((prev) => [newToast, ...prev.slice(0, 4)]); // Tối đa 5 toast trên màn hình

      // Tự động đóng toast sau 5 giây
      setTimeout(() => {
        removeToast(id);
      }, 5000);
    },
    [removeToast],
  );

  return (
    <MessageToastContext.Provider value={{ showToast, removeToast }}>
      {children}

      {/* Floating Toast Notification Container ở góc dưới bên phải */}
      <div className="fixed bottom-4 right-4 z-[400] flex flex-col-reverse gap-2.5 max-w-sm w-full pointer-events-none">
        {toasts.map((toast) => {
          const channel = (toast.channelType || "messenger").toLowerCase();
          const channelIcon =
            channel === "email" ? (
              "✉️"
            ) : channel === "whatsapp" ? (
              "📞"
            ) : channel === "phone" ? (
              "☎️"
            ) : channel.includes("instagram") ? (
              <InstagramBrandIcon />
            ) : channel.includes("telegram") ? (
              <TelegramBrandIcon />
            ) : (
              "💬"
            );
          const channelBg =
            channel === "email"
              ? "bg-indigo-500"
              : channel === "whatsapp"
                ? "bg-green-500"
                : channel === "phone"
                  ? "bg-rose-500"
                  : channel.includes("instagram")
                    ? "bg-gradient-to-tr from-[#f9ce34] via-[#ee2a7b] to-[#6228d7]"
                    : channel.includes("telegram")
                      ? "bg-[#229ED9]"
                      : "bg-sky-500";

          return (
            <div
              key={toast.id}
              translate="no"
              onClick={() => {
                if (onSelectConversation) {
                  onSelectConversation(toast.conversationId, toast.channelType);
                }
                removeToast(toast.id);
              }}
              className="notranslate pointer-events-auto flex items-start gap-3 p-3.5 bg-[#181d2a]/95 backdrop-blur-md border border-sky-500/30 rounded-2xl shadow-2xl text-white cursor-pointer hover:border-sky-400 hover:bg-[#1f2638] transition-all duration-200 animate-in fade-in slide-in-from-bottom-4 duration-300 group relative"
            >
              {/* Avatar + Icon Kênh */}
              <div className="relative shrink-0">
                <Avatar
                  src={toast.contactAvatarUrl}
                  name={toast.contactName}
                  size={40}
                  shape="rounded"
                  className="ring-2 ring-white/10"
                  fallback={
                    <div
                      className={[
                        "flex h-10 w-10 items-center justify-center rounded-xl text-base font-bold shadow-md text-white",
                        channelBg,
                      ].join(" ")}
                    >
                      {channelIcon}
                    </div>
                  }
                />

                <span
                  className={[
                    "absolute -bottom-1 -right-1 flex h-4 w-4 items-center justify-center rounded-full text-[9px] font-bold shadow ring-1 ring-black/40 text-white",
                    channelBg,
                  ].join(" ")}
                >
                  {channelIcon}
                </span>
              </div>

              {/* Chi tiết nội dung Thông báo */}
              <div className="flex-1 min-w-0 pr-4">
                <div className="flex items-center justify-between gap-1">
                  <span className="text-xs font-bold text-white truncate">
                    {toast.contactName || "New customer"}
                  </span>
                  <span className="text-[10px] text-sky-400 font-semibold shrink-0">
                    Just now
                  </span>
                </div>

                <p className="mt-0.5 text-xs text-slate-300 line-clamp-2 leading-relaxed">
                  {toast.content}
                </p>

                <div className="mt-1 flex items-center gap-1 text-[10px] text-sky-400 font-medium group-hover:underline">
                  <span>Open conversation</span>
                  <span>→</span>
                </div>
              </div>

              {/* Nút Đóng Toast */}
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  removeToast(toast.id);
                }}
                className="absolute top-2 right-2 flex h-5 w-5 items-center justify-center rounded-full hover:bg-white/10 text-slate-400 hover:text-white text-xs transition"
                title="Dismiss notification"
              >
                ✕
              </button>
            </div>
          );
        })}
      </div>
    </MessageToastContext.Provider>
  );
}
