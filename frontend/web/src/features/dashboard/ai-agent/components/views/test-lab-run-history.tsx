"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { Plus } from "lucide-react";
import type { TestLabRunRecord } from "@/services/fin-ai-test-lab.service";
import { TestLabCopyButton } from "./test-lab-copy-button";

export function TestLabRunHistory({
  runs,
  activeRun,
  loading,
  running,
  onNewChat,
  onSelectRun,
}: {
  runs: TestLabRunRecord[];
  activeRun: TestLabRunRecord | null;
  loading: boolean;
  running: boolean;
  onNewChat: () => void;
  onSelectRun: (run: TestLabRunRecord) => void;
}) {
  const timezone = useWorkspaceTimezone();
  return (
    <aside className="no-scrollbar overflow-y-auto border-r border-[#242A35] bg-[#0B0D12]">
      <div className="sticky top-0 z-20 flex items-center justify-between border-b border-[#242A35] bg-[#0B0D12] px-3 py-3 text-xs font-medium text-[#8B93A1]">
        <div className="flex items-center gap-1.5">
          <span>Run History</span>
          <span className="font-mono text-[11px] text-[#697386]">({runs.length})</span>
        </div>
        <button
          type="button"
          disabled={running}
          onClick={onNewChat}
          className={`flex items-center gap-1 rounded-md px-2 py-1 text-[11px] font-medium transition-colors duration-150 cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 ${
            activeRun === null
              ? "border border-[#343D4C] bg-[#191E28] text-[#F5F6F8]"
              : "border border-transparent text-[#8B93A1] hover:border-[#343D4C] hover:bg-[#191E28] hover:text-[#F5F6F8]"
          }`}
          title="Open new empty conversation"
        >
          <Plus className="h-3 w-3" />
          <span>New Chat</span>
        </button>
      </div>

      <div className="p-3">
        {loading ? (
          <p className="text-xs text-[#8B93A1]">Loading…</p>
        ) : runs.length === 0 ? (
          <p className="text-xs leading-relaxed text-[#8B93A1]">
            No test runs yet. Enter a customer query below to test AI before enabling for live users.
          </p>
        ) : (
          <div className="space-y-1.5">
            {runs.map((item) => (
              <div
                key={item.id}
                className={`group relative rounded-lg border transition-colors duration-150 ease-out ${
                  activeRun?.id === item.id
                    ? "border-[#DCE6F2]/40 bg-[#191E28] text-[#F5F6F8] ring-1 ring-[#DCE6F2]/30 font-medium"
                    : "border-transparent text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
                }`}
              >
                <button
                  type="button"
                  disabled={running}
                  onClick={() => onSelectRun(item)}
                  className="w-full cursor-pointer p-2.5 pr-10 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] disabled:cursor-not-allowed disabled:opacity-60"
                >
                  <div className="flex justify-between gap-2">
                    <span className="line-clamp-2 text-xs font-medium">{item.request.question}</span>
                    <span
                      className={`mt-1 h-2 w-2 shrink-0 rounded-full ${
                        item.result.outcome === "ANSWER"
                          ? "bg-emerald-400"
                          : item.result.outcome === "HANDOFF"
                            ? "bg-amber-400"
                            : "bg-rose-400"
                      }`}
                    />
                  </div>
                  <div className="mt-2 text-[11px] text-[#8B93A1]">
                    {formatWorkspaceTimestamp(item.created_at, timezone, "vi-VN")}
                  </div>
                </button>
                <TestLabCopyButton
                  text={item.request.question}
                  className="absolute bottom-2 right-2"
                  label="Copy question"
                />
              </div>
            ))}
          </div>
        )}
      </div>
    </aside>
  );
}

