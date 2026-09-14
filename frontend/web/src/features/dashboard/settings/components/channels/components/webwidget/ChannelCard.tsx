"use client";

import React from "react";
import { ChannelConfig, ChannelResponse } from "@/services/channel.service";
import { Settings, Code, Trash2 } from "lucide-react";

interface ChannelCardProps {
  channel: ChannelResponse;
  onToggleStatus: (id: string) => void;
  onEdit: (channel: ChannelResponse) => void;
  onShowSnippet: (snippet: string) => void;
  onDelete: (id: string) => void;
}

export function ChannelCard({
  channel,
  onToggleStatus,
  onEdit,
  onShowSnippet,
  onDelete,
}: ChannelCardProps) {
  const isChannelActive = channel.isActive ?? (channel as any).active ?? true;
  const initialChar = (channel.displayName || channel.channelType || "W").charAt(0).toUpperCase();
  const config = channel.config as ChannelConfig;

  return (
    <div className="p-5 rounded-2xl border border-slate-800/80 bg-[#14151b] space-y-4 shadow-xl hover:border-slate-700/80 transition duration-200">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div
            className="w-10 h-10 rounded-xl flex items-center justify-center font-bold text-sm text-white shadow-md overflow-hidden shrink-0 border border-white/10"
            style={{ backgroundColor: config.primaryColor || "#f97316" }}
          >
            {config.logoUrl ? (
              <img src={config.logoUrl} alt="Logo" className="w-full h-full object-cover" />
            ) : (
              <span className="font-bold text-base text-white font-mono">{initialChar}</span>
            )}
          </div>
          <div className="min-w-0">
            <h3 className="font-semibold text-sm text-white truncate">{channel.displayName}</h3>
            <span className="text-[11px] text-slate-500 font-mono block truncate">ID: {channel.id}</span>
          </div>
        </div>

        {/* CÔNG TẮC BẬT / TẮT TOGGLE SỐNG ĐỘNG */}
        <button
          type="button"
          onClick={() => onToggleStatus(channel.id)}
          className={`px-3 py-1 text-xs rounded-full font-medium transition cursor-pointer flex items-center gap-1.5 shrink-0 ${
            isChannelActive
              ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/30 hover:bg-emerald-500/20"
              : "bg-slate-800 text-slate-400 border border-slate-700 hover:bg-slate-700"
          }`}
          title="Bấm để Bật hoặc Tắt tạm dừng kênh"
        >
          <span
            className={`w-2 h-2 rounded-full ${
              isChannelActive ? "bg-emerald-400 animate-pulse" : "bg-slate-500"
            }`}
          ></span>
          {isChannelActive ? "Đang hoạt động" : "Đã tạm dừng"}
        </button>
      </div>

      <div className="flex items-center gap-2 pt-3 border-t border-slate-800/80">
        <button
          type="button"
          onClick={() => onEdit(channel)}
          className="flex-1 py-2 bg-slate-800/80 hover:bg-slate-700 text-xs font-medium rounded-xl transition text-slate-200 flex items-center justify-center gap-1.5 cursor-pointer"
        >
          <Settings className="w-3.5 h-3.5 text-slate-400" />
          <span>Chỉnh sửa</span>
        </button>

        {channel.channelType === "WEB_WIDGET" && (
          <button
            type="button"
            onClick={() => onShowSnippet(channel.embedScriptSnippet)}
            className="flex-1 py-2 bg-orange-500/10 hover:bg-orange-500/20 text-orange-400 text-xs font-medium rounded-xl transition flex items-center justify-center gap-1.5 border border-orange-500/20 cursor-pointer"
          >
            <Code className="w-3.5 h-3.5" />
            <span>Mã nhúng</span>
          </button>
        )}

        <button
          type="button"
          onClick={() => onDelete(channel.id)}
          className="px-3 py-2 bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 text-xs font-medium rounded-xl transition border border-rose-500/20 cursor-pointer"
          title="Xóa kênh"
        >
          <Trash2 className="w-3.5 h-3.5" />
        </button>
      </div>
    </div>
  );
}
