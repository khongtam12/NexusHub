"use client";

import React from "react";
import { Button } from "antd";
import {
  CheckCircleOutlined,
  WarningOutlined,
  RightOutlined,
  ArrowRightOutlined,
} from "@ant-design/icons";

interface ReleaseGatesChecklistProps {
  benchmarkPassed: number;
  benchmarkTotal: number;
  benchmarkPending: number;
  onOpenTestLab: () => void;
}

export function ReleaseGatesChecklist({
  benchmarkPassed,
  benchmarkTotal,
  benchmarkPending,
  onOpenTestLab,
}: ReleaseGatesChecklistProps) {
  return (
    <section className="rounded-lg border border-[#242A35] bg-[#141820] p-6 space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pb-3 border-b border-[#242A35]">
        <div>
          <h2 className="text-base font-semibold text-[#F5F6F8]">Pre-flight release gates</h2>
          <p className="text-xs text-[#B5BBC5]">
            System readiness conditions verified before promoting to live customer traffic.
          </p>
        </div>
        <Button
          type="link"
          icon={<RightOutlined />}
          iconPosition="end"
          onClick={onOpenTestLab}
          className="!text-[#8582EA] hover:!text-[#a2a0f0] font-medium !p-0 self-start sm:self-auto text-xs"
        >
          Review evaluation suite
        </Button>
      </div>

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="flex items-center gap-2.5 rounded-lg border border-[#242A35]/60 bg-[#0B0D12]/50 p-3 text-xs">
          <CheckCircleOutlined className="text-[#2CC9A1] text-base shrink-0" />
          <span className="text-[#F5F6F8] font-medium">Knowledge grounding synced</span>
        </div>

        <div className="flex items-center gap-2.5 rounded-lg border border-[#242A35]/60 bg-[#0B0D12]/50 p-3 text-xs">
          <CheckCircleOutlined className="text-[#2CC9A1] text-base shrink-0" />
          <span className="text-[#F5F6F8] font-medium">System instructions locked</span>
        </div>

        {/* 18 of 24 benchmark tests: Interactive warning gate */}
        <div
          role="button"
          tabIndex={0}
          onClick={onOpenTestLab}
          onKeyDown={(e) => e.key === "Enter" && onOpenTestLab()}
          className="flex items-center justify-between rounded-lg border border-amber-500/30 bg-amber-500/10 p-3 text-xs cursor-pointer hover:bg-amber-500/15 hover:border-amber-500/40 transition-colors duration-150 ease-out select-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA] focus-visible:ring-offset-2 focus-visible:ring-offset-[#141820]"
        >
          <div className="flex items-center gap-2.5">
            <WarningOutlined className="text-[#F59E0B] text-base shrink-0" />
            <div>
              <div className="text-[#F59E0B] font-semibold">
                {benchmarkPassed}/{benchmarkTotal} tests passed
              </div>
              <div className="text-[11px] text-amber-300/80">
                {benchmarkPending} benchmark tests pending
              </div>
            </div>
          </div>
          <ArrowRightOutlined className="text-[#F59E0B] text-xs" />
        </div>

        <div className="flex items-center gap-2.5 rounded-lg border border-[#242A35]/60 bg-[#0B0D12]/50 p-3 text-xs">
          <CheckCircleOutlined className="text-[#2CC9A1] text-base shrink-0" />
          <span className="text-[#F5F6F8] font-medium">Escalation routing configured</span>
        </div>
      </div>
    </section>
  );
}
