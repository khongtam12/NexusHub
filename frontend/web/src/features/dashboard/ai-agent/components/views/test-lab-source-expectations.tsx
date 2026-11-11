"use client";

import { BookOpenCheck, X } from "lucide-react";
import type {
  GoldenExpectedSource,
  GoldenSourceRequirement,
  GoldenSourceVersionMode,
} from "@/services/fin-ai-test-lab.service";

const requirementOptions: Array<{
  value: GoldenSourceRequirement;
  label: string;
  description: string;
}> = [
  {
    value: "MUST_RETRIEVE",
    label: "AI must consider it",
    description: "Passes when the search step finds this source. It does not have to appear in the final answer.",
  },
  {
    value: "MUST_CITE",
    label: "Must appear in the answer",
    description: "Use when the customer must see this source as supporting evidence.",
  },
  {
    value: "OPTIONAL",
    label: "Helpful, but optional",
    description: "This source may help, but its absence never fails the test.",
  },
];

const versionOptions: Array<{
  value: GoldenSourceVersionMode;
  label: string;
  description: string;
}> = [
  {
    value: "LATEST_PUBLISHED",
    label: "Latest published version",
    description: "Keeps the test useful after this knowledge source is updated.",
  },
  {
    value: "EXACT",
    label: "This exact version",
    description: "Use only when this historical version must be reproduced exactly.",
  },
];

function sourceKey(source: GoldenExpectedSource) {
  return source.document_id || source.logical_content_id;
}

export function TestLabSourceExpectations({
  sources,
  sourceTitles,
  saving,
  onChange,
  onClose,
  onSave,
}: {
  sources: GoldenExpectedSource[];
  sourceTitles: Record<string, string>;
  saving: boolean;
  onChange: (sources: GoldenExpectedSource[]) => void;
  onClose: () => void;
  onSave: () => void;
}) {
  const updateSource = (index: number, patch: Partial<GoldenExpectedSource>) => {
    onChange(sources.map((source, sourceIndex) => (
      sourceIndex === index ? { ...source, ...patch } : source
    )));
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true" aria-labelledby="source-expectations-title">
      <div className="flex max-h-[85vh] w-full max-w-2xl flex-col overflow-hidden rounded-xl border border-[#343D4C] bg-[#141820] shadow-2xl">
        <div className="flex items-start justify-between gap-4 border-b border-[#242A35] p-5">
          <div className="flex gap-3">
            <span className="grid h-9 w-9 shrink-0 place-items-center rounded-lg border border-sky-500/25 bg-sky-500/10 text-sky-300">
              <BookOpenCheck className="h-4 w-4" />
            </span>
            <div>
              <h3 id="source-expectations-title" className="text-sm font-semibold text-[#F5F6F8]">Expected knowledge sources</h3>
              <p className="mt-1 max-w-xl text-xs leading-5 text-[#8B93A1]">
                Choose how each source should affect this test. Usually “AI must consider it” is the safest choice.
              </p>
            </div>
          </div>
          <button type="button" onClick={onClose} className="rounded-md p-1 text-[#8B93A1] hover:bg-[#242A35] hover:text-white" aria-label="Close source expectation editor">
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="min-h-0 flex-1 space-y-3 overflow-y-auto p-5">
          {sources.length === 0 ? (
            <div className="rounded-lg border border-dashed border-[#343D4C] p-5 text-center text-xs text-[#8B93A1]">
              This test question does not currently have an expected source.
            </div>
          ) : sources.map((source, index) => {
            const key = sourceKey(source);
            const title = source.title || sourceTitles[key] || `Knowledge source ${index + 1}`;
            const requirement = source.requirement ?? "MUST_CITE";
            const versionMode = source.version_mode ?? "EXACT";
            return (
              <section key={`${key}-${index}`} className="rounded-xl border border-[#2B323E] bg-[#0B0D12]/70 p-4">
                <div>
                  <p className="text-xs font-semibold text-[#E7ECF3]">{title}</p>
                  <p className="mt-1 truncate font-mono text-[9px] text-[#697386]">{key}</p>
                </div>
                <div className="mt-4 grid gap-4 sm:grid-cols-2">
                  <label className="text-[10px] font-medium text-[#AEB6C4]">
                    What must the AI do with this source?
                    <select
                      value={requirement}
                      onChange={(event) => updateSource(index, { requirement: event.target.value as GoldenSourceRequirement })}
                      className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#11151C] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                    >
                      {requirementOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                    </select>
                    <span className="mt-1.5 block font-normal leading-4 text-[#697386]">
                      {requirementOptions.find((option) => option.value === requirement)?.description}
                    </span>
                  </label>
                  <label className="text-[10px] font-medium text-[#AEB6C4]">
                    Which version should count?
                    <select
                      value={versionMode}
                      onChange={(event) => updateSource(index, { version_mode: event.target.value as GoldenSourceVersionMode })}
                      className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#11151C] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                    >
                      {versionOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                    </select>
                    <span className="mt-1.5 block font-normal leading-4 text-[#697386]">
                      {versionOptions.find((option) => option.value === versionMode)?.description}
                    </span>
                  </label>
                </div>
              </section>
            );
          })}
        </div>

        <div className="flex items-center justify-between gap-3 border-t border-[#242A35] p-4">
          <p className="text-[9px] leading-4 text-[#697386]">
            Editing is only available for Draft test questions.
          </p>
          <div className="flex gap-2">
            <button type="button" onClick={onClose} className="h-9 rounded-lg border border-[#343D4C] px-3 text-xs font-medium text-[#B5BBC5] hover:text-white">Cancel</button>
            <button type="button" disabled={saving || sources.length === 0} onClick={onSave} className="h-9 rounded-lg bg-[#DCE6F2] px-3 text-xs font-semibold text-[#0B0D12] disabled:opacity-40">
              Save source expectations
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
