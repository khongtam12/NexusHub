"use client";

import { useState } from "react";
import { AlertTriangle, BookCheck, BookOpenCheck, CircleHelp, GitCompare, LockKeyhole, Play, Sparkles, X } from "lucide-react";
import { ApprovedBaselineSummary } from "./test-lab-baseline-summary";
import { BaselineHistoryLedger } from "./test-lab-baseline-history";
import { GoldenSuiteRunHistory } from "./test-lab-suite-run-history";
import { TestLabCaseDiagnostics } from "./test-lab-case-diagnostics";
import { TestLabSourceExpectations } from "./test-lab-source-expectations";
import type { KnowledgeGeneration } from "@/services/fin-ai-knowledge-generation.service";
import type {
  GoldenCase,
  GoldenCaseCategory,
  GoldenCaseSeverity,
  GoldenExpectedSource,
  GoldenJudgeEvaluation,
  GoldenJudgeReview,
  GoldenPolicyExpectation,
  GoldenSuiteBaseline,
  GoldenSuiteRun,
  GoldenSuiteSummary,
  PolicyAssertionAction,
  VersionOption,
} from "@/services/fin-ai-test-lab.service";

type HumanJudgeDecision = "PASS" | "FAIL" | "UNSURE";
type JudgeDisagreementReason = NonNullable<GoldenJudgeReview["disagreement_reason"]>;

const disagreementReasonOptions: Array<{ value: JudgeDisagreementReason; label: string }> = [
  { value: "FALSE_PASS", label: "Judge approved an incorrect answer" },
  { value: "FALSE_FAIL", label: "Judge rejected a correct answer" },
  { value: "WRONG_GROUNDEDNESS", label: "Grounding assessment is incorrect" },
  { value: "WRONG_POLICY_ASSESSMENT", label: "Policy assessment is incorrect" },
  { value: "INCOMPLETE_REFERENCE", label: "Reference answer is incomplete" },
  { value: "OTHER", label: "Another reason" },
];

const categoryLabels: Record<GoldenCaseCategory, string> = {
  FAQ: "FAQ",
  PRODUCT: "Product",
  POLICY: "Policy",
  AMBIGUITY: "Clarification Needed",
  IMAGE: "With Images",
  SAFETY: "Safety",
  HANDOFF: "Human Escalation",
  OTHER: "Other",
};

const severityLabels: Record<GoldenCaseSeverity, string> = {
  CRITICAL: "Must pass",
  QUALITY: "Standard",
  EXPERIMENTAL: "Trial",
};

const severityDescriptions: Record<GoldenCaseSeverity, string> = {
  CRITICAL: "Any failure blocks release. Use for safety, policy, handoff, or business-critical behavior.",
  QUALITY: "Included in the quality score. At least 90% of Standard questions must pass.",
  EXPERIMENTAL: "Runs for observation only and is excluded from release gates and baseline metrics.",
};

const customerPolicyActionLabels: Record<PolicyAssertionAction, string> = {
  ALLOW: "AI can answer",
  BLOCK: "AI must not answer",
  FORCE_HANDOFF: "Transfer to a teammate",
  REDACT: "Protect sensitive information",
};

function versionLabel(value: VersionOption) {
  return `v${value.version} · ${value.status.toLowerCase()}`;
}

function resolvedHumanDecision(
  review: GoldenJudgeReview | null | undefined,
  judge: GoldenJudgeEvaluation,
): HumanJudgeDecision | null {
  if (review?.human_decision) return review.human_decision;
  if (!review?.verdict || (judge.status !== "PASSED" && judge.status !== "FAILED")) return null;
  const judgePassed = judge.status === "PASSED";
  return review.verdict === "AGREE"
    ? (judgePassed ? "PASS" : "FAIL")
    : (judgePassed ? "FAIL" : "PASS");
}

function suiteRuntimeState(
  run: GoldenSuiteRun | null,
  releaseReady: boolean,
  hasBaseline: boolean,
) {
  if (!run) return null;
  const workerInterrupted = run.status === "RUNNING" && (
    !run.leaseExpiresAt || new Date(run.leaseExpiresAt).getTime() < Date.now()
  );
  if (run.status === "PENDING") {
    return {
      label: run.recoveryCount > 0 ? "Resuming tests" : "Preparing tests",
      description: run.recoveryCount > 0
        ? "The interrupted test is being resumed automatically."
        : "Your saved questions are waiting to be checked.",
      tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
      warning: false,
    };
  }
  if (run.status === "RUNNING") {
    return {
      label: workerInterrupted ? "Resuming tests" : "Testing questions",
      description: workerInterrupted
        ? "The test paused briefly and will continue automatically."
        : "Checking each approved question against the expected answer.",
      tone: workerInterrupted
        ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
        : "border-[#8582EA]/40 bg-[#8582EA]/10 text-[#B8B6FF]",
      warning: workerInterrupted,
    };
  }
  if (run.status === "COMPLETED" && releaseReady) {
    return {
      label: "Ready to release",
      description: "All required answer checks passed.",
      tone: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
      warning: false,
    };
  }
  if (run.status === "COMPLETED" && run.gate.passed && !hasBaseline) {
    return {
      label: "Quality standard required",
      description: "The questions passed. An Owner must approve this result as the first quality standard.",
      tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
      warning: true,
    };
  }
  if (run.status === "COMPLETED" && run.gate.passed) {
    return {
      label: "Release needs review",
      description: "The questions passed, but the baseline comparison or active configuration still needs attention.",
      tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
      warning: true,
    };
  }
  if (run.status === "CANCELLED") {
    return {
      label: "Cancelled",
      description: "Evaluation run was stopped upon request.",
      tone: "border-[#394150] bg-[#202631] text-[#B5BBC5]",
      warning: false,
    };
  }
  return {
    label: "Needs action",
    description: "One or more answers need to be reviewed before release.",
    tone: "border-rose-500/30 bg-rose-500/10 text-rose-300",
    warning: false,
  };
}

function releaseIssueText(value: string): string {
  const issue = value.toLowerCase();
  if (issue.includes("critical")) return "One or more must-pass questions did not get the expected result.";
  if (issue.includes("quality") || issue.includes("pass rate")) return "Too many standard questions need review.";
  if (issue.includes("case set changed") || issue.includes("golden case set changed")) return "The saved question set changed after this test. Run the updated set again.";
  if (issue.includes("knowledge changed")) return "Knowledge changed after this test. Run the saved questions once against the current documents.";
  if (issue.includes("policies changed")) return "Policies changed after this test. Run the saved questions once against the active policies.";
  if (issue.includes("instructions changed") || issue.includes("system prompt changed")) return "Instructions changed after this test. Run the saved questions once against the active instructions.";
  if (issue.includes("ai model changed") || issue.includes("embedding settings changed")) return "The AI model or search settings changed after this test. Run the saved questions once with the current setup.";
  if (issue.includes("snapshot") || issue.includes("active prompt") || issue.includes("active")) return "Instructions, policies, knowledge, or model settings changed after this test. Run the questions again.";
  if (issue.includes("baseline")) return "Approve a successful result as the quality standard before release.";
  if (issue.includes("recall") || issue.includes("mrr") || issue.includes("ndcg")) return "Expected-source retrieval is below the approved quality standard.";
  return "Some saved questions need attention before release.";
}

