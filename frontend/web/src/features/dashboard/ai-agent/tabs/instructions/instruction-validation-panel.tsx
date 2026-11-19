"use client";

import { AlertTriangle, CheckCircle2, Loader2, ShieldAlert } from "lucide-react";
import type { PromptValidation } from "@/services/fin-ai-test-lab.service";

interface Props {
  validation: PromptValidation | null;
  loading: boolean;
}

export function InstructionValidationPanel({ validation, loading }: Props) {
  if (loading) {
    return (
      <div className="flex items-center gap-2 rounded-xl border border-white/[0.07] bg-[#12151C] px-4 py-3 text-xs text-[#8B93A1]">
        <Loader2 className="h-4 w-4 animate-spin" /> Checking instructions…
      </div>
    );
  }
  if (!validation) return null;
  const nearLimit = validation.utilization_percent >= 80;
  return (
    <section
      className={`rounded-xl border px-4 py-3.5 ${
        validation.valid
          ? "border-white/[0.07] bg-[#12151C]"
          : "border-rose-500/30 bg-rose-500/[0.05]"
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          {validation.valid ? (
            <CheckCircle2 className="h-4 w-4 text-emerald-400 shrink-0" />
          ) : (
            <ShieldAlert className="h-4 w-4 text-rose-400 shrink-0" />
          )}
          <div>
            <p className="text-xs sm:text-sm font-medium text-[#F5F6F8]">
              {validation.valid ? "Ready to publish" : "Please review before publishing"}
            </p>
            <p className="mt-0.5 text-xs text-[#8B93A1]">
              Instructions fit comfortably. Company safety and privacy policies stay active automatically.
            </p>
          </div>
        </div>
        <span
          className={`text-xs font-medium tabular-nums ${
            validation.will_truncate
              ? "text-rose-300"
              : nearLimit
              ? "text-amber-300"
              : "text-[#8B93A1]"
          }`}
        >
          {Math.round(validation.utilization_percent)}% of length limit
        </span>
      </div>

      <div className="mt-3 h-1 overflow-hidden rounded-full bg-white/[0.06]">
        <div
          className={`h-full rounded-full transition-all duration-300 ${
            validation.will_truncate
              ? "bg-rose-400"
              : nearLimit
              ? "bg-amber-400"
              : "bg-[#DCE6F2]/75"
          }`}
          style={{ width: `${Math.min(100, validation.utilization_percent)}%` }}
        />
      </div>

      {validation.issues.length > 0 && (
        <ul className="mt-3 space-y-2">
          {validation.issues.map((issue) => (
            <li key={issue.code} className="flex gap-2 text-xs">
              <AlertTriangle
                className={`mt-0.5 h-3.5 w-3.5 shrink-0 ${
                  issue.level === "ERROR" ? "text-rose-400" : "text-amber-300"
                }`}
              />
              <span className="text-[#B5BBC5]">
                {issue.message}
                {issue.suggestion ? ` ${issue.suggestion}` : ""}
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
