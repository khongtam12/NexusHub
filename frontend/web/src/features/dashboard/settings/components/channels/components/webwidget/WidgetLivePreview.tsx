"use client";

import React from "react";
import { Eye } from "lucide-react";

interface WidgetLivePreviewProps {
  displayName: string;
  title: string;
  primaryColor: string;
  logoUrl: string;
  welcomeMessage: string;
}

export function WidgetLivePreview({
  displayName,
  title,
  primaryColor,
  logoUrl,
  welcomeMessage,
}: WidgetLivePreviewProps) {
  const initialChar = (displayName || title || "W").charAt(0).toUpperCase();

  return (
    <div className="p-6 bg-[#090a0d] flex flex-col justify-center items-center relative select-none">
      <span className="absolute top-4 left-4 text-[10px] font-semibold uppercase tracking-wider bg-slate-800/80 border border-slate-700/50 text-slate-300 px-2.5 py-1 rounded-full flex items-center gap-1.5">
        <Eye className="w-3 h-3 text-orange-400" />
        <span>Xem trước giao diện</span>
      </span>

      {/* Khung Chat Preview */}
      <div className="w-[290px] h-[370px] bg-[#0f172a] border border-slate-800 rounded-2xl shadow-2xl flex flex-col overflow-hidden text-xs mt-6">
        {/* Header động đổi màu */}
        <div
          className="p-3 text-white font-bold flex items-center gap-2 justify-between transition-colors duration-300 shadow-sm"
          style={{ backgroundColor: primaryColor }}
        >
          <div className="flex items-center gap-2 truncate">
            {logoUrl ? (
              <img src={logoUrl} alt="Logo" className="w-6 h-6 rounded-full object-cover border border-white/20" />
            ) : (
              <div className="w-6 h-6 rounded-full bg-white/20 flex items-center justify-center text-xs font-bold text-white font-mono shrink-0">
                {initialChar}
              </div>
            )}
            <span className="truncate text-xs font-semibold">{title}</span>
          </div>
          <span className="text-xs opacity-80 cursor-pointer">✕</span>
        </div>

        {/* Body Tin Nhắn Preview */}
        <div className="flex-1 p-3 space-y-2.5 overflow-y-auto bg-[#0f172a]">
          <div className="bg-slate-800 text-slate-200 p-2.5 rounded-2xl max-w-[85%] self-start text-[11px] leading-relaxed shadow-sm">
            {welcomeMessage}
          </div>
          <div
            className="text-white p-2.5 rounded-2xl max-w-[85%] ml-auto text-[11px] leading-relaxed shadow-sm"
            style={{ backgroundColor: primaryColor }}
          >
            Tôi cần tư vấn thông tin sản phẩm
          </div>
        </div>

        {/* Footer Preview */}
        <div className="p-2 border-t border-slate-800/80 flex gap-2 bg-[#1e293b]/50">
          <input
            disabled
            placeholder="Nhập tin nhắn..."
            className="flex-1 bg-[#0f172a] border border-slate-700/60 rounded-xl p-2 text-[10px] text-slate-400 outline-none"
          />
          <button
            disabled
            className="px-3 py-1 text-white font-semibold rounded-xl text-[10px] transition-colors"
            style={{ backgroundColor: primaryColor }}
          >
            Gửi
          </button>
        </div>
      </div>

      {/* Nút Bong Bóng Nổi Preview */}
      <div
        className="absolute bottom-6 right-6 w-11 h-11 rounded-full flex items-center justify-center text-white shadow-xl transition-all duration-300 overflow-hidden"
        style={{ backgroundColor: primaryColor }}
      >
        {logoUrl ? (
          <img src={logoUrl} alt="Logo" className="w-full h-full object-cover" />
        ) : (
          <span className="font-bold text-sm text-white font-mono">
            {initialChar}
          </span>
        )}
      </div>
    </div>
  );
}
