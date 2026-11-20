"use client";

import { useState } from "react";
import { CheckCircle2, Play, ShieldAlert, UserRoundCheck } from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type PolicySimulationResult,
} from "@/services/fin-ai-test-lab.service";
import { POLICY_ACTIONS } from "./policy-constants";

interface PolicySimulatorProps {
  versionId: string | null;
  hasUnsavedChanges: boolean;
  onMatchedRule: (code: string | null) => void;
}

interface TestResult {
  customer?: PolicySimulationResult;
  draft?: PolicySimulationResult;
}

function ResultRow({
  label,
  result,
}: {
  label: string;
  result?: PolicySimulationResult;
}) {
  if (!result) return null;
  const safe = !result.matched || result.action === "ALLOW";
  const definition =
    result.action === "ALLOW" ? null : POLICY_ACTIONS[result.action];
  const Icon = safe
    ? CheckCircle2
    : result.action === "FORCE_HANDOFF"
      ? UserRoundCheck
      : ShieldAlert;

  return (
    <div
      className={`rounded-lg border p-3 ${
        safe
          ? "border-emerald-500/20 bg-emerald-500/[0.05]"
          : "border-amber-500/20 bg-amber-500/[0.05]"
      }`}
    >
      <div className="flex items-start gap-2.5">
        <Icon
          className={`mt-0.5 h-4 w-4 shrink-0 ${safe ? "text-emerald-400" : "text-amber-300"}`}
        />
        <div>
          <p className="text-xs font-medium text-[#F5F6F8]">{label}</p>
          <p className="mt-1 text-[11px] leading-4 text-[#B5BBC5]">
            {safe
              ? "No policy matched. Fin can reply normally."
              : definition?.result}
          </p>
          {result.matched_phrase && (
            <p className="mt-1.5 text-[10px] text-[#8B93A1]">
              Matched phrase: “{result.matched_phrase}”
            </p>
          )}
        </div>
      </div>
    </div>
  );
}

export function PolicySimulator({
  versionId,
  hasUnsavedChanges,
  onMatchedRule,
}: PolicySimulatorProps) {
  const [customerMessage, setCustomerMessage] = useState("");
  const [aiDraft, setAiDraft] = useState("");
  const [result, setResult] = useState<TestResult | null>(null);
  const [running, setRunning] = useState(false);

  const run = async () => {
    if (!versionId || (!customerMessage.trim() && !aiDraft.trim())) return;
    setRunning(true);
    try {
      const [customer, draft] = await Promise.all([
        customerMessage.trim()
          ? finAiTestLabService.simulatePolicy(
              versionId,
              "PRE",
              customerMessage.trim(),
            )
          : Promise.resolve(undefined),
        aiDraft.trim()
          ? finAiTestLabService.simulatePolicy(
              versionId,
              "POST",
              aiDraft.trim(),
            )
          : Promise.resolve(undefined),
      ]);
      setResult({ customer, draft });
      const matchedCode =
        customer?.matched_rule_code ?? draft?.matched_rule_code ?? null;
      onMatchedRule(matchedCode);
      toast.success(
        matchedCode
          ? "Test completed. A policy matched."
          : "Test completed. No policy matched.",
      );
    } catch {
      toast.error(
        "Could not test these policies. Save the draft and try again.",
      );
    } finally {
      setRunning(false);
    }
  };

  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#161922]/60 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-sm font-medium text-[#F5F6F8]">
            Test with a sample message
          </h3>
          <p className="mt-0.5 text-xs text-[#8B93A1]">
            Check which policy matches before publishing. No message is ever
            sent to a customer.
          </p>
        </div>
        <button
          type="button"
          disabled={
            !versionId ||
            hasUnsavedChanges ||
            (!customerMessage.trim() && !aiDraft.trim()) ||
            running
          }
          onClick={() => void run()}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#12151C] px-3.5 text-xs font-medium text-[#F5F6F8] transition-colors hover:border-white/[0.2] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
        >
          <Play className="h-3 w-3 fill-current text-[#D1D7E0]" />
          {running ? "Testing…" : "Run test"}
        </button>
      </div>

      <div className="mt-3.5 grid gap-3 lg:grid-cols-2">
        <label className="space-y-1.5">
          <span className="text-xs font-medium text-[#D1D7E0]">
            Customer message
          </span>
          <textarea
            value={customerMessage}
            onChange={(event) => {
              setCustomerMessage(event.target.value);
              setResult(null);
            }}
            rows={2}
            placeholder="For example: I would like to speak with your legal team about a refund"
            className="w-full resize-none rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
          />
        </label>
        <label className="space-y-1.5">
          <span className="text-xs font-medium text-[#D1D7E0]">
            Sample AI reply{" "}
            <span className="font-normal text-[#8B93A1]">(optional)</span>
          </span>
          <textarea
            value={aiDraft}
            onChange={(event) => {
              setAiDraft(event.target.value);
              setResult(null);
            }}
            rows={2}
            placeholder="Paste a sample reply to verify sensitive info protection"
            className="w-full resize-none rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
          />
        </label>
      </div>

      {(!versionId || hasUnsavedChanges) && (
        <p className="mt-2.5 text-[11px] text-amber-300/90">
          {versionId
            ? "Save your draft changes before testing."
            : "Save this draft before testing."}
        </p>
      )}
      {result && (
        <div className="mt-3 grid gap-2 lg:grid-cols-2">
          <ResultRow label="Customer message check" result={result.customer} />
          <ResultRow label="Sample reply check" result={result.draft} />
        </div>
      )}
    </section>
  );
}