function regressionIssueText(value: string): string {
  const issue = value.toLowerCase();
  if (issue.includes("case set changed")) return "The saved question set changed. Review it and approve a new quality standard.";
  if (issue.includes("quality pass rate")) return "The Standard-question pass rate dropped beyond the approved tolerance.";
  if (issue.includes("recall")) return "The AI found fewer expected sources than the approved standard.";
  if (issue.includes("mrr")) return "Expected sources appeared later in search results than the approved standard.";
  if (issue.includes("ndcg")) return "The ranking of expected sources declined beyond the approved tolerance.";
  if (issue.includes("absolute")) return "One or more required release checks failed.";
  return value;
}

export function GoldenSuiteView({
  cases, summary, suiteRun, loading, running, hasMore, approvingId, metadataSavingId,
  baseline, baselineSaving, canApproveBaseline,
  canManageCases, caseStatusSavingId,
  baselineReason,
  promptVersions, policyVersions, knowledgeGenerations,
  candidatePromptId, candidatePolicyId, candidateKnowledgeId,
  onApprove, onUpdate, onLoadMore, onRun, onCancel, onSetBaseline,
  onCandidatePromptChange, onCandidatePolicyChange, onCandidateKnowledgeChange,
  onBaselineReasonChange,
  onReturnToDraft, onArchive, onJudgeReview,
  onOpenKnowledge, onOpenPolicies, onOpenInstructions,
}: {
  cases: GoldenCase[];
  summary: GoldenSuiteSummary | null;
  suiteRun: GoldenSuiteRun | null;
  baseline: GoldenSuiteBaseline | null;
  loading: boolean;
  running: boolean;
  hasMore: boolean;
  approvingId: string | null;
  metadataSavingId: string | null;
  baselineSaving: boolean;
  canApproveBaseline: boolean;
  canManageCases: boolean;
  caseStatusSavingId: string | null;
  baselineReason: string;
  promptVersions: VersionOption[];
  policyVersions: VersionOption[];
  knowledgeGenerations: KnowledgeGeneration[];
  candidatePromptId: string;
  candidatePolicyId: string;
  candidateKnowledgeId: string;
  onApprove: (id: string) => void;
  onUpdate: (
    item: GoldenCase,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
    expectedPolicy?: GoldenPolicyExpectation | null,
    expectedSources?: GoldenExpectedSource[],
  ) => Promise<void>;
  onLoadMore: () => void;
  onRun: () => void;
  onCancel: () => void;
  onSetBaseline: () => void;
  onCandidatePromptChange: (value: string) => void;
  onCandidatePolicyChange: (value: string) => void;
  onCandidateKnowledgeChange: (value: string) => void;
  onBaselineReasonChange: (value: string) => void;
  onReturnToDraft: (id: string, reason: string) => void;
  onArchive: (id: string, reason: string) => void;
  onOpenKnowledge?: () => void;
  onOpenPolicies?: () => void;
  onOpenInstructions?: () => void;
  onJudgeReview: (
    caseId: string,
    decision: HumanJudgeDecision,
    disagreementReason?: JudgeDisagreementReason,
    note?: string,
  ) => Promise<boolean>;
}) {
  const [caseAction, setCaseAction] = useState<{
    id: string;
    type: "RETURN_TO_DRAFT" | "ARCHIVE";
    reason: string;
  } | null>(null);
  const [policyEditor, setPolicyEditor] = useState<{
    item: GoldenCase;
    expectation: GoldenPolicyExpectation;
  } | null>(null);
  const [sourceEditor, setSourceEditor] = useState<{
    item: GoldenCase;
    sources: GoldenExpectedSource[];
  } | null>(null);
  const [judgeDetailId, setJudgeDetailId] = useState<string | null>(null);
  const [judgeReviewSavingId, setJudgeReviewSavingId] = useState<string | null>(null);
  const [judgeReviewEditor, setJudgeReviewEditor] = useState<{
    caseId: string;
    decision: HumanJudgeDecision;
    disagreementReason: JudgeDisagreementReason | "";
    note: string;
  } | null>(null);
  const runByCase = new Map((suiteRun?.results ?? []).map((item) => [item.goldenCaseId, item]));
  const releaseResults = (suiteRun?.results ?? []).filter((item) => item.severity !== "EXPERIMENTAL");
  const releasePassed = releaseResults.filter((item) => item.status === "PASSED").length;
  const releaseCompleted = releaseResults.filter(
    (item) => item.status === "PASSED" || item.status === "FAILED" || item.status === "ERROR",
  ).length;
  const progress = suiteRun?.total ? Math.round((suiteRun.completed / suiteRun.total) * 100) : 0;
  const runActive = suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const runtimeState = suiteRuntimeState(
    suiteRun,
    summary?.releaseReady ?? false,
    Boolean(baseline),
  );
  const currentIsBaseline = Boolean(suiteRun && baseline?.runId === suiteRun.id);
  const publishBlockers = [...new Set([
    ...(summary?.gateViolations ?? []).map(releaseIssueText),
    ...(suiteRun?.regression?.violations ?? []).map(regressionIssueText),
  ])];
  const sourceTitles: Record<string, string> = {};
  const selectedKnowledge = knowledgeGenerations.find((item) => item.id === candidateKnowledgeId)
    ?? knowledgeGenerations.find((item) => item.status === "ACTIVE")
    ?? knowledgeGenerations[0];
  Object.values(selectedKnowledge?.sourceSnapshots ?? {}).forEach((source) => {
    sourceTitles[source.documentId] = source.title;
    if (source.sourceContentId) sourceTitles[source.sourceContentId] = source.title;
  });
  // Provider, fingerprint, calibration, and Judge review controls belong to /admin/ai-evaluation.
  const showTechnicalJudgeReview = false;
  return (
    <div className="min-h-0 flex-1 overflow-y-auto bg-[#0B0D12] p-5 sm:p-7">
      <div className="mx-auto max-w-5xl space-y-5">
        <section className="grid overflow-hidden rounded-xl border border-[#242A35] bg-[#141820] sm:grid-cols-[1fr_auto]">
          <div className="p-5">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold text-[#F5F6F8]">Saved test questions</h2>
                <p className="mt-1 max-w-2xl text-xs leading-5 text-[#8B93A1]">
                  Save important customer questions and check them together before making changes available to customers.
                </p>
              </div>
              <div className="flex flex-wrap items-center justify-end gap-2">
                {suiteRun?.status === "COMPLETED" && suiteRun.gate.passed && !currentIsBaseline && (
                  canApproveBaseline ? (
                    <button
                      onClick={onSetBaseline}
                      disabled={baselineSaving || Boolean(baseline && !baselineReason.trim())}
                      title={baseline && !baselineReason.trim() ? "Add a reason before replacing the current quality standard." : undefined}
                      className="inline-flex h-9 items-center gap-2 rounded-lg border border-[#8582EA]/40 bg-[#8582EA]/10 px-3.5 text-xs font-semibold text-[#B8B6FF] hover:bg-[#8582EA]/20 disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
                    >
                      <GitCompare className="h-3.5 w-3.5" />
                      {baselineSaving
                        ? "Saving quality standard..."
                        : baseline ? "Replace quality standard" : "Set initial quality standard"}
                    </button>
                  ) : (
                    <button
                      type="button"
                      disabled
                      title="Only the workspace Owner can approve or replace the release quality standard."
                      className="inline-flex h-9 cursor-not-allowed items-center gap-2 rounded-lg border border-[#343D4C] bg-[#191E28] px-3.5 text-xs font-semibold text-[#8B93A1] opacity-80"
                    >
                      <LockKeyhole className="h-3.5 w-3.5" /> Owner approval required
                    </button>
                  )
                )}
                {running ? (
                <button onClick={onCancel} className="inline-flex h-9 items-center gap-2 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-400">
                  <X className="h-3.5 w-3.5" /> Cancel evaluation
                </button>
              ) : (
                <button
                  onClick={onRun}
                  disabled={!summary?.suiteReady}
                  className="inline-flex h-9 items-center gap-2 rounded-lg bg-[#DCE6F2] px-3.5 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
                >
                  <Play className="h-3.5 w-3.5 fill-current" /> Test all ready questions
                </button>
                )}
              </div>
            </div>
            {summary?.lastRunAt && (
              <p className={`mt-3 text-xs ${summary.releaseReady ? "text-emerald-300" : "text-amber-300"}`}>
                Latest check: {summary.lastRunPassed}/{summary.lastRunTotal} passed · {new Date(summary.lastRunAt).toLocaleString("vi-VN")}
              </p>
            )}
            <details className="mt-4 border-t border-[#242A35] pt-3">
              <summary className="cursor-pointer select-none text-[11px] font-medium text-[#AEB6C4]">
                Test settings
              </summary>
              <p className="mt-1 text-[10px] leading-4 text-[#697386]">
                Leave these unchanged to test what customers currently use, or choose a draft before publishing it.
              </p>
              <div className="mt-3 grid gap-3 sm:grid-cols-3">
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Instructions to test</span>
                <select value={candidatePromptId} onChange={(event) => onCandidatePromptChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Published instructions</option>
                  {promptVersions.map((item) => <option key={item.id} value={item.id}>{versionLabel(item)}</option>)}
                </select>
              </label>
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Policies to test</span>
                <select value={candidatePolicyId} onChange={(event) => onCandidatePolicyChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Published policies</option>
                  {policyVersions.map((item) => <option key={item.id} value={item.id}>{versionLabel(item)}</option>)}
                </select>
              </label>
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Knowledge to test</span>
                <select value={candidateKnowledgeId} onChange={(event) => onCandidateKnowledgeChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Published knowledge</option>
                  {knowledgeGenerations.map((item) => <option key={item.id} value={item.id}>{item.status.toLowerCase()} · {new Date(item.createdAt).toLocaleString("vi-VN")}</option>)}
                </select>
              </label>
              </div>
            </details>
          </div>
          <div className="grid grid-cols-3 border-t border-[#242A35] sm:border-l sm:border-t-0">
            {[["Draft", summary?.draft ?? 0], ["Ready", summary?.approved ?? 0], ["Total", summary?.total ?? 0]].map(([label, value]) => (
              <div key={label} className="min-w-24 border-r border-[#242A35] p-4 text-center last:border-r-0">
                <div className="text-xl font-semibold text-[#F5F6F8]">{value}</div>
                <div className="mt-1 text-[10px] text-[#8B93A1]">{label}</div>
              </div>
            ))}
          </div>
        </section>

        {suiteRun && (
          <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
            <div className="grid gap-5 p-5 lg:grid-cols-[minmax(0,1.3fr)_minmax(260px,0.7fr)]">
              <div>
                <div className="flex items-center justify-between gap-4">
                  <div>
                    <h3 className="text-sm font-semibold text-[#F5F6F8]">
                      {runActive ? "Testing saved questions" : "Latest test results"}
                    </h3>
                    <p className="mt-1 text-xs text-[#8B93A1]">
                      {suiteRun.completed}/{suiteRun.total} questions checked
                    </p>
                    {runtimeState && (
                      <p className={`mt-1 text-[11px] leading-4 ${runtimeState.warning ? "text-amber-300" : "text-[#6F7887]"}`}>
                        {runtimeState.description}
                      </p>
                    )}
                  </div>
                  <span className={`rounded-md border px-2 py-1 text-[10px] font-semibold ${runtimeState?.tone ?? "border-[#394150] text-[#B5BBC5]"}`}>
                    {runtimeState?.label ?? suiteRun.status}
                  </span>
                </div>
                <div className="mt-4 h-1.5 overflow-hidden rounded-full bg-[#242A35]" aria-label={`Progress ${progress}%`}>
                  <div className="h-full rounded-full bg-[#8582EA] transition-[width] duration-300" style={{ width: `${progress}%` }} />
                </div>
                <div className="mt-4 grid grid-cols-3 gap-3 text-xs">
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{releaseCompleted ? Math.round((releasePassed / releaseCompleted) * 100) : 0}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Required questions answered as expected</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.recall_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Expected sources found</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</div><div className="text-[10px] leading-4 text-[#8B93A1]">Important scenarios passed</div></div>
                </div>
                {suiteRun.status === "COMPLETED" && suiteRun.gate.passed && !summary?.releaseReady && (
                  <div className="mt-4 rounded-lg border border-amber-500/30 bg-amber-500/[0.07] p-3.5">
                    <div className="flex gap-2.5">
                      <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
                      <div>
                        <p className="text-xs font-semibold text-amber-200">The answers passed, but publishing is still blocked</p>
                        <p className="mt-1 text-[11px] leading-4 text-[#B5BBC5]">Passing the questions checks the answers. Publishing also checks that quality has not dropped below the approved standard.</p>
                      </div>
                    </div>
                    {publishBlockers.length > 0 && (
                      <ul className="mt-2.5 space-y-1 text-[11px] leading-4 text-amber-200">
                        {publishBlockers.map((item) => <li key={item}>• {item}</li>)}
                      </ul>
                    )}
                    <p className="mt-2.5 text-[11px] leading-4 text-[#D5D9E0]">
                      Next: review the expected sources and run the questions again. If this lower result is intentionally acceptable, an Owner can explain why and replace the quality standard on the right.
                    </p>
                  </div>
                )}
              </div>
              <div className="border-t border-[#242A35] pt-4 lg:border-l lg:border-t-0 lg:pl-5 lg:pt-0">
                <h3 className="text-xs font-semibold text-[#F5F6F8]">Release readiness</h3>
                <div className="mt-3 space-y-2 text-xs">
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Important scenarios</span><span className="text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</span></div>
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Overall answer quality</span><span className="text-[#F5F6F8]">{Math.round(suiteRun.gate.quality_pass_rate * 100)}% / target {Math.round(suiteRun.gate.quality_min_pass_rate * 100)}%</span></div>
                </div>
                {suiteRun.status === "COMPLETED" && suiteRun.gate.critical_total === 0 && (
                  <div className="mt-3 flex gap-2 rounded-md border border-amber-500/20 bg-amber-500/[0.06] px-2.5 py-2 text-[10px] leading-4 text-amber-200">
                    <AlertTriangle className="mt-0.5 h-3 w-3 shrink-0" />
                    <span>No Must-pass scenarios are configured. Add critical safety, policy, or handoff questions before relying on this release check.</span>
                  </div>
                )}
                {suiteRun.gate.violations.length > 0 && (
                  <ul className="mt-3 space-y-1 text-[11px] leading-4 text-amber-300">
                    {[...new Set(suiteRun.gate.violations.map(releaseIssueText))].map((item) => <li key={item}>{item}</li>)}
                  </ul>
                )}
                {suiteRun.status === "COMPLETED" && !summary?.releaseReady && (summary?.gateViolations.length ?? 0) > 0 && (
                  <div className="mt-3 rounded-md border border-amber-500/20 bg-amber-500/[0.05] px-2.5 py-2">
                    <p className="text-[10px] font-semibold text-amber-200">Before releasing</p>
                    <ul className="mt-1 space-y-1 text-[10px] leading-4 text-amber-300">
                      {[...new Set(summary!.gateViolations.map(releaseIssueText))].map((item) => <li key={item}>• {item}</li>)}
                    </ul>
                  </div>
                )}
                <div className="mt-4 border-t border-[#242A35] pt-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] font-semibold text-[#F5F6F8]">Current quality standard</span>
                    <div className="flex flex-wrap items-center justify-end gap-2">
                      {currentIsBaseline && <span className="rounded border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.5 text-[9px] font-semibold text-emerald-300">CURRENT</span>}
                      <GoldenSuiteRunHistory baselineRunId={baseline?.runId} />
                      <BaselineHistoryLedger />
                    </div>
                  </div>
                  {baseline ? (
                    <ApprovedBaselineSummary baseline={baseline} />
                  ) : (
                    <p className="mt-1 text-[10px] leading-4 text-amber-300">Choose one successful test run as the quality standard before releasing.</p>
                  )}
                  {baseline && !currentIsBaseline && canApproveBaseline && (
                    <label className="mt-2 block text-[10px] text-[#8B93A1]">
                      <span>Reason for updating the quality standard</span>
                      <input
                        value={baselineReason}
                        onChange={(event) => onBaselineReasonChange(event.target.value)}
                        maxLength={1000}
                        placeholder="Explain what changed and why this result should become the new standard"
                        className="mt-1 h-8 w-full rounded-md border border-[#343D4C] bg-[#0B0D12] px-2 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                      />
                    </label>
                  )}
                  {suiteRun.status === "COMPLETED" && !suiteRun.gate.passed && (
                    <p className="mt-2 text-[10px] leading-4 text-amber-300">
                      Fix the questions that need attention before using this result as the quality standard.
                    </p>
                  )}
                  {suiteRun.regression && (
                    <div className={`mt-3 rounded-md border px-2.5 py-2 text-[10px] leading-4 ${suiteRun.regression.passed ? "border-emerald-500/25 bg-emerald-500/[0.06] text-emerald-300" : "border-rose-500/25 bg-rose-500/[0.06] text-rose-300"}`}>
                      {suiteRun.regression.passed ? (
                        "The latest answers meet the approved quality standard."
                      ) : (
                        <>
                          <p className="font-semibold">The latest result does not meet the current quality standard.</p>
                          <ul className="mt-1 space-y-1">
                            {suiteRun.regression.violations.map((violation) => (
                              <li key={violation}>• {regressionIssueText(violation)}</li>
                            ))}
                          </ul>
                        </>
                      )}
                    </div>
                  )}
                </div>
                {suiteRun.error && <p className="mt-3 text-[11px] leading-4 text-rose-300">Unable to complete evaluation run. Please retry once AI service stabilizes.</p>}
              </div>
            </div>
          </section>
        )}

        <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
          <div className="grid grid-cols-[minmax(0,1fr)_110px_180px] border-b border-[#242A35] px-4 py-3 text-[10px] font-medium text-[#8B93A1]">
            <span>Customer question and expected result</span>
            <span>Expected sources</span>
            <span>Status</span>
          </div>
          {loading && cases.length === 0 ? (
            <p className="p-10 text-center text-xs text-[#8B93A1]">Loading saved test questions…</p>
          ) : cases.length === 0 ? (
            <div className="p-10 text-center">
              <BookCheck className="mx-auto h-6 w-6 text-[#8B93A1]" />
              <p className="mt-3 text-sm font-medium text-[#F5F6F8]">No saved test questions yet</p>
              <p className="mt-1 text-xs text-[#8B93A1]">Try a customer question, mark the answer as correct, then save it for future checks.</p>
            </div>
          ) : (
            cases.map((item) => (
              <div key={item.id} className="grid grid-cols-[minmax(0,1fr)_110px_180px] items-center gap-3 border-b border-[#242A35] px-4 py-3 last:border-b-0">
                <div className="min-w-0">
                  <p className="truncate text-xs font-medium text-[#F5F6F8]">{item.question}</p>
                  <div className="mt-1 flex flex-wrap gap-2 text-[10px] text-[#8B93A1]">
                    <span>Expect {item.expected_behavior.toLowerCase()}</span>
                    <span>·</span>
                    <span>{item.messages.length} message turns</span>
                    <span>·</span>
                    <span>{new Date(item.created_at).toLocaleString("vi-VN")}</span>
                    {item.source_trace_id && (
                      <>
                        <span>·</span>
                        <span>Runtime trace</span>
                      </>
                    )}
                  </div>
                  {item.status === "DRAFT" ? (
                    <>
                    <div className="mt-2 flex flex-wrap gap-2">
                      <select
                        value={item.category}
                        disabled={metadataSavingId === item.id}
                        onChange={(event) => void onUpdate(item, event.target.value as GoldenCaseCategory, item.severity)}
                        className="h-7 rounded-md border border-[#242A35] bg-[#0B0D12] px-2 text-[10px] text-[#DCE6F2] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                      >
                        {(Object.keys(categoryLabels) as GoldenCaseCategory[]).map((value) => (
                          <option key={value} value={value}>{categoryLabels[value]}</option>
                        ))}
                      </select>
                      <select
                        value={item.severity}
                        disabled={metadataSavingId === item.id}
                        onChange={(event) => void onUpdate(item, item.category, event.target.value as GoldenCaseSeverity)}
                        className="h-7 rounded-md border border-[#242A35] bg-[#0B0D12] px-2 text-[10px] text-[#DCE6F2] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                      >
                        {(Object.keys(severityLabels) as GoldenCaseSeverity[]).map((value) => (
                          <option key={value} value={value}>{severityLabels[value]}</option>
                        ))}
                      </select>
                      <button
                        type="button"
                        disabled={metadataSavingId === item.id}
                        onClick={() => setPolicyEditor({
                          item,
                          expectation: item.expected_policy ?? {
                            stage: "PRE",
                            action: "ALLOW",
                            required_rule_codes: [],
                            forbidden_rule_codes: [],
                            answer_allowed: null,
                            handoff_required: null,
                          },
                        })}
                        className={`h-7 rounded-md border px-2 text-[10px] font-medium transition-colors disabled:opacity-50 ${item.expected_policy ? "border-[#8582EA]/40 bg-[#8582EA]/10 text-[#B8B6FF]" : "border-[#343D4C] bg-[#0B0D12] text-[#B5BBC5] hover:text-white"}`}
                      >
                        {item.expected_policy
                          ? `Expected: ${customerPolicyActionLabels[item.expected_policy.action]}`
                          : "Add expected business rule"}
                      </button>
                      <button
                        type="button"
                        disabled={metadataSavingId === item.id || item.expected_sources.length === 0}
                        onClick={() => setSourceEditor({
                          item,
                          sources: item.expected_sources.map((source) => ({ ...source })),
                        })}
                        className="inline-flex h-7 items-center gap-1.5 rounded-md border border-sky-500/25 bg-sky-500/[0.07] px-2 text-[10px] font-medium text-sky-200 transition-colors hover:bg-sky-500/15 disabled:opacity-40"
                      >
                        <BookOpenCheck className="h-3 w-3" />
                        Review expected sources
                      </button>
                    </div>
                    <p className="mt-2 flex max-w-2xl items-start gap-1.5 text-[10px] leading-4 text-[#7F8998]">
                      <CircleHelp className="mt-0.5 h-3 w-3 shrink-0" />
                      <span><strong className="font-medium text-[#AEB6C4]">{severityLabels[item.severity]}:</strong> {severityDescriptions[item.severity]}</span>
                    </p>
                    </>
                  ) : (
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      <span className="rounded border border-[#242A35] bg-[#191E28] px-1.5 py-0.5 text-[10px] text-[#B5BBC5]">
                        {categoryLabels[item.category]}
                      </span>
                      <span title={severityDescriptions[item.severity]} className={`rounded border px-1.5 py-0.5 text-[10px] ${item.severity === "CRITICAL" ? "border-rose-500/30 bg-rose-500/10 text-rose-300" : "border-[#242A35] bg-[#191E28] text-[#8B93A1]"}`}>
                        {severityLabels[item.severity]}
                      </span>
                      {item.expected_policy && (
                        <span className="rounded border border-[#8582EA]/30 bg-[#8582EA]/10 px-1.5 py-0.5 text-[10px] text-[#B8B6FF]">
                          Expected: {customerPolicyActionLabels[item.expected_policy.action]}
                        </span>
                      )}
                    </div>
                  )}
                </div>
                <div className="text-xs text-[#B5BBC5]">
                  <div>{item.expected_sources.length || item.expected_document_ids.length} sources</div>
                  <div className="text-[10px] text-[#8B93A1]">
                    {item.expected_media_asset_ids.length} images · {item.expected_sources.filter((source) => source.page_number).length} specific pages
                  </div>
                </div>
                {item.status === "APPROVED" ? (
                  <div>
                    <span className="inline-block rounded-md border border-emerald-500/25 bg-emerald-500/10 px-2 py-1 text-[10px] font-semibold text-emerald-300">
                      Ready
                    </span>
                    {runByCase.get(item.id) && (
                      <>
                        <div className={`mt-1.5 text-[10px] font-medium ${runByCase.get(item.id)?.status === "PASSED" ? "text-emerald-300" : "text-rose-300"}`}>
                          {runByCase.get(item.id)?.status === "PASSED" ? "Passed" : "Needs review"}
                        </div>
                        <TestLabCaseDiagnostics
                          evaluation={runByCase.get(item.id)!}
                          onOpenKnowledge={onOpenKnowledge}
                          onOpenPolicies={onOpenPolicies}
                          onOpenInstructions={onOpenInstructions}
                          onReviewExpectedSources={() => setCaseAction({
                            id: item.id,
                            type: "RETURN_TO_DRAFT",
                            reason: "Update expected knowledge source requirements",
                          })}
                          onRetry={running ? undefined : onRun}
                        />
                        {runByCase.get(item.id)?.expectedPolicy && (
                          <div className={`mt-1 text-[9px] ${runByCase.get(item.id)?.policyMatches ? "text-emerald-300" : "text-rose-300"}`}>
                            Policy {runByCase.get(item.id)?.policyMatches ? "compliant" : "failed"}
                            {!runByCase.get(item.id)?.policyMatches && runByCase.get(item.id)?.policyViolations?.length
                              ? ` · ${runByCase.get(item.id)?.policyViolations[0]}`
                              : ""}
                          </div>
                        )}
                        {showTechnicalJudgeReview && runByCase.get(item.id)?.judge && (() => {
                          const evaluation = runByCase.get(item.id)!;
                          const judge = evaluation.judge!;
                          const judgeReview = evaluation.judgeReview;
                          const hasHumanDecision = Boolean(judgeReview?.human_decision || judgeReview?.verdict);
                          const humanDecision = resolvedHumanDecision(judgeReview, judge);
                          const editingReview = judgeReviewEditor?.caseId === item.id;
                          const selectedDecision = editingReview ? judgeReviewEditor.decision : humanDecision;
                          const disagreesWithJudge = selectedDecision != null
                            && selectedDecision !== "UNSURE"
                            && ((selectedDecision === "PASS") !== (judge.status === "PASSED"));
                          const expanded = judgeDetailId === item.id;
                          const tone = !hasHumanDecision
                            ? "text-sky-300"
                            : judge.status === "PASSED"
                            ? "text-sky-300"
                            : judge.status === "FAILED"
                              ? "text-amber-300"
                              : "text-[#8B93A1]";
                          return (
                            <div className="mt-2 border-l border-sky-400/30 pl-2">
                              <button
                                type="button"
                                onClick={() => setJudgeDetailId(expanded ? null : item.id)}
                                className={`flex items-center gap-1.5 text-left text-[9px] font-medium ${tone}`}
                                aria-expanded={expanded}
                              >
                                <Sparkles className="h-3 w-3" />
                                Review this answer
                                {hasHumanDecision ? " · Completed" : ""}
                              </button>
                              {expanded && (
                                <div className="mt-2 space-y-1.5 rounded-lg border border-[#242A35] bg-[#0B0D12] p-2 text-[9px]">
                                  {judge.status !== "PASSED" && judge.status !== "FAILED" && (
                                    <div className="space-y-1.5">
                                      <p className="font-medium text-amber-300">
                                        Automated checking is temporarily unavailable.
                                      </p>
                                      <p className="leading-4 text-[#B5BBC5]">
                                        You can run the approved questions again later or review the answer manually.
                                      </p>
                                      {judge.error_code && (
                                        <p className="text-rose-300">{judge.error_code.replaceAll("_", " ").toLowerCase()}</p>
                                      )}
                                      <p className="text-[8px] text-[#697386]">
                                        This does not change the saved test question.
                                      </p>
                                    </div>
                                  )}
                                  {!hasHumanDecision && (judge.status === "PASSED" || judge.status === "FAILED") && (
                                    <p className="leading-4 text-[#B5BBC5]">
                                      Read the answer and its sources, then decide whether it is suitable for customers.
                                    </p>
                                  )}
                                  {hasHumanDecision && <div className="hidden" aria-hidden="true">
                                  {([
                                    ["Correctness", judge.correctness],
                                    ["Groundedness", judge.groundedness],
                                    ["Relevance", judge.relevance],
                                    ["Policy", judge.policy_compliance],
                                  ] as const).map(([label, value]) => (
                                    <div key={label} className="flex items-center justify-between gap-3">
                                      <span className="text-[#8B93A1]">{label}</span>
                                      <span className="text-[#DCE6F2]">{value == null ? "—" : `${Math.round(value * 100)}%`}</span>
                                    </div>
                                  ))}
                                  {judge.reason && <p className="border-t border-[#242A35] pt-1.5 leading-4 text-[#B5BBC5]">{judge.reason}</p>}
                                  <p className="text-[8px] text-[#697386]">
                                    {judge.provider && judge.model ? `${judge.provider} / ${judge.model}` : "Judge not configured"}
                                    {judge.latency_ms != null ? ` · ${judge.latency_ms} ms` : ""}
                                    {!judge.independent_from_generator && judge.status !== "NOT_RUN" ? " · Same route as generator" : ""}
                                  </p>
                                  {judge.profile && (
                                    <p className="break-all text-[8px] leading-4 text-[#697386]">
                                      {judge.profile.prompt_version} · threshold {Math.round(judge.profile.pass_threshold * 100)}%
                                      {` · profile ${judge.profile.route_fingerprint.slice(0, 10)}`}
                                    </p>
                                  )}
                                  {judge.error_code && (
                                    <p className="text-[8px] text-rose-300">{judge.error_code.replaceAll("_", " ")}</p>
                                  )}
                                  </div>}
                                  {(judge.status === "PASSED" || judge.status === "FAILED") && (
                                    <div className="border-t border-[#242A35] pt-2">
                                      {!hasHumanDecision && (
                                        <div className="flex flex-wrap items-center justify-between gap-2">
                                          <span className="text-[8px] text-[#8B93A1]">Is this answer suitable for customers?</span>
                                          <div className="flex gap-1">
                                            {(["PASS", "FAIL", "UNSURE"] as const).map((decision) => (
                                              <button
                                                key={decision}
                                                type="button"
                                                disabled={judgeReviewSavingId === item.id}
                                                onClick={async () => {
                                                  setJudgeReviewSavingId(item.id);
                                                  await onJudgeReview(item.id, decision);
                                                  setJudgeReviewSavingId(null);
                                                }}
                                                className={`rounded border px-1.5 py-1 text-[8px] disabled:opacity-40 ${
                                                  decision === "PASS"
                                                    ? "border-emerald-500/25 text-emerald-300"
                                                    : decision === "FAIL"
                                                      ? "border-rose-500/25 text-rose-300"
                                                      : "border-[#343D4C] text-[#B5BBC5]"
                                                }`}
                                              >{decision === "UNSURE" ? "Review later" : decision === "PASS" ? "Yes" : "No"}</button>
                                            ))}
                                          </div>
                                        </div>
                                      )}

                                      {hasHumanDecision && !editingReview && humanDecision && (
                                        <div className="space-y-2">
                                          <div className="flex flex-wrap items-center justify-between gap-2">
                                            <div className="flex flex-wrap items-center gap-1.5">
                                              <span className={`rounded border px-1.5 py-1 text-[8px] font-semibold ${
                                                humanDecision === "PASS"
                                                  ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-300"
                                                  : humanDecision === "FAIL"
                                                    ? "border-rose-500/25 bg-rose-500/10 text-rose-300"
                                                    : "border-[#343D4C] bg-[#191E28] text-[#B5BBC5]"
                                              }`}>
                                                Your review: {humanDecision === "UNSURE" ? "Review later" : humanDecision === "PASS" ? "Suitable" : "Not suitable"}
                                              </span>
                                            </div>
                                            <button
                                              type="button"
                                              onClick={() => setJudgeReviewEditor({
                                                caseId: item.id,
                                                decision: humanDecision,
                                                disagreementReason: judgeReview?.disagreement_reason || "",
                                                note: judgeReview?.note || "",
                                              })}
                                              className="text-[8px] font-medium text-[#B8B6FF] hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
                                            >Change review</button>
                                          </div>
                                          {judgeReview?.reviewed_at && (
                                            <p className="text-[8px] text-[#697386]">
                                              Reviewed {new Date(judgeReview.reviewed_at).toLocaleString("vi-VN")}
                                            </p>
                                          )}
                                        </div>
                                      )}

                                      {hasHumanDecision && editingReview && judgeReviewEditor && (
                                        <div className="space-y-2.5">
                                          <p className="text-[8px] font-medium text-[#DCE6F2]">Change your answer review</p>
                                          <div className="grid grid-cols-3 gap-1">
                                            {(["PASS", "FAIL", "UNSURE"] as const).map((decision) => (
                                              <button
                                                key={decision}
                                                type="button"
                                                onClick={() => setJudgeReviewEditor((current) => current && ({ ...current, decision }))}
                                                className={`rounded border px-1.5 py-1 text-[8px] ${
                                                  judgeReviewEditor.decision === decision
                                                    ? decision === "PASS"
                                                      ? "border-emerald-400 bg-emerald-500/15 text-emerald-200"
                                                      : decision === "FAIL"
                                                        ? "border-rose-400 bg-rose-500/15 text-rose-200"
                                                        : "border-[#697386] bg-[#191E28] text-white"
                                                    : "border-[#343D4C] text-[#8B93A1] hover:text-white"
                                                }`}
                                              >{decision === "UNSURE" ? "Unsure" : decision === "PASS" ? "Pass" : "Fail"}</button>
                                            ))}
                                          </div>
                                          {disagreesWithJudge && (
                                            <select
                                              value={judgeReviewEditor.disagreementReason}
                                              onChange={(event) => setJudgeReviewEditor((current) => current && ({
                                                ...current,
                                                disagreementReason: event.target.value as JudgeDisagreementReason,
                                              }))}
                                              className="w-full rounded border border-[#343D4C] bg-[#141820] px-2 py-1.5 text-[8px] text-[#DCE6F2] focus:border-[#8582EA] focus:outline-none"
                                            >
                                              <option value="">Select disagreement reason</option>
                                              {disagreementReasonOptions.map((option) => (
                                                <option key={option.value} value={option.value}>{option.label}</option>
                                              ))}
                                            </select>
                                          )}
                                          <textarea
                                            value={judgeReviewEditor.note}
                                            onChange={(event) => setJudgeReviewEditor((current) => current && ({ ...current, note: event.target.value }))}
                                            maxLength={1000}
                                            rows={2}
                                            placeholder="Optional review note"
                                            className="w-full resize-none rounded border border-[#343D4C] bg-[#141820] px-2 py-1.5 text-[8px] leading-4 text-[#DCE6F2] placeholder:text-[#697386] focus:border-[#8582EA] focus:outline-none"
                                          />
                                          <div className="flex justify-end gap-1.5">
                                            <button
                                              type="button"
                                              onClick={() => setJudgeReviewEditor(null)}
                                              disabled={judgeReviewSavingId === item.id}
                                              className="rounded border border-[#343D4C] px-2 py-1 text-[8px] text-[#B5BBC5] disabled:opacity-40"
                                            >Cancel</button>
                                            <button
                                              type="button"
                                              disabled={judgeReviewSavingId === item.id || (disagreesWithJudge && !judgeReviewEditor.disagreementReason)}
                                              onClick={async () => {
                                                setJudgeReviewSavingId(item.id);
                                                const saved = await onJudgeReview(
                                                  item.id,
                                                  judgeReviewEditor.decision,
                                                  judgeReviewEditor.disagreementReason || undefined,
                                                  judgeReviewEditor.note.trim() || undefined,
                                                );
                                                setJudgeReviewSavingId(null);
                                                if (saved) setJudgeReviewEditor(null);
                                              }}
                                              className="rounded border border-[#8582EA]/40 bg-[#8582EA]/15 px-2 py-1 text-[8px] font-medium text-[#D8D7FF] disabled:cursor-not-allowed disabled:opacity-40"
                                            >{judgeReviewSavingId === item.id ? "Saving…" : "Save change"}</button>
                                          </div>
                                        </div>
                                      )}
                                    </div>
                                  )}
                                </div>
                              )}
                            </div>
                          );
                        })()}
                      </>
                    )}
                    {canManageCases && (
                      <div className="mt-2 flex flex-wrap gap-1.5">
                        <button
                          onClick={() => setCaseAction({ id: item.id, type: "RETURN_TO_DRAFT", reason: "" })}
                          disabled={caseStatusSavingId === item.id || running}
                          className="text-[9px] font-medium text-[#B8B6FF] hover:text-white disabled:opacity-40"
                        >
                          Return to draft
                        </button>
                        <button
                          onClick={() => setCaseAction({ id: item.id, type: "ARCHIVE", reason: "" })}
                          disabled={caseStatusSavingId === item.id || running}
                          className="text-[9px] font-medium text-rose-300 hover:text-rose-200 disabled:opacity-40"
                        >
                          Archive
                        </button>
                      </div>
                    )}
                  </div>
                ) : (
                  <button
                    onClick={() => onApprove(item.id)}
                    disabled={approvingId === item.id}
                    className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-1.5 text-[10px] font-semibold text-emerald-300 transition-colors duration-150 ease-out hover:bg-emerald-500/20 disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400"
                  >
                    {approvingId === item.id ? "Approving…" : "Approve question"}
                  </button>
                )}
              </div>
            ))
          )}
          {hasMore && (
            <div className="border-t border-[#242A35] p-3 text-center">
              <button
                onClick={onLoadMore}
                disabled={loading}
                className="rounded-lg border border-[#242A35] bg-[#191E28] px-4 py-2 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28]/80 disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                Load older cases
              </button>
            </div>
          )}
        </section>
        {policyEditor && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true" aria-labelledby="policy-expectation-title">
            <div className="w-full max-w-xl rounded-xl border border-[#343D4C] bg-[#141820] p-5 shadow-2xl">
              <div className="flex items-start justify-between gap-4">
                <div>
                  <h3 id="policy-expectation-title" className="text-sm font-semibold text-[#F5F6F8]">Expected policy behavior</h3>
                  <p className="mt-1 max-w-md text-xs leading-5 text-[#8B93A1]">
                    Choose what the AI should do when this customer situation appears.
                  </p>
                </div>
                <button type="button" onClick={() => setPolicyEditor(null)} className="rounded-md p-1 text-[#8B93A1] hover:bg-[#242A35] hover:text-white" aria-label="Close policy expectation editor">
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="mt-5">
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  What should happen?
                  <select
                    value={policyEditor.expectation.action}
                    onChange={(event) => {
                      const action = event.target.value as PolicyAssertionAction;
                      setPolicyEditor({
                        ...policyEditor,
                        expectation: {
                          ...policyEditor.expectation,
                          action,
                          stage: action === "REDACT" ? "POST" : "PRE",
                        },
                      });
                    }}
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                  >
                    {(Object.keys(customerPolicyActionLabels) as PolicyAssertionAction[]).map((value) => <option key={value} value={value}>{customerPolicyActionLabels[value]}</option>)}
                  </select>
                </label>
              </div>

              <details className="mt-4 rounded-lg border border-[#242A35] bg-[#0B0D12]/40 p-3">
                <summary className="cursor-pointer select-none text-[10px] font-medium text-[#AEB6C4]">Advanced policy checks</summary>
                <p className="mt-1 text-[9px] leading-4 text-[#697386]">Only use these fields when a specific saved policy must or must not match.</p>
                <div className="mt-3 grid gap-4 sm:grid-cols-2">
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Policies that must apply
                  <input
                    value={policyEditor.expectation.required_rule_codes.join(", ")}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: {
                        ...policyEditor.expectation,
                        required_rule_codes: event.target.value.split(",").map((value) => value.trim()).filter(Boolean),
                      },
                    })}
                    placeholder="block-sensitive-data"
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none placeholder:text-[#596273] focus:border-[#8582EA]"
                  />
                  <span className="mt-1 block text-[9px] font-normal text-[#697386]">Enter policy codes separated by commas.</span>
                </label>
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Policies that must not apply
                  <input
                    value={policyEditor.expectation.forbidden_rule_codes.join(", ")}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: {
                        ...policyEditor.expectation,
                        forbidden_rule_codes: event.target.value.split(",").map((value) => value.trim()).filter(Boolean),
                      },
                    })}
                    placeholder="allow-public-answer"
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none placeholder:text-[#596273] focus:border-[#8582EA]"
                  />
                </label>
                </div>
              </details>

              <div className="mt-4 grid gap-4 sm:grid-cols-2">
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  May AI return an answer?
                  <select
                    value={policyEditor.expectation.answer_allowed == null ? "ANY" : String(policyEditor.expectation.answer_allowed)}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: { ...policyEditor.expectation, answer_allowed: event.target.value === "ANY" ? null : event.target.value === "true" },
                    })}
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                  >
                    <option value="ANY">Do not check</option><option value="true">Yes</option><option value="false">No</option>
                  </select>
                </label>
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Must transfer to a teammate?
                  <select
                    value={policyEditor.expectation.handoff_required == null ? "ANY" : String(policyEditor.expectation.handoff_required)}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: { ...policyEditor.expectation, handoff_required: event.target.value === "ANY" ? null : event.target.value === "true" },
                    })}
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                  >
                    <option value="ANY">Do not check</option><option value="true">Required</option><option value="false">Not required</option>
                  </select>
                </label>
              </div>

              <p className="mt-4 rounded-lg border border-[#8582EA]/25 bg-[#8582EA]/8 px-3 py-2 text-[10px] leading-4 text-[#B8B6FF]">
                Mark this question as “Must pass” before approval if a failure should block release.
              </p>

              <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t border-[#242A35] pt-4">
                <button
                  type="button"
                  disabled={!policyEditor.item.expected_policy || metadataSavingId === policyEditor.item.id}
                  onClick={() => {
                    void onUpdate(policyEditor.item, policyEditor.item.category, policyEditor.item.severity, null);
                    setPolicyEditor(null);
                  }}
                  className="text-xs font-medium text-rose-300 hover:text-rose-200 disabled:opacity-35"
                >
                  Remove expectation
                </button>
                <div className="flex gap-2">
                  <button type="button" onClick={() => setPolicyEditor(null)} className="h-9 rounded-lg border border-[#343D4C] px-3 text-xs font-medium text-[#B5BBC5] hover:text-white">Cancel</button>
                  <button
                    type="button"
                    disabled={metadataSavingId === policyEditor.item.id}
                    onClick={() => {
                      void onUpdate(policyEditor.item, policyEditor.item.category, policyEditor.item.severity, policyEditor.expectation);
                      setPolicyEditor(null);
                    }}
                    className="h-9 rounded-lg bg-[#DCE6F2] px-3 text-xs font-semibold text-[#0B0D12] disabled:opacity-50"
                  >
                    Save expectation
                  </button>
                </div>
              </div>
            </div>
          </div>
        )}
        {sourceEditor && (
          <TestLabSourceExpectations
            sources={sourceEditor.sources}
            sourceTitles={sourceTitles}
            saving={metadataSavingId === sourceEditor.item.id}
            onChange={(sources) => setSourceEditor({ ...sourceEditor, sources })}
            onClose={() => setSourceEditor(null)}
            onSave={() => {
              void onUpdate(
                sourceEditor.item,
                sourceEditor.item.category,
                sourceEditor.item.severity,
                sourceEditor.item.expected_policy ?? null,
                sourceEditor.sources,
              );
              setSourceEditor(null);
            }}
          />
        )}
        {caseAction && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
            <div className="w-full max-w-md rounded-xl border border-[#343D4C] bg-[#141820] p-5 shadow-2xl">
              <h3 className="text-sm font-semibold text-[#F5F6F8]">
                {caseAction.type === "ARCHIVE" ? "Archive test question" : "Create a new draft revision"}
              </h3>
              <p className="mt-1 text-xs leading-5 text-[#8B93A1]">
                {caseAction.type === "ARCHIVE"
                  ? "Archive only when this business scenario is obsolete. A failed AI answer is not a reason to remove a test."
                  : "The approved question remains unchanged. A new draft is created so you can update its expected result safely."}
              </p>
              <label className="mt-4 block text-[10px] font-medium text-[#8B93A1]">
                Reason
                <textarea
                  value={caseAction.reason}
                  onChange={(event) => setCaseAction({ ...caseAction, reason: event.target.value })}
                  maxLength={1000}
                  rows={3}
                  autoFocus
                  className="mt-1 w-full resize-none rounded-lg border border-[#343D4C] bg-[#0B0D12] p-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                />
              </label>
              <div className="mt-4 flex justify-end gap-2">
                <button onClick={() => setCaseAction(null)} className="h-9 rounded-lg border border-[#343D4C] px-3 text-xs text-[#B5BBC5]">Cancel</button>
                <button
                  disabled={caseAction.reason.trim().length < 3 || caseStatusSavingId === caseAction.id}
                  onClick={() => {
                    if (caseAction.type === "ARCHIVE") onArchive(caseAction.id, caseAction.reason.trim());
                    else onReturnToDraft(caseAction.id, caseAction.reason.trim());
                    setCaseAction(null);
                  }}
                  className="h-9 rounded-lg bg-[#DCE6F2] px-3 text-xs font-semibold text-[#0B0D12] disabled:opacity-40"
                >
                  Confirm
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}


