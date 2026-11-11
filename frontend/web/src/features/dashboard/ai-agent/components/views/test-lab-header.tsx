"use client";

import { FlaskConical } from "lucide-react";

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
      ? "border border-[#343D4C] bg-[#191E28] font-semibold text-[#F5F6F8]"
      : "text-[#8B93A1] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
  }`;

  return (
    <header className="flex shrink-0 flex-col gap-3 border-b border-[#242A35] bg-[#0B0D12] px-5 py-3.5 lg:flex-row lg:items-center lg:justify-between">
      <div>
        <div className="flex items-center gap-2">
          <FlaskConical className="h-4 w-4 text-[#DCE6F2]" />
          <h1 className="text-base font-bold text-[#F5F6F8]">AI Test Lab</h1>
          <span className="rounded-md border border-[#242A35] bg-[#141820] px-2 py-0.5 text-[10px] text-[#DCE6F2]">
            Safe preview
          </span>
        </div>
        <p className="mt-0.5 text-xs text-[#8B93A1]">
          Ask questions and check the AI answer safely before customers can see it.
        </p>
      </div>

      <div className="flex items-center gap-2">
        <div className="flex rounded-lg border border-[#242A35] bg-[#141820] p-1">
          <button type="button" onClick={() => onSectionChange("sandbox")} className={tabClass(section === "sandbox")}>
            Try a question
          </button>
          <button type="button" onClick={() => onSectionChange("golden")} className={tabClass(section === "golden")}>
            Saved test questions {testQuestionCount == null ? "" : `(${testQuestionCount})`}
          </button>
        </div>
        <button
          type="button"
          onClick={onRefresh}
          className="rounded px-2 py-1 text-xs font-semibold text-[#DCE6F2] transition-colors hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
        >
          Refresh
        </button>
      </div>
    </header>
  );
}
