"use client";

import { useRef, useState, useEffect } from "react";
import { ChannelResponse, FacebookConnectionResponse } from "@/services/channel.service";
import { Check, ChevronDown, Loader2, MessageCircle, RefreshCw, Settings, Trash2 } from "lucide-react";
import { ConfirmModal } from "@/components/ui/confirm-modal";

interface FacebookChannelCardProps {
  channel: ChannelResponse;
  connection?: FacebookConnectionResponse;
  isCheckingConnection: boolean;
  onToggleStatus: (id: string) => void;
  onEdit: (channel: ChannelResponse) => void;
  onReconnect: (channel: ChannelResponse) => void;
  onDelete: (id: string) => void;
}

function formatRelativeTime(epochSeconds?: number): string | null {
  if (!epochSeconds) return null;
  const minutes = Math.floor((Date.now() - epochSeconds * 1000) / 60000);
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes} minutes ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} hours ago`;
  return `${Math.floor(hours / 24)} days ago`;
}

export function FacebookChannelCard({
  channel,
  connection,
  isCheckingConnection,
  onToggleStatus,
  onEdit,
  onReconnect,
  onDelete,
}: FacebookChannelCardProps) {
  const config = channel.config as Record<string, unknown>;
  const isChannelActive = channel.isActive ?? (channel as { active?: boolean }).active ?? true;
  const pageId = String(connection?.pageId || config.pageId || "");
  const shouldShowConnectionNotice =
    isCheckingConnection || !connection?.configured || Boolean(connection?.lastInboundErrorMessage);
  const [isStatusMenuOpen, setIsStatusMenuOpen] = useState(false);
  const [pendingStatus, setPendingStatus] = useState<boolean | null>(null);
  const statusMenuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isStatusMenuOpen) return;
    const handleClickOutside = (event: MouseEvent) => {
      if (statusMenuRef.current && !statusMenuRef.current.contains(event.target as Node)) {
        setIsStatusMenuOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, [isStatusMenuOpen]);

  const handleSelectStatus = (activate: boolean) => {
    setIsStatusMenuOpen(false);
    if (activate === isChannelActive) return;
    setPendingStatus(activate);
  };

  return (
    <div className="p-5 rounded-2xl border border-slate-800/80 bg-[#14151b] space-y-4 shadow-xl hover:border-slate-700/80 transition duration-200">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0 border border-white/10 bg-blue-500/15 text-blue-400">
            <MessageCircle className="w-4 h-4" />
          </div>
          <div className="min-w-0">
            <h3 className="font-semibold text-sm text-white truncate">{channel.displayName}</h3>
            <span className="text-[11px] text-slate-500 font-mono block truncate">
              {pageId ? `Page ${pageId}` : `ID: ${channel.id}`}
            </span>
          </div>
        </div>

        <div className="relative shrink-0" ref={statusMenuRef}>
          <button
            type="button"
            onClick={() => setIsStatusMenuOpen((prev) => !prev)}
            className={`px-3 py-1 text-xs rounded-full font-medium transition cursor-pointer flex items-center gap-1.5 ${
              isChannelActive
                ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/30 hover:bg-emerald-500/20"
                : "bg-slate-800 text-slate-400 border border-slate-700 hover:bg-slate-700"
            }`}
          >
            <span className={`w-2 h-2 rounded-full ${isChannelActive ? "bg-emerald-400" : "bg-slate-500"}`}></span>
            {isChannelActive ? "Active" : "Paused"}
            <ChevronDown className={`w-3 h-3 transition-transform ${isStatusMenuOpen ? "rotate-180" : ""}`} />
          </button>

          {isStatusMenuOpen && (
            <div className="absolute right-0 top-full mt-1.5 w-36 rounded-xl border border-white/10 bg-[#12141a] py-1.5 shadow-[0_24px_60px_rgba(0,0,0,0.7)] z-20">
              {[
                { value: true, label: "Active", dot: "bg-emerald-400" },
                { value: false, label: "Paused", dot: "bg-slate-500" },
              ].map((option) => (
                <button
                  key={String(option.value)}
                  type="button"
                  onClick={() => handleSelectStatus(option.value)}
                  className="flex w-full items-center justify-between gap-2 px-3 py-2 text-xs text-left text-slate-200 hover:bg-white/5 transition cursor-pointer"
                >
                  <span className="flex items-center gap-2">
                    <span className={`w-1.5 h-1.5 rounded-full ${option.dot}`}></span>
                    {option.label}
                  </span>
                  {isChannelActive === option.value && <Check className="w-3.5 h-3.5 text-blue-400 shrink-0" />}
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {shouldShowConnectionNotice && (
        <div className="rounded-xl border border-slate-800/80 bg-[#090a0d] p-3 space-y-2">
          {isCheckingConnection ? (
            <p className="text-[11px] text-slate-400 flex items-center gap-1.5">
              <Loader2 className="w-3 h-3 animate-spin" />
              <span>Checking configuration...</span>
            </p>
          ) : (
            <>
              {!connection?.configured && (
                <p className="text-[11px] flex items-center gap-1.5 font-medium">
                  <span className="w-1.5 h-1.5 rounded-full bg-amber-400"></span>
                  <span className="text-amber-400">Missing required configuration</span>
                </p>
              )}
              {!connection?.configured && connection?.message && (
                <p className="text-[11px] text-slate-500 leading-relaxed">{connection.message}</p>
              )}
              {connection?.lastInboundErrorMessage && (
                <p className="text-[11px] text-rose-400 leading-relaxed">
                  Last inbound error{formatRelativeTime(connection.lastInboundErrorAt) ? ` (${formatRelativeTime(connection.lastInboundErrorAt)})` : ""}: {connection.lastInboundErrorMessage}
                </p>
              )}
            </>
          )}
        </div>
      )}

      <div className="flex items-center gap-2 pt-3 border-t border-slate-800/80">
        <button
          type="button"
          onClick={() => onEdit(channel)}
          className="flex-1 py-2 bg-slate-800/80 hover:bg-slate-700 text-xs font-medium rounded-xl transition text-slate-200 flex items-center justify-center gap-1.5 cursor-pointer"
        >
          <Settings className="w-3.5 h-3.5 text-slate-400" />
          <span>Edit</span>
        </button>
        <button
          type="button"
          onClick={() => onReconnect(channel)}
          className="px-3 py-2 bg-blue-500/10 hover:bg-blue-500/20 text-blue-300 text-xs font-medium rounded-xl transition border border-blue-500/20 cursor-pointer"
          title="Reconnect Facebook and refresh the Page access token"
        >
          <RefreshCw className="w-3.5 h-3.5" />
        </button>
        <button
          type="button"
          onClick={() => onDelete(channel.id)}
          className="px-3 py-2 bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 text-xs font-medium rounded-xl transition border border-rose-500/20 cursor-pointer"
          title="Delete channel"
        >
          <Trash2 className="w-3.5 h-3.5" />
        </button>
      </div>

      <ConfirmModal
        isOpen={pendingStatus !== null}
        title={pendingStatus ? "Reactivate Facebook channel?" : "Pause Facebook channel?"}
        description={
          pendingStatus
            ? "Inbound Messenger events will be accepted again for this channel."
            : "Meta may still call the webhook, but inbound events will be rejected until the channel is active again."
        }
        confirmText={pendingStatus ? "Activate" : "Pause"}
        cancelText="Cancel"
        variant={pendingStatus ? "info" : "warning"}
        onClose={() => setPendingStatus(null)}
        onConfirm={() => {
          onToggleStatus(channel.id);
          setPendingStatus(null);
        }}
      />
    </div>
  );
}
