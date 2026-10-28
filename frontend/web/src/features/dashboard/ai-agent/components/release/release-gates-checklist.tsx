"use client";

import React from "react";
import { Button, Skeleton } from "antd";
import { ArrowRightOutlined, CheckCircleOutlined, ReloadOutlined, WarningOutlined } from "@ant-design/icons";

import type { AgentTab } from "../../types";
import type { FinAiReleasePreflight } from "@/services/fin-ai-release.service";

interface ReleaseGatesChecklistProps {
  preflight: FinAiReleasePreflight | null;
  loading: boolean;
  onRetry: () => void;
  onOpenGate: (tab: AgentTab) => void;
}

export function ReleaseGatesChecklist({ preflight, loading, onRetry, onOpenGate }: ReleaseGatesChecklistProps) {
  return (
    <section className="rounded-lg border border-[#242A35] bg-[#141820] p-6 space-y-4">
      <div className="flex flex-col gap-3 border-b border-[#242A35] pb-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-base font-semibold text-[#F5F6F8]">Pre-flight release gates</h2>
          <p className="text-xs text-[#B5BBC5]">Live mode unlocks only when every required check passes.</p>
        </div>
        <Button type="text" icon={<ReloadOutlined />} loading={loading} onClick={onRetry} className="text-[#B5BBC5]! self-start sm:self-auto">
          Check again
        </Button>
      </div>

      {loading && !preflight ? (
        <Skeleton active paragraph={{ rows: 2 }} title={false} />
      ) : preflight ? (
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          {preflight.gates.map((gate) => (
            <button
              key={gate.code}
              type="button"
              onClick={() => onOpenGate(gate.actionTab)}
              className={`group min-h-28 rounded-lg border p-3 text-left transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer ${
                gate.passed
                  ? "border-[#242A35] bg-[#141820] hover:bg-[#191E28] hover:border-[#343D4C]"
                  : "border-amber-500/30 bg-amber-500/8 hover:bg-amber-500/12 hover:border-amber-500/50"
              }`}
            >
              <div className="flex items-start justify-between gap-2">
                {gate.passed ? <CheckCircleOutlined className="mt-0.5 text-base text-[#2CC9A1]" /> : <WarningOutlined className="mt-0.5 text-base text-[#F59E0B]" />}
                <ArrowRightOutlined className="text-[11px] text-[#8B93A1]" />
              </div>
              <div className={`mt-3 text-xs font-semibold ${gate.passed ? "text-[#F5F6F8]" : "text-[#F7C66B]"}`}>{gate.title}</div>
              <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">{gate.detail}</p>
            </button>
          ))}
        </div>
      ) : (
        <div className="rounded-lg border border-red-500/25 bg-red-500/10 p-4 text-xs text-red-200">
          Readiness could not be loaded. Release remains blocked until the checks can be verified.
        </div>
      )}
    </section>
  );
}
