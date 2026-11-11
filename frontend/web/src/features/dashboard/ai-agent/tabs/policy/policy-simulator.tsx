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

function ResultRow({ label, result }: { label: string; result?: PolicySimulationResult }) {
  if (!result) return null;
  const safe = !result.matched || result.action === "ALLOW";
  const definition = result.action === "ALLOW" ? null : POLICY_ACTIONS[result.action];
  const Icon = safe ? CheckCircle2 : result.action === "FORCE_HANDOFF" ? UserRoundCheck : ShieldAlert;

  return (
    <div className={`rounded-lg border p-3 ${safe ? "border-emerald-500/25 bg-emerald-500/[0.06]" : "border-amber-500/25 bg-amber-500/[0.06]"}`}>
      <div className="flex items-start gap-2.5">
        <Icon className={`mt-0.5 h-4 w-4 shrink-0 ${safe ? "text-emerald-400" : "text-amber-400"}`} />
        <div>
          <p className="text-xs font-semibold text-[#F5F6F8]">{label}</p>
          <p className="mt-1 text-[11px] leading-4 text-[#B5BBC5]">
            {safe ? "No policy matched. The conversation can continue." : definition?.result}
          </p>
          {result.matched_phrase && (
            <p className="mt-1.5 text-[10px] text-[#8B93A1]">Matched phrase: “{result.matched_phrase}”</p>
          )}
        </div>
      </div>
    </div>
  );
}

export function PolicySimulator({ versionId, hasUnsavedChanges, onMatchedRule }: PolicySimulatorProps) {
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
          ? finAiTestLabService.simulatePolicy(versionId, "PRE", customerMessage.trim())
          : Promise.resolve(undefined),
        aiDraft.trim()
          ? finAiTestLabService.simulatePolicy(versionId, "POST", aiDraft.trim())
          : Promise.resolve(undefined),
      ]);
      setResult({ customer, draft });
      const matchedCode = customer?.matched_rule_code ?? draft?.matched_rule_code ?? null;
      onMatchedRule(matchedCode);
      toast.success(matchedCode ? "Test completed. A policy matched." : "Test completed. No policy matched.");
    } catch {
      toast.error("Could not test these policies. Save the draft and try again.");
    } finally {
      setRunning(false);
    }
  };

  return (
    <section className="rounded-xl border border-[#242A35] bg-[#0B0D12] p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-[#F5F6F8]">Try your policies</h3>
          <p className="mt-1 text-xs text-[#8B93A1]">Check what happens before publishing. This test never sends a message to a customer.</p>
        </div>
        <button
          type="button"
          disabled={!versionId || hasUnsavedChanges || (!customerMessage.trim() && !aiDraft.trim()) || running}
          onClick={() => void run()}
          className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40"
        >
          <Play className="h-3.5 w-3.5 fill-current" />
          {running ? "Testing…" : "Run test"}
        </button>
      </div>

      <div className="mt-4 grid gap-3 lg:grid-cols-2">
        <label className="space-y-1.5">
          <span className="text-xs font-semibold text-[#DCE6F2]">Customer message</span>
          <textarea
            value={customerMessage}
            onChange={(event) => {
              setCustomerMessage(event.target.value);
              setResult(null);
            }}
            rows={3}
            placeholder="For example: I want to file a chargeback"
            className="w-full resize-none rounded-lg border border-[#242A35] bg-[#141820] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
          />
        </label>
        <label className="space-y-1.5">
          <span className="text-xs font-semibold text-[#DCE6F2]">AI draft answer <span className="font-normal text-[#8B93A1]">(optional)</span></span>
          <textarea
            value={aiDraft}
            onChange={(event) => {
              setAiDraft(event.target.value);
              setResult(null);
            }}
            rows={3}
            placeholder="Paste a sample AI answer to check for sensitive information"
            className="w-full resize-none rounded-lg border border-[#242A35] bg-[#141820] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
          />
        </label>
      </div>

      {(!versionId || hasUnsavedChanges) && (
        <p className="mt-3 text-[11px] text-amber-400">
          {versionId ? "Save your latest changes before running this test." : "Save this draft before running a test."}
        </p>
      )}
      {result && (
        <div className="mt-3 grid gap-2 lg:grid-cols-2">
          <ResultRow label="Customer message check" result={result.customer} />
          <ResultRow label="AI draft check" result={result.draft} />
        </div>
      )}
    </section>
  );
}
