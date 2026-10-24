"use client";

import React, { useState } from "react";
import { Plus, Tag, X } from "lucide-react";

interface TagChipInputProps {
  tags: string[];
  editable: boolean;
  onAddTag: (tag: string) => void;
  onRemoveTag: (index: number) => void;
  label?: string;
  subLabel?: string;
  hint?: string;
  placeholder?: string;
  emptyText?: string;
}

export function TagChipInput({
  tags,
  editable,
  onAddTag,
  onRemoveTag,
  label = "Cụm từ khóa kích hoạt (Phrases)",
  subLabel,
  hint = "Khớp không phân biệt hoa/thường",
  placeholder = "Nhập cụm từ khóa rồi nhấn Enter hoặc dấu phẩy (,)...",
  emptyText = "Chưa có từ khóa nào. Hãy nhập từ khóa bên dưới để kích hoạt rule.",
}: TagChipInputProps) {
  const [inputVal, setInputVal] = useState("");

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "Enter" || e.key === ",") {
      e.preventDefault();
      if (inputVal.trim()) {
        onAddTag(inputVal.trim());
        setInputVal("");
      }
    }
  };

  const handleAddClick = () => {
    if (inputVal.trim()) {
      onAddTag(inputVal.trim());
      setInputVal("");
    }
  };

  return (
    <div>
      <div className="flex items-center justify-between mb-2">
        <div className="flex items-center gap-1.5 text-xs font-semibold text-[#F5F6F8]">
          <Tag className="h-3.5 w-3.5 text-[#B5BBC5]" />
          <span>{label}</span>
          <span className="text-[#8B93A1] text-[11px] font-normal">
            {subLabel ?? `(${tags.length} cụm từ)`}
          </span>
        </div>

        {hint && <span className="text-[11px] text-[#8B93A1]">{hint}</span>}
      </div>

      {/* Tags Chips Display */}
      <div className="flex flex-wrap gap-1.5 min-h-9 p-2.5 rounded-xl border border-[#1f212e] bg-[#0d0e12]">
        {tags.length === 0 ? (
          <span className="text-xs text-[#8B93A1] italic py-0.5">{emptyText}</span>
        ) : (
          tags.map((tag, pIdx) => (
            <span
              key={pIdx}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#1f212e] bg-[#181a24] px-2.5 py-1 text-xs font-medium text-[#F5F6F8]"
            >
              <span>{tag}</span>
              {editable && (
                <button
                  type="button"
                  onClick={() => onRemoveTag(pIdx)}
                  className="hover:text-rose-400 text-[#8B93A1] transition cursor-pointer"
                  title="Xóa từ khóa"
                >
                  <X className="h-3 w-3" />
                </button>
              )}
            </span>
          ))
        )}
      </div>

      {/* Input row (only when editable) */}
      {editable && (
        <div className="mt-2.5 flex items-center gap-2">
          <input
            type="text"
            value={inputVal}
            onChange={(e) => setInputVal(e.target.value)}
            onKeyDown={handleKeyDown}
            placeholder={placeholder}
            className="flex-1 rounded-xl border border-[#1f212e] bg-[#0d0e12] px-3.5 py-2 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none focus:border-[#DCE6F2] focus-visible:ring-2 focus-visible:ring-[#DCE6F2]/30 transition"
          />
          <button
            type="button"
            onClick={handleAddClick}
            disabled={!inputVal.trim()}
            className="inline-flex items-center gap-1 rounded-xl border border-[#1f212e] bg-[#12131a] px-3.5 py-2 text-xs font-semibold text-[#F5F6F8] transition hover:bg-[#181a24] disabled:opacity-40 cursor-pointer active:scale-95"
          >
            <Plus className="h-3.5 w-3.5" />
            <span>Thêm</span>
          </button>
        </div>
      )}
    </div>
  );
}
