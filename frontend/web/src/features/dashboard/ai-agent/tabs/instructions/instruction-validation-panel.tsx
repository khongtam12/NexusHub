"use client";

import { AlertTriangle, CheckCircle2, Loader2, ShieldAlert } from "lucide-react";
import type { PromptValidation } from "@/services/fin-ai-test-lab.service";

interface Props {
  validation: PromptValidation | null;
  loading: boolean;
}

export function InstructionValidationPanel({ validation, loading }: Props) {
  if (loading) {
    return <div className="flex items-center gap-2 rounded-xl border border-[#242A35] bg-[#141820] px-4 py-3 text-xs text-[#8B93A1]"><Loader2 className="h-4 w-4 animate-spin" /> Checking this guidance…</div>;
  }
  if (!validation) return null;
  const nearLimit = validation.utilization_percent >= 80;
  return (
    <section className={`rounded-xl border p-4 ${validation.valid ? "border-[#242A35] bg-[#141820]" : "border-rose-500/35 bg-rose-500/5"}`}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          {validation.valid ? <CheckCircle2 className="h-4 w-4 text-emerald-400" /> : <ShieldAlert className="h-4 w-4 text-rose-400" />}
          <div>
            <p className="text-sm font-semibold text-[#F5F6F8]">{validation.valid ? "Guidance is ready to publish" : "Fix this guidance before publishing"}</p>
            <p className="mt-0.5 text-xs text-[#8B93A1]">This guidance fits the space available in each customer reply. Platform safety and policies remain active automatically.</p>
          </div>
        </div>
        <span className={`text-xs font-semibold ${nearLimit ? "text-amber-300" : "text-emerald-400"}`}>{validation.utilization_percent}% of response-guidance space used</span>
      </div>
      <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-[#242A35]"><div className={`h-full ${validation.will_truncate ? "bg-rose-500" : nearLimit ? "bg-amber-400" : "bg-emerald-500"}`} style={{ width: `${Math.min(100, validation.utilization_percent)}%` }} /></div>
      {validation.issues.length > 0 && <ul className="mt-3 space-y-2">{validation.issues.map((issue) => <li key={issue.code} className="flex gap-2 text-xs"><AlertTriangle className={`mt-0.5 h-3.5 w-3.5 shrink-0 ${issue.level === "ERROR" ? "text-rose-400" : "text-amber-300"}`} /><span className="text-[#B5BBC5]">{issue.message}{issue.suggestion ? ` ${issue.suggestion}` : ""}</span></li>)}</ul>}
    </section>
  );
}
