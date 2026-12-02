"use client";

import React, { useEffect, useRef, useState } from "react";
import { ChannelResponse, TelegramConnectionResponse } from "@/services/channel.service";
import { Settings, Trash2, RefreshCw, Loader2, Send, Check, ChevronDown } from "lucide-react";
import { ConfirmModal } from "@/components/ui/confirm-modal";

function formatRelativeTime(epochSeconds?: number): string | null {
  if (!epochSeconds) return null;
  const diffMs = Date.now() - epochSeconds * 1000;
  const minutes = Math.floor(diffMs / 60000);
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.floor(hours / 24)}d ago`;
}

interface TelegramChannelCardProps {
  channel: ChannelResponse;
  connection?: TelegramConnectionResponse;
  isCheckingConnection: boolean;
  onToggleStatus: (id: string) => void;
  onEdit: (channel: ChannelResponse) => void;
  onReconnect: (id: string) => void;
  onDelete: (id: string) => void;
}

export function TelegramChannelCard({
  channel,
  connection,
  isCheckingConnection,
  onToggleStatus,
  onEdit,
  onReconnect,
  onDelete,
}: TelegramChannelCardProps) {
  // Lombok sinh getter isActive() nên JSON có thể về dưới khoá "active".
  const isChannelActive = channel.isActive ?? (channel as { active?: boolean }).active ?? true;
  const botUsername = channel.config?.botUsername;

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
    // Chọn đúng trạng thái hiện tại thì không có gì để đổi, khỏi hỏi lại.
    if (activate === isChannelActive) return;
    setPendingStatus(activate);
  };

  const handleConfirmStatusChange = () => {
    onToggleStatus(channel.id);
    setPendingStatus(null);
  };

  return (
    <div className="p-5 rounded-2xl border border-slate-800/80 bg-[#14151b] space-y-4 shadow-xl hover:border-slate-700/80 transition duration-200">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0 border border-white/10 bg-sky-500/15 text-sky-400">
            <Send className="w-4 h-4" />
          </div>
          <div className="min-w-0">
            <h3 className="font-semibold text-sm text-white truncate">{channel.displayName}</h3>
            <span className="text-[11px] text-slate-500 font-mono block truncate">
              {botUsername ? `@${botUsername}` : `ID: ${channel.id}`}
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
            title="Click to enable or pause this channel"
          >
            <span
              className={`w-2 h-2 rounded-full ${
                isChannelActive ? "bg-emerald-400 animate-pulse" : "bg-slate-500"
              }`}
            ></span>
            {isChannelActive ? "Active" : "Paused"}
            <ChevronDown className={`w-3 h-3 transition-transform ${isStatusMenuOpen ? "rotate-180" : ""}`} />
          </button>

          {isStatusMenuOpen && (
            <div className="absolute right-0 top-full mt-1.5 w-44 rounded-xl border border-white/10 bg-[#12141a] py-1.5 shadow-[0_24px_60px_rgba(0,0,0,0.7)] z-20 animate-in fade-in duration-100">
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
                  {isChannelActive === option.value && <Check className="w-3.5 h-3.5 text-sky-400 shrink-0" />}
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Webhook status */}
      <div className="rounded-xl border border-slate-800/80 bg-[#090a0d] p-3 space-y-1.5">
        {isCheckingConnection ? (
          <p className="text-[11px] text-slate-400 flex items-center gap-1.5">
            <Loader2 className="w-3 h-3 animate-spin" />
            <span>Checking connection...</span>
          </p>
        ) : connection ? (
          <>
            {(() => {
              const hasInboundError = !!connection.lastInboundErrorMessage;
              const tone = !connection.connected
                ? { dot: "bg-amber-400", text: "text-amber-400", label: "Webhook disconnected" }
                : hasInboundError
                  ? { dot: "bg-rose-400", text: "text-rose-400", label: "Connected, but message processing failed" }
                  : { dot: "bg-emerald-400", text: "text-emerald-400", label: "Webhook connected" };
              return (
                <p className="text-[11px] flex items-center gap-1.5 font-medium">
                  <span className={`w-1.5 h-1.5 rounded-full ${tone.dot}`}></span>
                  <span className={tone.text}>{tone.label}</span>
                </p>
              );
            })()}

            {connection.message && (
              <p className="text-[11px] text-slate-500 leading-relaxed">{connection.message}</p>
            )}

            {connection.lastInboundErrorMessage && (
              <p className="text-[11px] text-rose-400 leading-relaxed">
                Processing error
                {formatRelativeTime(connection.lastInboundErrorAt)
                  ? ` (${formatRelativeTime(connection.lastInboundErrorAt)})`
                  : ""}
                : {connection.lastInboundErrorMessage}
              </p>
            )}

            {connection.lastErrorMessage && (
              <p
                className={`text-[11px] leading-relaxed ${connection.lastErrorStale ? "text-slate-600" : "text-rose-400/90"}`}
              >
                Telegram error
                {formatRelativeTime(connection.lastErrorDate)
                  ? ` (${formatRelativeTime(connection.lastErrorDate)})`
                  : ""}
                : {connection.lastErrorMessage}
                {connection.lastErrorStale && " — previous error before last reconnect, safe to ignore."}
              </p>
            )}

            {!!connection.pendingUpdateCount && connection.pendingUpdateCount > 0 && (
              <p className="text-[11px] text-slate-500">
                {connection.pendingUpdateCount} pending update{connection.pendingUpdateCount > 1 ? "s" : ""} waiting to be delivered.
              </p>
            )}
          </>
        ) : (
          <p className="text-[11px] text-slate-500">Unable to verify webhook status.</p>
        )}
      </div>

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
          onClick={() => onReconnect(channel.id)}
          disabled={isCheckingConnection || !isChannelActive}
          className="flex-1 py-2 bg-sky-500/10 hover:bg-sky-500/20 text-sky-400 text-xs font-medium rounded-xl transition flex items-center justify-center gap-1.5 border border-sky-500/20 cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
          title={
            !isChannelActive
              ? "Channel is paused — re-enable it before reconnecting the webhook"
              : "Re-register webhook with Telegram"
          }
        >
          <RefreshCw className={`w-3.5 h-3.5 ${isCheckingConnection ? "animate-spin" : ""}`} />
          <span>Reconnect</span>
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
        title={pendingStatus ? "Re-enable Telegram Channel?" : "Pause Telegram Channel?"}
        description={
          pendingStatus
            ? "The bot will re-register its webhook and resume receiving customer messages in your Inbox."
            : "The bot will unregister its webhook and stop receiving new messages until you re-enable it. Messages sent while paused will not be captured."
        }
        confirmText={pendingStatus ? "Enable Channel" : "Pause Channel"}
        cancelText="Cancel"
        variant={pendingStatus ? "info" : "warning"}
        onClose={() => setPendingStatus(null)}
        onConfirm={handleConfirmStatusChange}
      />
    </div>
  );
}
