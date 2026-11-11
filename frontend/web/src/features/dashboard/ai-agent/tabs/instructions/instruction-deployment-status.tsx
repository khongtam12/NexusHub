"use client";

import { ArrowRight, Check, CheckCircle2, Circle, CircleAlert, Radio, Save } from "lucide-react";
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

function businessMessage(message: string) {
  const value = message.toLowerCase();
  if (value.includes("owner-approved") || value.includes("baseline is required")) return "An Owner must approve a successful test as the current quality standard.";
  if (value.includes("critical")) return "Every Must-pass customer scenario must pass.";
  if (value.includes("quality pass rate")) return "More Standard questions must pass to reach the answer-quality target.";
  if (value.includes("case set changed")) return "The saved-question set changed. Test the current set and approve its new quality standard.";
  if (value.includes("changed after the latest evaluation")) return "Guidance or supporting content changed after the test. Test this exact draft again.";
  if (value.includes("recall")) return "The AI found fewer expected sources than the approved quality standard.";
  if (value.includes("mrr")) return "Expected sources appeared later in search results than the approved quality standard.";
  if (value.includes("ndcg")) return "Expected sources were ranked lower than the approved quality standard.";
  if (value.includes("quality pass rate regressed")) return "Answer quality dropped below the approved quality standard.";
  if (value.includes("absolute golden suite")) return "At least one required saved-question check failed.";
  if (value.includes("regression")) return "The latest result is below the approved quality standard.";
  return message;
}

function Step({ number, title, detail, complete, active }: {
  number: number;
  title: string;
  detail: string;
  complete: boolean;
  active: boolean;
}) {
  return (
    <div className={`min-w-0 rounded-lg border px-3 py-3 ${complete ? "border-emerald-500/25 bg-emerald-500/[0.06]" : active ? "border-amber-500/30 bg-amber-500/[0.06]" : "border-[#2A3140] bg-[#0D1118]"}`}>
      <div className="flex items-start gap-2.5">
        <span className={`mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full text-[10px] font-bold ${complete ? "bg-emerald-500/15 text-emerald-300" : active ? "bg-amber-500/15 text-amber-300" : "bg-[#242A35] text-[#8B93A1]"}`}>
          {complete ? <Check className="h-3 w-3" /> : number}
        </span>
        <div className="min-w-0">
          <p className={`text-xs font-semibold ${complete ? "text-emerald-300" : active ? "text-amber-200" : "text-[#B5BBC5]"}`}>{title}</p>
          <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">{detail}</p>
        </div>
      </div>
    </div>
  );
}

export function InstructionDeploymentStatus({ selected, live, dirty, evidence, evidenceLoading, onSave, onTest, onCompare }: Props) {
  const editingDraft = !selected || selected.status === "DRAFT";
  const draftSaved = Boolean(selected?.status === "DRAFT" && !dirty);
  const hasExactTest = Boolean(evidence?.latest_run_id);
  const ready = Boolean(evidence?.ready);
  const testDetail = evidenceLoading
    ? "Checking the latest saved-question result…"
    : !hasExactTest
      ? "Open Saved test questions and run all Ready questions with this draft selected."
      : ready
        ? `${evidence?.last_run_passed ?? 0}/${evidence?.last_run_total ?? 0} questions passed all release checks.`
        : `${evidence?.last_run_passed ?? 0}/${evidence?.last_run_total ?? 0} questions passed, but additional release checks need attention.`;

  return (
    <section className="rounded-xl border border-[#2A3140] bg-[#11151D] p-4">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-3 text-xs">
          <span className="inline-flex items-center gap-2 rounded-lg border border-emerald-500/25 bg-emerald-500/8 px-3 py-2 text-emerald-300"><Radio className="h-3.5 w-3.5" />Customers using {live ? `v${live.version}` : "no published version"}</span>
          {editingDraft && <span className="inline-flex items-center gap-2 rounded-lg border border-amber-500/25 bg-amber-500/8 px-3 py-2 text-amber-300"><Save className="h-3.5 w-3.5" />Editing {selected ? `draft v${selected.version}` : "a new draft"}</span>}
          {dirty && <span className="inline-flex items-center gap-1.5 text-amber-300"><CircleAlert className="h-3.5 w-3.5" />Unsaved changes</span>}
        </div>
        <div className="flex flex-wrap gap-2">
          {live && selected?.id !== live.id && <button type="button" onClick={onCompare} className="rounded-lg border border-[#343D4C] px-3 py-2 text-xs font-semibold text-[#DCE6F2] hover:bg-[#191E28]">Compare with live</button>}
          {editingDraft && dirty && <button type="button" onClick={onSave} className="rounded-lg bg-[#DCE6F2] px-3 py-2 text-xs font-semibold text-[#0B0D12] hover:bg-white">Save this draft</button>}
          {selected?.status === "DRAFT" && !dirty && !ready && <button type="button" onClick={onTest} className="inline-flex items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-3 py-2 text-xs font-semibold text-[#0B0D12] hover:bg-white">{hasExactTest ? "Review test blockers" : "Test saved questions"}<ArrowRight className="h-3.5 w-3.5" /></button>}
        </div>
      </div>

      {editingDraft && (
        <div className="mt-4 grid gap-2 border-t border-[#242A35] pt-4 md:grid-cols-3">
          <Step number={1} title="Save the draft" detail={draftSaved ? `Draft v${selected?.version} is saved.` : "Save your instruction changes before testing."} complete={draftSaved} active={!draftSaved} />
          <Step number={2} title="Test saved questions" detail={testDetail} complete={hasExactTest} active={draftSaved && !hasExactTest} />
          <Step number={3} title="Publish for customers" detail={ready ? "All checks passed. This draft can be published." : "Available after the test and quality-standard checks pass."} complete={ready} active={hasExactTest && !ready} />
        </div>
      )}

      {selected?.status === "DRAFT" && !dirty && evidence && !evidence.ready && evidence.violations.length > 0 && (
        <div className="mt-3 rounded-lg border border-amber-500/25 bg-amber-500/[0.06] p-3">
          <div className="flex items-center gap-2 text-xs font-semibold text-amber-200"><CircleAlert className="h-4 w-4" />Why publishing is still blocked</div>
          <ul className="mt-2 space-y-1.5 text-xs leading-5 text-[#C8CDD5]">
            {[...new Set(evidence.violations.map(businessMessage))].map((violation) => <li key={violation} className="flex gap-2"><Circle className="mt-1.5 h-2 w-2 shrink-0 fill-amber-400 text-amber-400" /><span>{violation}</span></li>)}
          </ul>
          <button type="button" onClick={onTest} className="mt-3 inline-flex items-center gap-1.5 text-xs font-semibold text-amber-200 hover:text-amber-100">Open Saved test questions to fix this<ArrowRight className="h-3.5 w-3.5" /></button>
        </div>
      )}

      {ready && <div className="mt-3 flex items-center gap-2 border-t border-[#242A35] pt-3 text-xs font-semibold text-emerald-300"><CheckCircle2 className="h-4 w-4" />Tested and ready to publish</div>}
    </section>
  );
}
