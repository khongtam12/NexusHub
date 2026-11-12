"use client";

import { ArrowRight, CheckCircle2, Circle, CircleAlert, FlaskConical, Radio, Save } from "lucide-react";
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
  if (value.includes("owner-approved") || value.includes("baseline is required")) return "The latest test has not been approved as the current quality standard.";
  if (value.includes("critical")) return "A Must-pass customer scenario needs attention.";
  if (value.includes("quality pass rate")) return "Some saved questions did not reach the answer-quality target.";
  if (value.includes("case set changed")) return "The saved-question set changed after the last quality standard was approved.";
  if (value.includes("changed after the latest evaluation")) return "Guidance or supporting content changed after the latest test.";
  if (value.includes("recall")) return "The AI found fewer expected sources than in the approved quality standard.";
  if (value.includes("mrr")) return "Expected sources appeared later in search results than before.";
  if (value.includes("ndcg")) return "Expected sources were ranked lower than before.";
  if (value.includes("quality pass rate regressed")) return "Answer quality dropped below the approved quality standard.";
  if (value.includes("absolute golden suite")) return "At least one required saved-question check failed.";
  if (value.includes("regression")) return "The latest result is below the approved quality standard.";
  return message;
}

export function InstructionDeploymentStatus({ selected, live, dirty, evidence, evidenceLoading, onSave, onTest, onCompare }: Props) {
  const editingDraft = !selected || selected.status === "DRAFT";
  const hasExactTest = Boolean(evidence?.latest_run_id);
  const ready = Boolean(evidence?.ready);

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
          {selected?.status === "DRAFT" && !dirty && <button type="button" onClick={onTest} className="inline-flex items-center gap-1.5 rounded-lg border border-[#343D4C] px-3 py-2 text-xs font-semibold text-[#DCE6F2] hover:bg-[#191E28]"><FlaskConical className="h-3.5 w-3.5" />Test in Sandbox</button>}
        </div>
      </div>

      {selected?.status === "DRAFT" && !dirty && (
        <div className={`mt-4 flex flex-col gap-3 border-t border-[#242A35] pt-4 sm:flex-row sm:items-start sm:justify-between ${ready ? "text-emerald-300" : "text-[#B5BBC5]"}`}>
          <div className="flex min-w-0 gap-2.5">
            {ready ? <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" /> : <FlaskConical className="mt-0.5 h-4 w-4 shrink-0 text-[#8B93A1]" />}
            <div>
              <p className="text-xs font-semibold">{evidenceLoading ? "Checking the latest Sandbox result..." : ready ? `Sandbox check passed (${evidence?.last_run_passed ?? 0}/${evidence?.last_run_total ?? 0})` : hasExactTest ? "Sandbox results need review" : "Testing is recommended, not required"}</p>
              <p className="mt-1 max-w-2xl text-[11px] leading-4 text-[#8B93A1]">{ready ? "This exact draft passed the saved customer questions. You can publish it for new replies." : hasExactTest ? "You can still publish this guidance. Review the Sandbox findings first if the change affects important customer conversations." : "Publish now for a small wording change, or test first when changing answer behavior, handoff guidance, or business procedures."}</p>
            </div>
          </div>
          {!ready && <button type="button" onClick={onTest} className="inline-flex shrink-0 items-center gap-1 text-xs font-semibold text-[#DCE6F2] hover:text-white">Review in Sandbox<ArrowRight className="h-3.5 w-3.5" /></button>}
        </div>
      )}

      {selected?.status === "DRAFT" && !dirty && evidence && !evidence.ready && evidence.violations.length > 0 && (
        <div className="mt-3 rounded-lg border border-amber-500/25 bg-amber-500/[0.06] p-3">
          <div className="flex items-center gap-2 text-xs font-semibold text-amber-200"><CircleAlert className="h-4 w-4" />What the latest Sandbox check found</div>
          <ul className="mt-2 space-y-1.5 text-xs leading-5 text-[#C8CDD5]">
            {[...new Set(evidence.violations.map(businessMessage))].map((violation) => <li key={violation} className="flex gap-2"><Circle className="mt-1.5 h-2 w-2 shrink-0 fill-amber-400 text-amber-400" /><span>{violation}</span></li>)}
          </ul>
          <button type="button" onClick={onTest} className="mt-3 inline-flex items-center gap-1.5 text-xs font-semibold text-amber-200 hover:text-amber-100">Review the test result<ArrowRight className="h-3.5 w-3.5" /></button>
        </div>
      )}

    </section>
  );
}
