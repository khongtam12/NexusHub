"use client";

import { useMemo, type CSSProperties } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import type { Macro, MacroAction } from "@/services/macro.service";
import { renderBody } from "../utils/macro-tokens";

export const MANAGE_MACROS_HREF = "/dashboard/settings?tab=macros";

interface MacroPickerProps {
  items: Macro[];
  activeIndex: number;
  query: string;
  loading: boolean;
  /** Giá trị biến để xem trước nội dung sẽ được chèn. */
  values: Record<string, string>;
  onSelect: (macro: Macro) => void;
  onActiveChange: (index: number) => void;
  /** Mô tả action, dùng cho macro chỉ có action. */
  describeAction?: (action: MacroAction) => string;
  className?: string;
  style?: CSSProperties;
  /** ID cuộc trò chuyện hiện tại để có nút quay lại từ trang quản lý macro. */
  conversationId?: string | null;
}

/** Danh sách macro hiện khi agent gõ "/" trong ô soạn tin. */
export function MacroPicker({
  items,
  activeIndex,
  query,
  loading,
  values,
  onSelect,
  onActiveChange,
  describeAction,
  className = "",
  style,
  conversationId,
}: MacroPickerProps) {
  const searchParams = useSearchParams();
  const currentConvId = conversationId ?? searchParams?.get("conversationId");

  const manageHref = useMemo(() => {
    const params = new URLSearchParams();
    params.set("tab", "macros");
    if (currentConvId) {
      params.set("returnConversationId", currentConvId);
      params.set("returnUrl", `/dashboard/inbox?conversationId=${encodeURIComponent(currentConvId)}`);
    } else if (typeof window !== "undefined") {
      params.set("returnUrl", window.location.pathname + window.location.search);
    }
    return `/dashboard/settings?${params.toString()}`;
  }, [currentConvId]);

  return (
    <div
      role="listbox"
      aria-label="Macros"
      style={style}
      className={`z-40 w-[24rem] max-w-[calc(100vw-2rem)] overflow-hidden rounded-2xl border border-white/10 bg-[#1a1f2c] shadow-2xl ${className}`}
      // Giữ focus ở ô soạn tin khi bấm vào picker.
      onMouseDown={(e) => e.preventDefault()}
    >
      <div className="flex items-center justify-between border-b border-white/5 px-3 py-2">
        <span className="text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-400">
          Macros{query ? `: ${query}` : ""}
        </span>
        <Link
          href={manageHref}
          className="inline-flex items-center gap-1 text-[11px] font-medium text-sky-400 transition hover:text-sky-300"
          title="Chuyển đến trang cài đặt macro trong cùng trang"
        >
          <span>Quản lý macro</span>
        </Link>
      </div>

      <div className="max-h-72 overflow-y-auto no-scrollbar">
        {items.length === 0 ? (
          <div className="px-3 py-4 text-center text-xs text-slate-400">
            {loading ? "Đang tải macro..." : query ? "Không có macro phù hợp" : "Chưa có macro nào"}
          </div>
        ) : (
          items.map((macro, index) => {
            const actionCount = macro.actions?.length ?? 0;
            const actionOnly = !macro.body?.trim();
            const preview = actionOnly
              ? (macro.actions ?? []).map((a) => describeAction?.(a) ?? a.type).join(" · ")
              : renderBody(macro.body, values).replace(/\s+/g, " ").trim();
            return (
              <button
                key={macro.id}
                type="button"
                role="option"
                aria-selected={index === activeIndex}
                onMouseEnter={() => onActiveChange(index)}
                onClick={() => onSelect(macro)}
                className={[
                  "flex w-full flex-col gap-0.5 px-3 py-2 text-left transition",
                  index === activeIndex ? "bg-white/10" : "hover:bg-white/5",
                ].join(" ")}
              >
                <span className="flex items-center gap-2">
                  <span className="truncate text-sm font-medium text-white">{macro.name}</span>
                  {macro.visibility === "PERSONAL" && (
                    <span className="shrink-0 rounded border border-white/10 px-1 text-[10px] text-slate-400">
                      Cá nhân
                    </span>
                  )}
                  {actionOnly ? (
                    <span className="ml-auto shrink-0 rounded border border-violet-500/30 bg-violet-500/10 px-1 text-[10px] text-violet-200">
                      Áp dụng ngay
                    </span>
                  ) : (
                    actionCount > 0 && (
                      <span className="ml-auto shrink-0 rounded border border-violet-500/30 px-1 text-[10px] text-violet-300">
                        +{actionCount} action
                      </span>
                    )
                  )}
                </span>
                <span className="truncate text-[11px] text-slate-400">{preview}</span>
              </button>
            );
          })
        )}
      </div>

      <div className="border-t border-white/5 px-3 py-1.5 text-[10px] text-slate-500">
        ↑↓ chọn · Enter chèn · Esc đóng
      </div>
    </div>
  );
}
