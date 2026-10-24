"use client";

import React from "react";
import { CheckCircle2, Plus } from "lucide-react";

interface PublishedVersionBannerProps {
  version: number;
  typeLabel?: string;
  onCreateDraftFromCurrent: () => void;
}

export function PublishedVersionBanner({
  version,
  typeLabel = "phiên bản",
  onCreateDraftFromCurrent,
}: PublishedVersionBannerProps) {
  return (
    <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 rounded-2xl border border-emerald-500/30 bg-emerald-500/10 p-4.5 text-xs text-emerald-300 shadow-xs">
      <div className="flex items-center gap-2.5">
        <CheckCircle2 className="h-4.5 w-4.5 text-emerald-400 shrink-0" />
        <div>
          <span className="font-semibold text-emerald-200">
            {typeLabel} v{version} đang có hiệu lực (Live - Read only).
          </span>{" "}
          <span className="text-emerald-300/80">
            Để chỉnh sửa hoặc thêm cấu hình mới, vui lòng tạo bản nháp mới kế thừa từ phiên bản này.
          </span>
        </div>
      </div>
      <button
        type="button"
        onClick={onCreateDraftFromCurrent}
        className="inline-flex items-center gap-1.5 shrink-0 rounded-xl bg-emerald-600 px-3.5 py-1.5 text-xs font-semibold text-white transition hover:bg-emerald-500 cursor-pointer shadow-xs active:scale-95"
      >
        <Plus className="h-3.5 w-3.5" />
        <span>Tạo Draft từ v{version}</span>
      </button>
    </div>
  );
}
