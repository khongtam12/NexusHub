"use client";

import { RefreshCw } from "lucide-react";

export type TestLabSection = "sandbox" | "golden";

export function TestLabHeader({
  section,
  testQuestionCount,
  onSectionChange,
  onRefresh,
}: {
  section: TestLabSection;
  testQuestionCount?: number;
  onSectionChange: (section: TestLabSection) => void;
  onRefresh: () => void;
}) {
  const tabClass = (active: boolean) => `rounded-md px-3 py-1.5 text-xs transition-colors duration-150 ease-out cursor-pointer ${
    active
      ? "border border-white/[0.1] bg-[#1A1E28] font-medium text-[#F5F6F8]"
      : "text-[#8B93A1] hover:bg-white/[0.04] hover:text-[#F5F6F8]"
  }`;

  return (
    <header className="flex shrink-0 flex-col gap-3 border-b border-white/[0.07] bg-[#0B0D12] px-5 py-4 lg:flex-row lg:items-center lg:justify-between">
      <div>
        <div className="flex items-center gap-2">
          <h1 className="text-base font-semibold tracking-tight text-[#F5F6F8]">Test Replies</h1>
          <span className="rounded-full border border-white/[0.08] bg-[#161922] px-2 py-0.5 text-[10px] font-medium text-[#9BA3B2]">
            Internal preview
          </span>
        </div>
        <p className="mt-0.5 text-xs text-[#8B93A1]">
          Preview how Fin answers customer questions before going live. Nothing here is sent to customers.
        </p>
      </div>

      <div className="flex items-center gap-2">
        <div className="flex rounded-lg border border-white/[0.07] bg-[#12151C] p-1">
          <button type="button" onClick={() => onSectionChange("sandbox")} className={tabClass(section === "sandbox")}>
            Try a question
          </button>
          <button type="button" onClick={() => onSectionChange("golden")} className={tabClass(section === "golden")}>
            Saved questions {testQuestionCount == null ? "" : `(${testQuestionCount})`}
          </button>
        </div>
        <button
          type="button"
          onClick={onRefresh}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#12151C] px-2.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:border-white/[0.16] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer"
        >
          <RefreshCw className="h-3.5 w-3.5 text-[#8B93A1]" />
          <span>Refresh</span>
        </button>
      </div>
    </header>
  );
}
