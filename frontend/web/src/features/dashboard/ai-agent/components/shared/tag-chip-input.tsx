"use client";

import React, { useRef, useState } from "react";
import { Tag, X } from "lucide-react";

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
  label = "Trigger Keywords & Phrases",
  subLabel,
  hint = "Case-insensitive matching • Paste comma or newline list",
  placeholder = "Type keyword and hit Enter or paste list (,)...",
  emptyText = "No keywords added yet.",
}: TagChipInputProps) {
  const [inputVal, setInputVal] = useState("");
  const inputRef = useRef<HTMLInputElement>(null);

  const processIncomingText = (text: string) => {
    const parts = text
      .split(/[\n,;]+/)
      .map((s) => s.trim())
      .filter(Boolean);
    if (parts.length === 0) return;
    parts.forEach((p) => onAddTag(p));
    setInputVal("");
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === "Enter" || e.key === ",") {
      e.preventDefault();
      processIncomingText(inputVal);
    } else if (e.key === "Backspace" && !inputVal && tags.length > 0) {
      onRemoveTag(tags.length - 1);
    }
  };

  const handlePaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const pasteData = e.clipboardData.getData("text");
    if (
      pasteData.includes(",") ||
      pasteData.includes("\n") ||
      pasteData.includes(";")
    ) {
      e.preventDefault();
      processIncomingText(pasteData);
    }
  };

  const handleContainerClick = () => {
    if (editable && inputRef.current) {
      inputRef.current.focus();
    }
  };

  return (
    <div className="space-y-2">
      {!hideHeader && (
        <div className="space-y-0.5">
          <div className="flex flex-wrap items-center gap-1.5 text-xs font-medium text-[#F5F6F8]">
            <Tag className="h-3.5 w-3.5 text-[#8B93A1] shrink-0" />
            <span>{label}</span>
            <span className="text-[#8B93A1] text-[11px] font-normal">
              {subLabel ??
                `(${tags.length} ${tags.length === 1 ? "phrase" : "phrases"})`}
            </span>
          </div>

          {hint && (
            <p className="text-[11px] leading-relaxed text-[#8B93A1]">{hint}</p>
          )}
        </div>
      )}

      {/* Unified Inline Container: Chips and Input inside the same single border box */}
      <div
        onClick={handleContainerClick}
        className={`min-h-10 flex flex-wrap items-center gap-1.5 p-2 rounded-lg border bg-[#0B0D12] transition-colors duration-150 ease-out cursor-text ${
          editable
            ? "border-white/[0.08] hover:border-white/[0.16] focus-within:border-[#DCE6F2] focus-within:ring-1 focus-within:ring-[#DCE6F2]"
            : "border-white/[0.06] opacity-80"
        }`}
      >
        {tags.map((tag, pIdx) => (
          <span
            key={pIdx}
            className="inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-[#242A35] bg-[#191E28] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] transition-colors"
          >
            <span>{tag}</span>
            {editable && (
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  onRemoveTag(pIdx);
                }}
                className="hover:text-rose-400 text-[#8B93A1] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-rose-400 rounded shrink-0"
                title="Remove keyword"
              >
                <X className="h-3 w-3" />
              </button>
            )}
          </span>
        ))}

        {editable ? (
          <input
            ref={inputRef}
            type="text"
            value={inputVal}
            onChange={(e) => setInputVal(e.target.value)}
            onKeyDown={handleKeyDown}
            onPaste={handlePaste}
            onBlur={() => {
              if (inputVal.trim()) {
                processIncomingText(inputVal);
              }
            }}
            placeholder={tags.length === 0 ? placeholder : "Add phrase..."}
            className="flex-1 min-w-[140px] bg-transparent text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none py-1 px-1"
          />
        ) : tags.length === 0 ? (
          <span className="text-xs text-[#8B93A1] italic py-1 px-1">
            {emptyText}
          </span>
        ) : null}
      </div>
    </div>
  );
}
