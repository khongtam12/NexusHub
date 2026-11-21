"use client";

import { Alert, Input } from "antd";
import { RotateCcw, Search } from "lucide-react";
import type { SearchMode } from "../ai-ops-utils";

interface TraceLookupPanelProps {
  searchMode: SearchMode;
  searchInput: string;
  isFilteredSearch: boolean;
  searching: boolean;
  lookupError: string | null;
  onModeChange: (mode: SearchMode) => void;
  onInputChange: (value: string) => void;
  onSearch: () => void;
  onReset: () => void;
}

export function TraceLookupPanel({
  searchMode,
  searchInput,
  isFilteredSearch,
  searching,
  lookupError,
  onModeChange,
  onInputChange,
  onSearch,
  onReset,
}: TraceLookupPanelProps) {
  return (
    <section className="flex flex-col rounded-xl border border-white/[0.08] bg-[#111318] lg:col-span-7">
      <div className="border-b border-white/[0.06] px-5 py-3.5">
        <h2 className="text-sm font-semibold text-[#F5F6F8]">Tra cứu vết xử lý (Trace)</h2>
      </div>

      <div className="flex flex-col gap-3.5 p-5">
        <p className="text-xs text-[#9BA3B2]">
          Tra cứu metadata kỹ thuật theo{" "}
          <span className="font-medium text-[#D1D7E0]">Conversation ID</span>,{" "}
          <span className="font-medium text-[#D1D7E0]">Message ID</span> hoặc trực tiếp bằng{" "}
          <span className="font-medium text-[#D1D7E0]">Trace ID</span>. Nội dung tin nhắn khách hàng
          được ẩn mặc định để bảo vệ quyền riêng tư.
        </p>

        <div className="inline-flex w-fit flex-wrap gap-1 rounded-lg border border-white/[0.08] bg-[#0B0D12] p-1">
          {(
            [
              { id: "conversation", label: "Conversation ID" },
              { id: "message", label: "Message ID" },
              { id: "trace", label: "Trace ID" },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => onModeChange(tab.id)}
              className={`rounded-md px-3 py-1.5 text-xs font-medium transition ${
                searchMode === tab.id
                  ? "bg-[#1C202B] text-[#F5F6F8]"
                  : "text-[#9BA3B2] hover:text-[#D1D7E0]"
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap gap-2">
          <Input
            prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
            placeholder={
              searchMode === "conversation"
                ? "Nhập Conversation ID..."
                : searchMode === "message"
                  ? "Nhập Message ID..."
                  : "Nhập UUID Trace ID..."
            }
            value={searchInput}
            onChange={(e) => onInputChange(e.target.value)}
            onPressEnter={onSearch}
            allowClear
            className="flex-1"
          />
          <button
            type="button"
            onClick={onSearch}
            disabled={searching}
            className="inline-flex h-8 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50"
          >
            <Search className="h-3.5 w-3.5" />
            Tra cứu
          </button>
          {(isFilteredSearch || searchInput) && (
            <button
              type="button"
              onClick={onReset}
              className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05]"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Xem gần đây
            </button>
          )}
        </div>

        {lookupError && <Alert type="warning" showIcon title={lookupError} />}
      </div>
    </section>
  );
}

