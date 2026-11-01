"use client";

import React, { useState } from "react";
import { Plus, Tag, X } from "lucide-react";

interface TagChipInputProps {
  tags: string[];
  editable: boolean;
  onAddTag: (tag: string) => void;
  onRemoveTag: (index: number) => void;
  hideHeader?: boolean;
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
  hideHeader = false,
  label = "Cụm từ khóa kích hoạt",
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
    <div className="space-y-2">
      {!hideHeader && (
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-1.5 text-xs font-semibold text-[#F5F6F8]">
            <Tag className="h-3.5 w-3.5 text-[#B5BBC5] shrink-0" />
            <span>{label}</span>
            <span className="text-[#8B93A1] text-[11px] font-normal">
              {subLabel ?? `(${tags.length} cụm từ)`}
            </span>
          </div>

          {hint && <span className="text-[11px] text-[#8B93A1]">{hint}</span>}
        </div>
      )}

      {/* Tags Chips Display */}
      <div className="flex flex-wrap gap-1.5 min-h-9 p-2.5 rounded-lg border border-[#242A35] bg-[#0B0D12]">
        {tags.length === 0 ? (
          <span className="text-xs text-[#8B93A1] italic py-0.5">{emptyText}</span>
        ) : (
          tags.map((tag, pIdx) => (
            <span
              key={pIdx}
              className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-[#242A35] bg-[#191E28] px-2.5 py-1 text-xs font-medium text-[#F5F6F8]"
            >
              <span>{tag}</span>
              {editable && (
                <button
                  type="button"
                  onClick={() => onRemoveTag(pIdx)}
                  className="hover:text-rose-400 text-[#8B93A1] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-rose-400 rounded shrink-0"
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
        <div className="flex items-center gap-2">
          <input
            type="text"
            value={inputVal}
            onChange={(e) => setInputVal(e.target.value)}
            onKeyDown={handleKeyDown}
            placeholder={placeholder}
            className="h-9 flex-1 min-w-0 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          />
          <button
            type="button"
            onClick={handleAddClick}
            disabled={!inputVal.trim()}
            className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          >
            <Plus className="h-3.5 w-3.5 shrink-0" />
            <span>Thêm</span>
          </button>
        </div>
      )}
    </div>
  );
}
