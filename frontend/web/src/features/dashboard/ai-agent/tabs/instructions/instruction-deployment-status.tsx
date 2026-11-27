"use client";

import { ArrowRight, CheckCircle2, Circle, CircleAlert, MessageSquare, Radio, Save } from "lucide-react";
import type { PromptReleaseEvidence, PromptVersion } from "@/services/fin-ai-test-lab.service";

interface Props {
  selected: PromptVersion | null;
  live: PromptVersion | null;
  dirty: boolean;
  evidence: PromptReleaseEvidence | null;
  evidenceLoading: boolean;
  onSave: () => void;
  onTest: () => void;
  onCompare: () => void;
}

function businessMessage(message: string): string | null {
  const value = message.toLowerCase();
  // Ignore platform/benchmark/snapshot-only notices so CS owners aren't alarmed by non-blocking rules.
  if (
    value.includes("owner-approved") ||
    value.includes("baseline") ||
    value.includes("case set changed") ||
    value.includes("changed after the latest evaluation") ||
    value.includes("recall") ||
    value.includes("mrr") ||
    value.includes("ndcg") ||
    value.includes("snapshot") ||
    value.includes("embedding") ||
    value.includes("model")
  ) {
    return null;
  }
  if (value.includes("critical") || value.includes("absolute golden suite")) {
    return "Some priority customer questions still need review.";
  }
  if (value.includes("quality pass rate") || value.includes("regression")) {
    return "Some saved customer questions did not match the expected reply.";
  }
  return message;
}

export function InstructionDeploymentStatus({
  selected,
  live,
  dirty,
  evidence,
  evidenceLoading,
  onSave,
  onTest,
  onCompare,
}: Props) {
  const editingDraft = !selected || selected.status === "DRAFT";
  const hasTestRun = Boolean(evidence && evidence.last_run_total > 0);
  const allQuestionsPassed = Boolean(
    evidence &&
      (evidence.ready ||
        (evidence.last_run_total > 0 && evidence.last_run_passed >= evidence.last_run_total)),
  );
  const hasFailedQuestions = Boolean(
    evidence && evidence.last_run_total > 0 && evidence.last_run_passed < evidence.last_run_total,
  );
  const summaryNotes = evidence && hasFailedQuestions
    ? [
        ...new Set(
          evidence.violations
            .map(businessMessage)
            .filter((item): item is string => Boolean(item)),
        ),
      ]
    : [];

  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-4 sm:p-5">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-2.5 text-xs">
          <span className="inline-flex items-center gap-2 rounded-full border border-emerald-500/20 bg-emerald-500/10 px-3 py-1.5 text-emerald-300 font-medium">
            <Radio className="h-3.5 w-3.5" />
            Live for customers · {live ? `v${live.version}` : "None yet"}
          </span>
          {editingDraft && (
            <span className="inline-flex items-center gap-2 rounded-full border border-amber-500/20 bg-amber-500/10 px-3 py-1.5 text-amber-200 font-medium">
              <Save className="h-3.5 w-3.5" />
              Editing {selected ? `draft v${selected.version}` : "new draft"}
            </span>
          )}
          {dirty && (
            <span className="inline-flex items-center gap-1.5 text-amber-300 font-medium">
              <CircleAlert className="h-3.5 w-3.5" />
              Unsaved changes
            </span>
          )}
        </div>

        <div className="flex flex-wrap gap-2">
          {live && selected?.id !== live.id && (
            <button
              type="button"
              onClick={onCompare}
              className="rounded-lg border border-white/[0.08] bg-[#161922] px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer"
            >
              Compare with live
            </button>
          )}
          {editingDraft && dirty && (
            <button
              type="button"
              onClick={onSave}
              className="rounded-lg bg-[#F5F6F8] px-3.5 py-1.5 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
            >
              Save draft
            </button>
          )}
          {selected?.status === "DRAFT" && !dirty && (
            <button
              type="button"
              onClick={onTest}
              className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#161922] px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer"
            >
              <MessageSquare className="h-3.5 w-3.5 text-[#8B93A1]" />
              Test replies
            </button>
          )}
        </div>
      </div>

      {selected?.status === "DRAFT" && !dirty && (
        <div
          className={`mt-4 flex flex-col gap-3 border-t border-white/[0.06] pt-4 sm:flex-row sm:items-start sm:justify-between ${
            allQuestionsPassed ? "text-emerald-300" : "text-[#B5BBC5]"
          }`}
        >
          <div className="flex min-w-0 gap-2.5">
            {allQuestionsPassed ? (
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
            ) : (
              <MessageSquare className="mt-0.5 h-4 w-4 shrink-0 text-[#8B93A1]" />
            )}
            <div>
              <p className="text-xs font-medium text-[#F5F6F8]">
                {evidenceLoading
                  ? "Checking your latest reply test…"
                  : allQuestionsPassed
                  ? `Test replies passed (${evidence?.last_run_passed ?? 0}/${evidence?.last_run_total ?? 0})`
                  : hasFailedQuestions
                  ? `Some test replies need review (${evidence?.last_run_passed ?? 0}/${evidence?.last_run_total ?? 0} passed)`
                  : hasTestRun
                  ? "Optional reply check available"
                  : "Testing is optional for small updates"}
              </p>
              <p className="mt-1 max-w-2xl text-[11px] leading-4 text-[#8B93A1]">
                {allQuestionsPassed
                  ? "Your saved customer questions passed. You can publish this draft whenever you're ready."
                  : hasFailedQuestions
                  ? "You can still publish anytime, or review the failed sample replies below first."
                  : "Publish right away for wording tweaks, or try sample customer questions if you changed policies or handoff rules."}
              </p>
            </div>
          </div>
          {!allQuestionsPassed && (
            <button
              type="button"
              onClick={onTest}
              className="inline-flex shrink-0 items-center gap-1 text-xs font-medium text-[#E2E8F0] hover:text-white cursor-pointer"
            >
              Review test replies
              <ArrowRight className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      )}

      {selected?.status === "DRAFT" && !dirty && hasFailedQuestions && summaryNotes.length > 0 && (
        <div className="mt-3.5 rounded-lg border border-amber-500/20 bg-amber-500/[0.05] p-3.5">
          <div className="flex items-center gap-2 text-xs font-medium text-amber-200">
            <CircleAlert className="h-3.5 w-3.5 shrink-0" />
            Summary from your latest test
          </div>
          <ul className="mt-2 space-y-1.5 text-xs leading-5 text-[#C8CDD5]">
            {summaryNotes.map((violation) => (
              <li key={violation} className="flex items-start gap-2">
                <Circle className="mt-2 h-1.5 w-1.5 shrink-0 fill-amber-300 text-amber-300" />
                <span>{violation}</span>
              </li>
            ))}
          </ul>
          <button
            type="button"
            onClick={onTest}
            className="mt-3 inline-flex items-center gap-1.5 text-xs font-medium text-amber-200 hover:text-amber-100 cursor-pointer"
          >
            Open test results
            <ArrowRight className="h-3.5 w-3.5" />
          </button>
        </div>
      )}
    </section>
  );
}
