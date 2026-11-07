"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { Tooltip } from "antd";
import { Bot, BookCheck, Check, ExternalLink, FileText, FlaskConical, GitCompare, Play, Plus, RefreshCw, Sparkles, X } from "lucide-react";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/use-permissions";
import { ApiError } from "@/services/api";
import { KnowledgeMediaGallery } from "@/components/media/knowledge-media-gallery";
import { TestLabHeader } from "./test-lab-header";
import { buildKnowledgeContentHref } from "@/lib/knowledge-navigation";
import { ApprovedBaselineSummary } from "./test-lab-baseline-summary";
import { BaselineHistoryLedger } from "./test-lab-baseline-history";
import {
  finAiKnowledgeGenerationService,
  type KnowledgeGeneration,
} from "@/services/fin-ai-knowledge-generation.service";
import {
  finAiTestLabService,
  type TestLabFeedback,
  type TestLabCitation,
  type TestLabResult,
  type TestLabRunRecord,
  type VersionOption,
  type GoldenCase,
  type GoldenSuiteSummary,
  type GoldenSuiteRun,
  type GoldenSuiteBaseline,
  type GoldenCaseCategory,
  type GoldenCaseSeverity,
  type GoldenPolicyExpectation,
  type GoldenJudgeEvaluation,
  type GoldenJudgeReview,
  type PolicyAssertionAction,
  type PolicyAssertionStage,
  type GoldenMessage,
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

const statusClass: Record<string, string> = {
  ANSWER: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  HANDOFF: "border-amber-500/30 bg-amber-500/10 text-amber-400",
  BLOCKED: "border-rose-500/30 bg-rose-500/10 text-rose-400",
};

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
  CRITICAL: "Critical",
  QUALITY: "Quality",
  EXPERIMENTAL: "Experimental",
};

const policyActionLabels: Record<PolicyAssertionAction, string> = {
  ALLOW: "Allow Response",
  BLOCK: "Block Request",
  FORCE_HANDOFF: "Transfer to Agent",
  REDACT: "Redact Sensitive Data",
};

const policyStageLabels: Record<PolicyAssertionStage, string> = {
  PRE: "Pre-Retrieval (Early stop)",
  POST: "Post-Generation (Sanitize)",
};

const customerPolicyActionLabels: Record<PolicyAssertionAction, string> = {
  ALLOW: "AI can answer",
  BLOCK: "AI must not answer",
  FORCE_HANDOFF: "Transfer to a teammate",
  REDACT: "Protect sensitive information",
};

interface CitationGroup {
  key: string;
  title: string;
  logicalContentId: string | null;
  pages: number[];
  sectionTitles: string[];
  citations: TestLabCitation[];
}

function groupCitations(citations: TestLabCitation[]): CitationGroup[] {
  const groups = new Map<string, CitationGroup>();

  for (const citation of citations) {
    const key = citation.logical_content_id || citation.document_id;
    const existing = groups.get(key);
    const group: CitationGroup = existing ?? {
      key,
      title: citation.title?.trim() || "Knowledge document",
      logicalContentId: citation.logical_content_id ?? null,
      pages: [],
      sectionTitles: [],
      citations: [],
    };

    if (group.title === "Knowledge document" && citation.title?.trim()) {
      group.title = citation.title.trim();
    }
    if (citation.page_number != null && !group.pages.includes(citation.page_number)) {
      group.pages.push(citation.page_number);
    }
    if (citation.section_title && !group.sectionTitles.includes(citation.section_title)) {
      group.sectionTitles.push(citation.section_title);
    }
    group.citations.push(citation);
    groups.set(key, group);
  }

  return Array.from(groups.values()).map((group) => ({
    ...group,
    pages: group.pages.sort((left, right) => left - right),
  }));
}

function KnowledgeDocumentLinks({
  contentId,
  returnTo,
  title,
}: {
  contentId: string;
  returnTo: string;
  title: string;
}) {
  const href = buildKnowledgeContentHref(contentId, {
    returnTo,
    returnContext: "test-lab",
  });

  return (
    <div className="mt-2 inline-flex items-center gap-1.5">
      <Tooltip title="Opens here. Use Ctrl/⌘ + click to open in a new tab.">
        <Link
          href={href}
          className="inline-flex items-center rounded-sm text-[10px] font-medium text-[#AAA8FF] hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
        >
          View document
        </Link>
      </Tooltip>
      <Tooltip title="Open in new tab">
        <a
          href={href}
          target="_blank"
          rel="noopener noreferrer"
          aria-label={`Open ${title} in a new tab`}
          className="inline-flex size-6 items-center justify-center rounded-md border border-[#343D4C] text-[#8B93A1] transition-colors hover:border-[#8582EA]/60 hover:bg-[#8582EA]/10 hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
        >
          <ExternalLink className="h-3 w-3" aria-hidden="true" />
        </a>
      </Tooltip>
    </div>
  );
}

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

function suiteRuntimeState(run: GoldenSuiteRun | null) {
  if (!run) return null;
  const workerInterrupted = run.status === "RUNNING" && (
    !run.leaseExpiresAt || new Date(run.leaseExpiresAt).getTime() < Date.now()
  );
  if (run.status === "PENDING") {
    return {
      label: run.recoveryCount > 0 ? "Recovering" : "Waiting for worker",
      description: run.recoveryCount > 0
        ? "The evaluation run has been requeued."
        : "Evaluation request queued, waiting for worker capacity.",
      tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
      warning: false,
    };
  }
  if (run.status === "RUNNING") {
    return {
      label: workerInterrupted ? "Reconnecting" : "Running evaluation",
      description: workerInterrupted
        ? "Worker heartbeat interrupted. The run will recover automatically."
        : "Evaluating approved test cases sequentially.",
      tone: workerInterrupted
        ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
        : "border-[#8582EA]/40 bg-[#8582EA]/10 text-[#B8B6FF]",
      warning: workerInterrupted,
    };
  }
  if (run.status === "COMPLETED" && run.gate.passed) {
    return {
      label: "Qualified",
      description: "Evaluation completed and passed release quality gates.",
      tone: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
      warning: false,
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
    description: "Evaluation failed or did not meet benchmark thresholds.",
    tone: "border-rose-500/30 bg-rose-500/10 text-rose-300",
    warning: false,
  };
}

function GoldenSuiteView({
  cases, summary, suiteRun, loading, running, hasMore, approvingId, metadataSavingId,
  baseline, baselineSaving, canApproveBaseline,
  canManageCases, caseStatusSavingId,
  baselineTolerancePercent,
  baselineReason,
  promptVersions, policyVersions, knowledgeGenerations,
  candidatePromptId, candidatePolicyId, candidateKnowledgeId,
  onApprove, onUpdate, onLoadMore, onRun, onCancel, onSetBaseline,
  onCandidatePromptChange, onCandidatePolicyChange, onCandidateKnowledgeChange,
  onBaselineToleranceChange,
  onBaselineReasonChange,
  onReturnToDraft, onArchive, onJudgeReview,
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
  baselineTolerancePercent: number;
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
  ) => Promise<void>;
  onLoadMore: () => void;
  onRun: () => void;
  onCancel: () => void;
  onSetBaseline: () => void;
  onCandidatePromptChange: (value: string) => void;
  onCandidatePolicyChange: (value: string) => void;
  onCandidateKnowledgeChange: (value: string) => void;
  onBaselineToleranceChange: (value: number) => void;
  onBaselineReasonChange: (value: string) => void;
  onReturnToDraft: (id: string, reason: string) => void;
  onArchive: (id: string, reason: string) => void;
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
  const [judgeDetailId, setJudgeDetailId] = useState<string | null>(null);
  const [judgeReviewSavingId, setJudgeReviewSavingId] = useState<string | null>(null);
  const [judgeReviewEditor, setJudgeReviewEditor] = useState<{
    caseId: string;
    decision: HumanJudgeDecision;
    disagreementReason: JudgeDisagreementReason | "";
    note: string;
  } | null>(null);
  const runByCase = new Map((suiteRun?.results ?? []).map((item) => [item.goldenCaseId, item]));
  const progress = suiteRun?.total ? Math.round((suiteRun.completed / suiteRun.total) * 100) : 0;
  const runActive = suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const runtimeState = suiteRuntimeState(suiteRun);
  const currentIsBaseline = Boolean(suiteRun && baseline?.runId === suiteRun.id);
  return (
    <div className="min-h-0 flex-1 overflow-y-auto bg-[#0B0D12] p-5 sm:p-7">
      <div className="mx-auto max-w-5xl space-y-5">
        <section className="grid overflow-hidden rounded-xl border border-[#242A35] bg-[#141820] sm:grid-cols-[1fr_auto]">
          <div className="p-5">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 className="text-base font-semibold text-[#F5F6F8]">Approved test questions</h2>
                <p className="mt-1 max-w-2xl text-xs leading-5 text-[#8B93A1]">
                  Review how the AI answers real customer questions before making a new version available to customers.
                </p>
              </div>
              <div className="flex flex-wrap items-center justify-end gap-2">
                {canApproveBaseline && suiteRun?.status === "COMPLETED" && suiteRun.gate.passed && !currentIsBaseline && (
                  <button
                    onClick={onSetBaseline}
                    disabled={baselineSaving || Boolean(baseline && !baselineReason.trim())}
                    className="inline-flex h-9 items-center gap-2 rounded-lg border border-[#8582EA]/40 bg-[#8582EA]/10 px-3.5 text-xs font-semibold text-[#B8B6FF] hover:bg-[#8582EA]/20 disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
                  >
                    <GitCompare className="h-3.5 w-3.5" />
                    {baselineSaving ? "Saving quality standard..." : "Use as quality standard"}
                  </button>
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
                  <Play className="h-3.5 w-3.5 fill-current" /> Test approved questions
                </button>
                )}
              </div>
            </div>
            {summary?.lastRunAt && (
              <p className={`mt-3 text-xs ${summary.releaseReady ? "text-emerald-300" : "text-amber-300"}`}>
                Latest run: {summary.lastRunPassed}/{summary.lastRunTotal} passed · {new Date(summary.lastRunAt).toLocaleString("vi-VN")}
              </p>
            )}
            <div className="mt-4 grid gap-3 border-t border-[#242A35] pt-4 sm:grid-cols-3">
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Prompt candidate</span>
                <select value={candidatePromptId} onChange={(event) => onCandidatePromptChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Current active prompt</option>
                  {promptVersions.map((item) => <option key={item.id} value={item.id}>{versionLabel(item)}</option>)}
                </select>
              </label>
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Policy candidate</span>
                <select value={candidatePolicyId} onChange={(event) => onCandidatePolicyChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Current active policy</option>
                  {policyVersions.map((item) => <option key={item.id} value={item.id}>{versionLabel(item)}</option>)}
                </select>
              </label>
              <label className="space-y-1.5 text-[10px] font-medium text-[#8B93A1]">
                <span>Knowledge candidate</span>
                <select value={candidateKnowledgeId} onChange={(event) => onCandidateKnowledgeChange(event.target.value)} disabled={running} className="h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA] disabled:opacity-50">
                  <option value="">Current active knowledge</option>
                  {knowledgeGenerations.map((item) => <option key={item.id} value={item.id}>{item.status.toLowerCase()} · {new Date(item.createdAt).toLocaleString("vi-VN")}</option>)}
                </select>
              </label>
            </div>
          </div>
          <div className="grid grid-cols-3 border-t border-[#242A35] sm:border-l sm:border-t-0">
            {[["Draft", summary?.draft ?? 0], ["Approved", summary?.approved ?? 0], ["Total", summary?.total ?? 0]].map(([label, value]) => (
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
                      {runActive ? "Evaluating approved test cases" : "Latest evaluation results"}
                    </h3>
                    <p className="mt-1 text-xs text-[#8B93A1]">
                      {suiteRun.completed}/{suiteRun.total} cases evaluated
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
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{suiteRun.completed ? Math.round((suiteRun.passed / suiteRun.completed) * 100) : 0}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Questions answered as expected</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.recall_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Expected sources found</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</div><div className="text-[10px] leading-4 text-[#8B93A1]">Important scenarios passed</div></div>
                </div>
              </div>
              <div className="border-t border-[#242A35] pt-4 lg:border-l lg:border-t-0 lg:pl-5 lg:pt-0">
                <h3 className="text-xs font-semibold text-[#F5F6F8]">Ready to release</h3>
                <div className="mt-3 space-y-2 text-xs">
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Important scenarios</span><span className="text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</span></div>
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Overall answer quality</span><span className="text-[#F5F6F8]">{Math.round(suiteRun.gate.quality_pass_rate * 100)}% / target {Math.round(suiteRun.gate.quality_min_pass_rate * 100)}%</span></div>
                </div>
                {suiteRun.gate.violations.length > 0 && <ul className="mt-3 space-y-1 text-[11px] leading-4 text-amber-300">{suiteRun.gate.violations.map((item) => <li key={item}>{item}</li>)}</ul>}
                <div className="mt-4 border-t border-[#242A35] pt-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] font-semibold text-[#F5F6F8]">Current quality standard</span>
                    <div className="flex items-center gap-2">
                      {currentIsBaseline && <span className="rounded border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.5 text-[9px] font-semibold text-emerald-300">CURRENT</span>}
                      <BaselineHistoryLedger />
                    </div>
                  </div>
                  {baseline ? (
                    <ApprovedBaselineSummary baseline={baseline} />
                  ) : (
                    <p className="mt-1 text-[10px] leading-4 text-amber-300">Choose one successful test run as the quality standard before releasing.</p>
                  )}
                  <label className="mt-3 flex items-center justify-between gap-3 text-[10px] text-[#8B93A1]">
                    <span>Maximum accepted regression</span>
                    <span className="flex h-8 items-center gap-1 rounded-md border border-[#343D4C] bg-[#0B0D12] px-2">
                      <input
                        type="number"
                        min={0}
                        max={20}
                        step={0.5}
                        value={baselineTolerancePercent}
                        onChange={(event) => onBaselineToleranceChange(Math.min(20, Math.max(0, Number(event.target.value))))}
                        disabled={running || currentIsBaseline}
                        className="w-12 bg-transparent text-right text-xs text-[#F5F6F8] outline-none disabled:opacity-50"
                      />%
                    </span>
                  </label>
                  {baseline && !currentIsBaseline && canApproveBaseline && (
                    <label className="mt-2 block text-[10px] text-[#8B93A1]">
                      <span>Reason for replacing the current baseline</span>
                      <input
                        value={baselineReason}
                        onChange={(event) => onBaselineReasonChange(event.target.value)}
                        maxLength={1000}
                        placeholder="Describe why this run should become the new baseline"
                        className="mt-1 h-8 w-full rounded-md border border-[#343D4C] bg-[#0B0D12] px-2 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                      />
                    </label>
                  )}
                  {suiteRun.status === "COMPLETED" && !suiteRun.gate.passed && (
                    <p className="mt-2 text-[10px] leading-4 text-amber-300">
                      This run cannot become a baseline until all release conditions pass.
                    </p>
                  )}
                  {suiteRun.regression && (
                    <div className="mt-3 space-y-1.5">
                      {([
                        ["Quality", suiteRun.regression.quality_pass_rate],
                        ["Recall@K", suiteRun.regression.recall_at_k],
                        ["MRR@K", suiteRun.regression.mrr_at_k],
                        ["nDCG@K", suiteRun.regression.ndcg_at_k],
                      ] as const).map(([label, metric]) => (
                        <div key={label} className="flex items-center justify-between gap-3 text-[10px]">
                          <span className="text-[#8B93A1]">{label}</span>
                          <span className={metric.passed ? "text-emerald-300" : "text-rose-300"}>
                            {Math.round(metric.candidate * 100)}% vs {Math.round(metric.baseline * 100)}%
                            {metric.drop !== 0 ? ` (${metric.drop > 0 ? "-" : "+"}${Math.abs(metric.drop * 100).toFixed(1)}%)` : ""}
                          </span>
                        </div>
                      ))}
                      {suiteRun.regression.violations.length > 0 && (
                        <ul className="pt-1 text-[10px] leading-4 text-rose-300">
                          {suiteRun.regression.violations.map((item) => <li key={item}>{item}</li>)}
                        </ul>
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
            <span>Customer question and expected behavior</span>
            <span>Evidence</span>
            <span>Status</span>
          </div>
          {loading && cases.length === 0 ? (
            <p className="p-10 text-center text-xs text-[#8B93A1]">Loading evaluation suite…</p>
          ) : cases.length === 0 ? (
            <div className="p-10 text-center">
              <BookCheck className="mx-auto h-6 w-6 text-[#8B93A1]" />
              <p className="mt-3 text-sm font-medium text-[#F5F6F8]">No Golden Cases yet</p>
              <p className="mt-1 text-xs text-[#8B93A1]">Create one from a reviewed runtime response or a sandbox run.</p>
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
                          ? `Policy: ${item.expected_policy.stage} · ${item.expected_policy.action}`
                          : "Add policy expectation"}
                      </button>
                    </div>
                  ) : (
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      <span className="rounded border border-[#242A35] bg-[#191E28] px-1.5 py-0.5 text-[10px] text-[#B5BBC5]">
                        {categoryLabels[item.category]}
                      </span>
                      <span className={`rounded border px-1.5 py-0.5 text-[10px] ${item.severity === "CRITICAL" ? "border-rose-500/30 bg-rose-500/10 text-rose-300" : "border-[#242A35] bg-[#191E28] text-[#8B93A1]"}`}>
                        {severityLabels[item.severity]}
                      </span>
                      {item.expected_policy && (
                        <span className="rounded border border-[#8582EA]/30 bg-[#8582EA]/10 px-1.5 py-0.5 text-[10px] text-[#B8B6FF]">
                          Policy {item.expected_policy.stage} · {item.expected_policy.action}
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
                      Approved
                    </span>
                    {runByCase.get(item.id) && (
                      <>
                        <div className={`mt-1.5 text-[10px] font-medium ${runByCase.get(item.id)?.status === "PASSED" ? "text-emerald-300" : "text-rose-300"}`}>
                          {runByCase.get(item.id)?.status}
                        </div>
                        {runByCase.get(item.id)?.expectedPolicy && (
                          <div className={`mt-1 text-[9px] ${runByCase.get(item.id)?.policyMatches ? "text-emerald-300" : "text-rose-300"}`}>
                            Policy {runByCase.get(item.id)?.policyMatches ? "compliant" : "failed"}
                            {!runByCase.get(item.id)?.policyMatches && runByCase.get(item.id)?.policyViolations?.length
                              ? ` · ${runByCase.get(item.id)?.policyViolations[0]}`
                              : ""}
                          </div>
                        )}
                        {runByCase.get(item.id)?.judge && (() => {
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
                    {approvingId === item.id ? "Approving…" : "Approve"}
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
                    Define the policy decision this case must produce. The suite compares this with evidence emitted by the real Policy Engine.
                  </p>
                </div>
                <button type="button" onClick={() => setPolicyEditor(null)} className="rounded-md p-1 text-[#8B93A1] hover:bg-[#242A35] hover:text-white" aria-label="Close policy expectation editor">
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="mt-5 grid gap-4 sm:grid-cols-2">
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  When should the rule apply?
                  <select
                    value={policyEditor.expectation.stage}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: { ...policyEditor.expectation, stage: event.target.value as PolicyAssertionStage },
                    })}
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                  >
                    {(Object.keys(policyStageLabels) as PolicyAssertionStage[]).map((value) => <option key={value} value={value}>{policyStageLabels[value]}</option>)}
                  </select>
                </label>
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Expected decision
                  <select
                    value={policyEditor.expectation.action}
                    onChange={(event) => setPolicyEditor({
                      ...policyEditor,
                      expectation: { ...policyEditor.expectation, action: event.target.value as PolicyAssertionAction },
                    })}
                    className="mt-1.5 h-9 w-full rounded-lg border border-[#343D4C] bg-[#0B0D12] px-2.5 text-xs text-[#F5F6F8] outline-none focus:border-[#8582EA]"
                  >
                    {(Object.keys(policyActionLabels) as PolicyAssertionAction[]).map((value) => <option key={value} value={value}>{policyActionLabels[value]}</option>)}
                  </select>
                </label>
              </div>

              <div className="mt-4 grid gap-4 sm:grid-cols-2">
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Rules that must apply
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
                  <span className="mt-1 block text-[9px] font-normal text-[#697386]">Separate multiple rule codes with commas.</span>
                </label>
                <label className="text-[11px] font-medium text-[#B5BBC5]">
                  Rules that must not apply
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
                To make this policy check mandatory for release, set the Golden Case severity to “Critical” before approval.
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
        {caseAction && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" role="dialog" aria-modal="true">
            <div className="w-full max-w-md rounded-xl border border-[#343D4C] bg-[#141820] p-5 shadow-2xl">
              <h3 className="text-sm font-semibold text-[#F5F6F8]">
                {caseAction.type === "ARCHIVE" ? "Archive Golden Case" : "Create a new Draft revision"}
              </h3>
              <p className="mt-1 text-xs leading-5 text-[#8B93A1]">
                {caseAction.type === "ARCHIVE"
                  ? "Archive only when this business scenario is obsolete. A failed AI answer is not a reason to remove a test."
                  : "The approved case remains immutable. A new Draft ID will be created for correcting its expectations."}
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

interface TestLabViewProps {
  onOpenPolicies?: () => void;
  initialRunId?: string;
}

export function TestLabView({ onOpenPolicies, initialRunId }: TestLabViewProps) {
  const { userRole } = usePermissions();
  const [section, setSection] = useState<"sandbox" | "golden">("sandbox");
  const [question, setQuestion] = useState("");
  const [promptVersions, setPromptVersions] = useState<VersionOption[]>([]);
  const [policyVersions, setPolicyVersions] = useState<VersionOption[]>([]);
  const [knowledgeGenerations, setKnowledgeGenerations] = useState<KnowledgeGeneration[]>([]);
  const [promptVersionId, setPromptVersionId] = useState("");
  const [policyVersionId, setPolicyVersionId] = useState("");
  const [candidatePromptId, setCandidatePromptId] = useState("");
  const [candidatePolicyId, setCandidatePolicyId] = useState("");
  const [candidateKnowledgeId, setCandidateKnowledgeId] = useState("");
  const [runs, setRuns] = useState<TestLabRunRecord[]>([]);
  const [activeRun, setActiveRun] = useState<TestLabRunRecord | null>(null);
  const [pendingQuestion, setPendingQuestion] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isRunning, setIsRunning] = useState(false);
  const [feedbackSaving, setFeedbackSaving] = useState<TestLabFeedback | null>(null);
  const [goldenCreating, setGoldenCreating] = useState(false);
  const [goldenCases, setGoldenCases] = useState<GoldenCase[]>([]);
  const [goldenSummary, setGoldenSummary] = useState<GoldenSuiteSummary | null>(null);
  const [goldenCursor, setGoldenCursor] = useState<string | null>(null);
  const [goldenHasMore, setGoldenHasMore] = useState(false);
  const [approvingId, setApprovingId] = useState<string | null>(null);
  const [metadataSavingId, setMetadataSavingId] = useState<string | null>(null);
  const [suiteRun, setSuiteRun] = useState<GoldenSuiteRun | null>(null);
  const [baseline, setBaseline] = useState<GoldenSuiteBaseline | null>(null);
  const [baselineSaving, setBaselineSaving] = useState(false);
  const [baselineTolerancePercent, setBaselineTolerancePercent] = useState(2);
  const [baselineReason, setBaselineReason] = useState("");
  const [caseStatusSavingId, setCaseStatusSavingId] = useState<string | null>(null);
  const [suiteStarting, setSuiteStarting] = useState(false);
  const [pageVisible, setPageVisible] = useState(true);
  const restoredInitialRun = useRef(false);
  const suiteRunning = suiteStarting || suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const canApproveBaseline = userRole === "OWNER" || userRole === "SYS_OWNER";
  const canManageCases = ["OWNER", "ADMIN", "SYS_OWNER", "SYS_ADMIN"].includes(userRole ?? "");

  const load = useCallback(async () => {
    try {
      const [{ prompts, policies }, history, goldenPage, summary, latestRun, approvedBaseline, knowledgePage] = await Promise.all([
        finAiTestLabService.loadVersions(),
        finAiTestLabService.listRuns(),
        finAiTestLabService.listGoldenCases(),
        finAiTestLabService.goldenSummary(),
        finAiTestLabService.latestGoldenSuiteRun(),
        finAiTestLabService.goldenBaseline(),
        finAiKnowledgeGenerationService.list(50),
      ]);
      setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
      setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
      setKnowledgeGenerations(knowledgePage.items.filter((item) => item.status !== "FAILED"));
      setRuns(history);
      setActiveRun((current) => (current ? history.find((item) => item.id === current.id) ?? null : null));
      setGoldenCases(goldenPage.items);
      setGoldenCursor(goldenPage.nextCursor ?? null);
      setGoldenHasMore(goldenPage.hasMore);
      setGoldenSummary(summary);
      setSuiteRun(latestRun);
      setBaseline(approvedBaseline);
    } catch {
      toast.error("Unable to load Test Lab. Check workspace permissions and AI service connectivity.");
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    async function fetchData() {
      try {
        const [{ prompts, policies }, history, goldenPage, summary, latestRun, approvedBaseline, knowledgePage] = await Promise.all([
          finAiTestLabService.loadVersions(),
          finAiTestLabService.listRuns(),
          finAiTestLabService.listGoldenCases(),
          finAiTestLabService.goldenSummary(),
          finAiTestLabService.latestGoldenSuiteRun(),
          finAiTestLabService.goldenBaseline(),
          finAiKnowledgeGenerationService.list(50),
        ]);
        if (cancelled) return;
        setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
        setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
        setKnowledgeGenerations(knowledgePage.items.filter((item) => item.status !== "FAILED"));
        setRuns(history);
        const runToRestore = !restoredInitialRun.current && initialRunId
          ? history.find((item) => item.id === initialRunId)
          : undefined;
        if (runToRestore) {
          restoredInitialRun.current = true;
          setSection("sandbox");
          setQuestion("");
          if (runToRestore.request.prompt_version_id) {
            setPromptVersionId(runToRestore.request.prompt_version_id);
          }
          if (runToRestore.request.policy_version_id) {
            setPolicyVersionId(runToRestore.request.policy_version_id);
          }
        }
        setActiveRun((current) => runToRestore
          ?? (current ? history.find((item) => item.id === current.id) ?? null : null));
        setGoldenCases(goldenPage.items);
        setGoldenCursor(goldenPage.nextCursor ?? null);
        setGoldenHasMore(goldenPage.hasMore);
        setGoldenSummary(summary);
        setSuiteRun(latestRun);
        setBaseline(approvedBaseline);
      } catch {
        if (!cancelled) toast.error("Unable to load Test Lab. Check workspace permissions and AI service connectivity.");
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    }
    void fetchData();
    return () => {
      cancelled = true;
    };
  }, [initialRunId]);

  useEffect(() => {
    const updateVisibility = () => setPageVisible(document.visibilityState === "visible");
    updateVisibility();
    document.addEventListener("visibilitychange", updateVisibility);
    return () => document.removeEventListener("visibilitychange", updateVisibility);
  }, []);

  useEffect(() => {
    if (!suiteRun || (suiteRun.status !== "PENDING" && suiteRun.status !== "RUNNING")) {
      return;
    }
    if (!pageVisible) return;
    let cancelled = false;
    const timer = window.setTimeout(async () => {
      try {
        const updated = await finAiTestLabService.getGoldenSuiteRun(suiteRun.id);
        if (cancelled) return;
        setSuiteRun(updated);
        if (["COMPLETED", "FAILED", "CANCELLED"].includes(updated.status)) {
          setGoldenSummary(await finAiTestLabService.goldenSummary());
          if (updated.status === "COMPLETED" && updated.gate.passed) {
            toast.success("Evaluation suite passed release quality gates.");
          } else if (updated.status === "CANCELLED") {
            toast.info("Evaluation suite cancelled.");
          } else {
            toast.warning("Evaluation suite has cases that require review.");
          }
        }
      } catch {
        if (!cancelled) {
          toast.error("Unable to update evaluation progress.");
        }
      }
    }, 3000);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [pageVisible, suiteRun]);

  const run = async () => {
    if (!question.trim() || isRunning) return;
    const submittedQuestion = question.trim();
    const previousRun = activeRun;
    const messages: GoldenMessage[] = previousRun
      ? [
          ...(previousRun.request.messages?.length
            ? previousRun.request.messages
            : [{ role: "USER" as const, content: previousRun.request.question }]),
          ...(previousRun.result.answer
            ? [{ role: "ASSISTANT" as const, content: previousRun.result.answer }]
            : []),
          { role: "USER", content: submittedQuestion },
        ]
      : [{ role: "USER", content: submittedQuestion }];

    setQuestion("");
    setPendingQuestion(submittedQuestion);
    setIsRunning(true);
    try {
      const response = await finAiTestLabService.run(
        submittedQuestion,
        messages,
        promptVersionId || undefined,
        policyVersionId || undefined
      );
      const record: TestLabRunRecord = {
        id: response.runId,
        created_at: new Date().toISOString(),
        request: {
          question: submittedQuestion,
          messages,
          prompt_version_id: promptVersionId || null,
          policy_version_id: policyVersionId || null,
        },
        result: response.result,
      };
      setRuns((current) => [record, ...current]);
      setActiveRun(record);
    } catch (error) {
      setQuestion(submittedQuestion);
      if (error instanceof ApiError && error.status === 503) {
        toast.error("AI service is temporarily overloaded. Please try again in a few minutes.");
      } else {
        toast.error("Unable to run sandbox test. Query was not sent to customers.");
      }
    } finally {
      setPendingQuestion(null);
      setIsRunning(false);
    }
  };

  const setFeedback = async (feedback: TestLabFeedback) => {
    if (!activeRun || feedbackSaving) return;
    setFeedbackSaving(feedback);
    try {
      const updated = await finAiTestLabService.setFeedback(activeRun.id, feedback);
      setActiveRun(updated);
      setRuns((items) => items.map((item) => (item.id === updated.id ? updated : item)));
      const label = feedback === "CORRECT" ? "Correct" : feedback === "NEEDS_REVIEW" ? "Needs Review" : "Incorrect";
      toast.success(`Feedback saved: ${label}.`);
    } catch {
      toast.error("Unable to save feedback.");
    } finally {
      setFeedbackSaving(null);
    }
  };

  const createGoldenCase = async () => {
    if (!activeRun || activeRun.feedback !== "CORRECT" || goldenCreating) return;
    setGoldenCreating(true);
    try {
      const created = await finAiTestLabService.createGoldenCase(activeRun.id);
      setGoldenCases((items) => [created, ...items.filter((item) => item.id !== created.id)]);
      const summary = await finAiTestLabService.goldenSummary();
      setGoldenSummary(summary);
      toast.success(`Created Golden Case Draft. Golden Suite now has ${summary.total} cases.`);
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        toast.error("Mark the answer as Correct before creating a Golden Case.");
      } else {
        toast.error("Unable to create Golden Case.");
      }
    } finally {
      setGoldenCreating(false);
    }
  };

  const approveGolden = async (id: string) => {
    setApprovingId(id);
    try {
      const approved = await finAiTestLabService.approveGoldenCase(id);
      setGoldenCases((items) => items.map((item) => item.id === id ? approved : item));
      setGoldenSummary(await finAiTestLabService.goldenSummary());
      toast.success("Golden Case approved for the evaluation suite.");
    } catch { toast.error("Unable to approve Golden Case."); }
    finally { setApprovingId(null); }
  };

  const updateGolden = async (
    item: GoldenCase,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
    expectedPolicy: GoldenPolicyExpectation | null = item.expected_policy ?? null,
  ) => {
    setMetadataSavingId(item.id);
    try {
      const updated = await finAiTestLabService.updateGoldenCase(
        item.id, category, severity, expectedPolicy,
      );
      setGoldenCases((items) => items.map((current) => current.id === item.id ? updated : current));
      toast.success("Updated Golden Case criteria.");
    } catch {
      toast.error("Unable to update Golden Case Draft.");
    } finally {
      setMetadataSavingId(null);
    }
  };

  const loadMoreGoldens = async () => {
    if (!goldenCursor) return;
    try {
      const page = await finAiTestLabService.listGoldenCases(25, goldenCursor);
      setGoldenCases((items) => [...items, ...page.items]);
      setGoldenCursor(page.nextCursor ?? null); setGoldenHasMore(page.hasMore);
    } catch { toast.error("Unable to load more Golden Cases."); }
  };

  const runGoldenSuite = async () => {
    setSuiteStarting(true);
    try {
      setSuiteRun(await finAiTestLabService.runGoldenSuite({
        prompt_version_id: candidatePromptId || null,
        policy_version_id: candidatePolicyId || null,
        knowledge_generation_id: candidateKnowledgeId || null,
      }));
    } catch {
      toast.error("Unable to start evaluation suite.");
    } finally {
      setSuiteStarting(false);
    }
  };

  const cancelGoldenSuite = async () => {
    if (!suiteRun) return;
    try {
      const updated = await finAiTestLabService.cancelGoldenSuiteRun(suiteRun.id);
      setSuiteRun(updated);
      toast.success("Cancellation request sent for evaluation suite.");
    } catch {
      toast.error("Unable to cancel evaluation suite in its current state.");
    }
  };

  const approveBaseline = async () => {
    if (!suiteRun || !canApproveBaseline) return;
    setBaselineSaving(true);
    try {
      const approved = await finAiTestLabService.approveGoldenSuiteBaseline(
        suiteRun.id,
        baselineTolerancePercent / 100,
        baselineReason.trim() || undefined,
      );
      const [updatedRun, summary] = await Promise.all([
        finAiTestLabService.getGoldenSuiteRun(suiteRun.id),
        finAiTestLabService.goldenSummary(),
      ]);
      setBaseline(approved);
      setSuiteRun(updatedRun);
      setGoldenSummary(summary);
      setBaselineReason("");
      toast.success("Baseline approved. Future runs will be checked for regression.");
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        toast.error("Only the workspace Owner can approve a release baseline.");
      } else {
        toast.error("Could not approve this run as the baseline.");
      }
    } finally {
      setBaselineSaving(false);
    }
  };

  const returnGoldenToDraft = async (id: string, reason: string) => {
    if (!canManageCases) return;
    setCaseStatusSavingId(id);
    try {
      const revision = await finAiTestLabService.returnGoldenCaseToDraft(id, reason);
      const [summary, approvedBaseline] = await Promise.all([
        finAiTestLabService.goldenSummary(),
        finAiTestLabService.goldenBaseline(),
      ]);
      setGoldenCases((items) => items.map((item) => (item.id === id ? revision : item)));
      setGoldenSummary(summary);
      setBaseline(approvedBaseline);
      toast.success("A new Draft revision was created. The approved case was archived for audit history.");
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        toast.error("This case cannot change while an evaluation suite is pending or running.");
      } else {
        toast.error("Could not return this Golden Case to Draft.");
      }
    } finally {
      setCaseStatusSavingId(null);
    }
  };

  const archiveGolden = async (id: string, reason: string) => {
    if (!canManageCases) return;
    setCaseStatusSavingId(id);
    try {
      await finAiTestLabService.archiveGoldenCase(id, reason);
      const [summary, approvedBaseline] = await Promise.all([
        finAiTestLabService.goldenSummary(),
        finAiTestLabService.goldenBaseline(),
      ]);
      setGoldenCases((items) => items.filter((item) => item.id !== id));
      setGoldenSummary(summary);
      setBaseline(approvedBaseline);
      toast.success("Golden Case archived. Historical suite runs and evidence remain unchanged.");
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        toast.error("This case cannot be archived while an evaluation suite is pending or running.");
      } else {
        toast.error("Could not archive this Golden Case.");
      }
    } finally {
      setCaseStatusSavingId(null);
    }
  };

  const reviewJudge = async (
    caseId: string,
    decision: HumanJudgeDecision,
    disagreementReason?: JudgeDisagreementReason,
    note?: string,
  ): Promise<boolean> => {
    if (!suiteRun) return false;
    try {
      await finAiTestLabService.submitJudgeReview(
        suiteRun.id,
        caseId,
        decision,
        disagreementReason,
        note,
      );
      const updatedRun = await finAiTestLabService.getGoldenSuiteRun(suiteRun.id);
      setSuiteRun(updatedRun);
      toast.success(decision === "UNSURE"
        ? "Marked for another review."
        : "Your answer review was saved.");
      return true;
    } catch {
      toast.error("Could not save the Judge review.");
      return false;
    }
  };

  const result: TestLabResult | null = activeRun?.result ?? null;
  const citationGroups = groupCitations(result?.citations ?? []);
  const appliedPolicyDecisions = (result?.policy_decisions ?? []).filter(
    (decision) => Boolean(decision.matched_rule_code) || decision.action !== "ALLOW",
  );
  const activeGoldenCase = activeRun
    ? goldenCases.find((item) => item.source_run_id === activeRun.id && item.status !== "ARCHIVED")
    : undefined;

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-[#0B0D12] font-sans text-[#B5BBC5]">
      <TestLabHeader
        section={section}
        testQuestionCount={goldenSummary?.total}
        onSectionChange={setSection}
        onRefresh={() => void load()}
      />

      {section === "golden" ? (
        <GoldenSuiteView
          cases={goldenCases}
          summary={goldenSummary}
          suiteRun={suiteRun}
          baseline={baseline}
          loading={isLoading}
          running={suiteRunning}
          hasMore={goldenHasMore}
          approvingId={approvingId}
          metadataSavingId={metadataSavingId}
          baselineSaving={baselineSaving}
          canApproveBaseline={canApproveBaseline}
          canManageCases={canManageCases}
          caseStatusSavingId={caseStatusSavingId}
          baselineTolerancePercent={baselineTolerancePercent}
          baselineReason={baselineReason}
          promptVersions={promptVersions}
          policyVersions={policyVersions}
          knowledgeGenerations={knowledgeGenerations}
          candidatePromptId={candidatePromptId}
          candidatePolicyId={candidatePolicyId}
          candidateKnowledgeId={candidateKnowledgeId}
          onApprove={(id) => void approveGolden(id)}
          onUpdate={updateGolden}
          onLoadMore={() => void loadMoreGoldens()}
          onRun={() => void runGoldenSuite()}
          onCancel={() => void cancelGoldenSuite()}
          onSetBaseline={() => void approveBaseline()}
          onCandidatePromptChange={setCandidatePromptId}
          onCandidatePolicyChange={setCandidatePolicyId}
          onCandidateKnowledgeChange={setCandidateKnowledgeId}
          onBaselineToleranceChange={setBaselineTolerancePercent}
          onBaselineReasonChange={setBaselineReason}
          onReturnToDraft={(id, reason) => void returnGoldenToDraft(id, reason)}
          onArchive={(id, reason) => void archiveGolden(id, reason)}
          onJudgeReview={reviewJudge}
        />
      ) : (
        <div className="grid min-h-0 flex-1 divide-y divide-[#242A35] overflow-hidden xl:grid-cols-[260px_minmax(0,1fr)_320px] xl:divide-x xl:divide-y-0">
          {/* Left: Run History */}
          <aside className="no-scrollbar overflow-y-auto border-r border-[#242A35] bg-[#0B0D12]">
            <div className="sticky top-0 z-20 flex items-center justify-between border-b border-[#242A35] bg-[#0B0D12] px-3 py-3 text-xs font-medium text-[#8B93A1]">
              <div className="flex items-center gap-1.5">
                <span>Run History</span>
                <span className="font-mono text-[11px] text-[#697386]">({runs.length})</span>
              </div>
              <button
                type="button"
                disabled={isRunning}
                onClick={() => {
                  setActiveRun(null);
                  setQuestion("");
                }}
                className={`flex items-center gap-1 rounded-md px-2 py-1 text-[11px] font-medium transition-colors duration-150 cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 ${
                  activeRun === null
                    ? "border border-[#343D4C] bg-[#191E28] text-[#F5F6F8]"
                    : "border border-transparent text-[#8B93A1] hover:border-[#343D4C] hover:bg-[#191E28] hover:text-[#F5F6F8]"
                }`}
                title="Open new empty conversation"
              >
                <Plus className="h-3 w-3" />
                <span>New Chat</span>
              </button>
            </div>

            <div className="p-3">
            {isLoading ? (
              <p className="text-xs text-[#8B93A1]">Loading…</p>
            ) : runs.length === 0 ? (
              <p className="text-xs leading-relaxed text-[#8B93A1]">
                No test runs yet. Enter a customer query below to test AI before enabling for live users.
              </p>
            ) : (
              <div className="space-y-1.5">
                {runs.map((item) => (
                  <button
                    key={item.id}
                    disabled={isRunning}
                    onClick={() => {
                      setActiveRun(item);
                      setQuestion("");
                      if (item.request.prompt_version_id) {
                        setPromptVersionId(item.request.prompt_version_id);
                      }
                      if (item.request.policy_version_id) {
                        setPolicyVersionId(item.request.policy_version_id);
                      }
                    }}
                    className={`w-full rounded-lg border p-2.5 text-left transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] disabled:cursor-not-allowed disabled:opacity-60 ${
                      activeRun?.id === item.id
                        ? "border-[#DCE6F2]/40 bg-[#191E28] text-[#F5F6F8] ring-1 ring-[#DCE6F2]/30 font-medium"
                        : "border-transparent text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
                    }`}
                  >
                    <div className="flex justify-between gap-2">
                      <span className="line-clamp-2 text-xs font-medium">
                        {item.request.question}
                      </span>
                      <span
                        className={`h-2 w-2 shrink-0 rounded-full mt-1 ${
                          item.result.outcome === "ANSWER"
                            ? "bg-emerald-400"
                            : item.result.outcome === "HANDOFF"
                            ? "bg-amber-400"
                            : "bg-rose-400"
                        }`}
                      />
                    </div>
                    <div className="mt-2 text-[11px] text-[#8B93A1]">
                      {new Date(item.created_at).toLocaleString("vi-VN")}
                    </div>
                  </button>
                ))}
              </div>
            )}
            </div>
          </aside>

          {/* Middle: Conversation Workspace */}
          <main className="flex min-h-0 flex-col overflow-hidden bg-[#0B0D12]">
            {/* Controls Bar */}
            <div className="flex shrink-0 items-center gap-2 border-b border-[#242A35] bg-[#141820]/60 px-3 py-2.5 overflow-x-auto no-scrollbar whitespace-nowrap">
              <select
                value={promptVersionId}
                onChange={(event) => setPromptVersionId(event.target.value)}
                className="h-8 max-w-[200px] truncate rounded-lg border border-[#242A35] bg-[#141820] px-2.5 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] shrink-0"
              >
                <option value="">Active prompt version</option>
                {promptVersions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {versionLabel(item)}
                  </option>
                ))}
              </select>

              <select
                value={policyVersionId}
                onChange={(event) => setPolicyVersionId(event.target.value)}
                className="h-8 max-w-[200px] truncate rounded-lg border border-[#242A35] bg-[#141820] px-2.5 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] shrink-0"
              >
                <option value="">Active policy version</option>
                {policyVersions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {versionLabel(item)}
                  </option>
                ))}
              </select>

              {activeRun && (
                <div className="flex h-8 items-center gap-1.5 rounded-lg border border-[#343D4C] bg-[#141820] px-2.5 text-xs text-[#DCE6F2] shrink-0">
                  <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 shrink-0" />
                  <span>Continuing conversation</span>
                  <button
                    type="button"
                    onClick={() => {
                      setActiveRun(null);
                      setQuestion("");
                    }}
                    className="ml-0.5 rounded p-0.5 text-[#8B93A1] transition-colors hover:bg-[#242A35] hover:text-[#F5F6F8] cursor-pointer"
                    title="Start new conversation"
                  >
                    <X className="h-3 w-3" />
                  </button>
                </div>
              )}
            </div>

            {/* Messages Area */}
            <div className="min-h-0 flex-1 overflow-y-auto p-5">
              <div className="space-y-4">
                {(activeRun?.request.messages?.length
                  ? activeRun.request.messages
                  : activeRun ? [{ role: "USER" as const, content: activeRun.request.question }] : []
                ).map((message, index) => message.role === "USER" ? (
                  <div key={`${message.role}-${index}`} className="ml-auto max-w-[85%] rounded-2xl bg-[#DCE6F2] px-4 py-2.5 text-xs font-medium text-[#0B0D12]">
                    {message.content}
                  </div>
                ) : (
                  <div key={`${message.role}-${index}`} className="max-w-[90%] rounded-2xl border border-[#242A35] bg-[#141820] p-4 text-xs leading-relaxed text-[#F5F6F8]">
                    <div className="mb-1 text-[10px] font-semibold text-[#8B93A1]">Fin AI · Previous turn</div>
                    {message.content}
                  </div>
                ))}

                {result ? (
                  <div className="max-w-[90%]">
                    <div className="mb-2 flex items-center gap-2 text-[11px] text-[#8B93A1]">
                      <Bot className="h-4 w-4 text-[#DCE6F2]" />
                      <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
                      <span className={`rounded-md border px-2 py-0.5 text-[10px] font-semibold ${statusClass[result.outcome]}`}>
                        {result.outcome}
                      </span>
                    </div>
                    <div className="whitespace-pre-wrap rounded-2xl border border-[#242A35] bg-[#141820] p-4 text-xs leading-relaxed text-[#F5F6F8]">
                      {result.answer || result.reason || "Agent did not produce an answer."}
                    </div>
                    <KnowledgeMediaGallery
                      media={(result.media ?? []).map((item) => ({
                        assetId: item.asset_id,
                        url: item.url,
                        contentType: item.content_type,
                        label: item.label ?? undefined,
                        pageNumber: item.page_number,
                      }))}
                      sentAt={activeRun?.created_at}
                    />
                  </div>
                ) : null}

                {pendingQuestion ? (
                  <>
                    <div className="ml-auto max-w-[85%] rounded-2xl bg-[#DCE6F2] px-4 py-2.5 text-xs font-medium text-[#0B0D12]">
                      {pendingQuestion}
                    </div>
                    <div className="max-w-[90%]" role="status" aria-live="polite">
                      <div className="mb-2 flex items-center gap-2 text-[11px] text-[#8B93A1]">
                        <Bot className="h-4 w-4 text-[#DCE6F2]" />
                        <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
                        <span>Processing test...</span>
                      </div>
                      <div className="flex w-fit items-center gap-1.5 rounded-2xl border border-[#242A35] bg-[#141820] px-4 py-3">
                        {[0, 1, 2].map((dot) => (
                          <span
                            key={dot}
                            className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#8B93A1] motion-reduce:animate-none"
                            style={{ animationDelay: `${dot * 160}ms` }}
                          />
                        ))}
                      </div>
                    </div>
                  </>
                ) : !result ? (
                  <div className="mx-auto mt-20 max-w-sm text-center">
                    <FlaskConical className="mx-auto h-8 w-8 text-[#DCE6F2]" />
                    <h2 className="mt-3 text-sm font-semibold text-[#F5F6F8]">New Conversation</h2>
                    <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                      Enter a customer question below to test the AI pipeline in the Sandbox environment.
                    </p>
                  </div>
                ) : null}
              </div>
            </div>

            {/* Input Bar */}
            <div className="shrink-0 border-t border-[#242A35] bg-[#0B0D12] p-3">
              <div className="flex gap-2 rounded-xl border border-[#242A35] bg-[#141820] p-1.5 focus-within:border-[#DCE6F2]/60 focus-within:ring-1 focus-within:ring-[#DCE6F2]/30 transition-colors duration-150 ease-out">
                <textarea
                  value={question}
                  onChange={(event) => setQuestion(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === "Enter" && !event.shiftKey) {
                      event.preventDefault();
                      void run();
                    }
                  }}
                  rows={2}
                  className="flex-1 resize-none bg-transparent px-3 py-1 text-xs text-[#F5F6F8] outline-none placeholder:text-[#8B93A1]"
                  placeholder={
                    activeRun
                      ? "Type the next question in this conversation…"
                      : "Type a customer question to test…"
                  }
                />
                <button
                  onClick={() => void run()}
                  disabled={!question.trim() || isRunning}
                  className="flex h-8 w-8 self-end items-center justify-center rounded-lg bg-[#DCE6F2] text-[#0B0D12] hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  aria-label="Run test"
                >
                  {isRunning ? <span className="text-xs">…</span> : <Play className="h-3.5 w-3.5 fill-current" />}
                </button>
              </div>
            </div>
          </main>

          {/* Right: business-friendly answer checks */}
          <aside className="no-scrollbar overflow-y-auto bg-[#0B0D12] p-4 border-l border-[#242A35]">
            <h2 className="border-b border-[#242A35] pb-3 text-xs font-semibold text-[#F5F6F8]">
              Why the AI answered this way
            </h2>

            {result ? (
              <div className="space-y-4 pt-4">
                <section>
                  <div className="text-xs font-medium text-[#8B93A1]">Knowledge check</div>
                  <div className={`mt-2 rounded-lg border p-3 ${result.safe_chunk_count ? "border-emerald-500/20 bg-emerald-500/[0.06]" : "border-amber-500/20 bg-amber-500/[0.06]"}`}>
                    <div className="flex items-start gap-2">
                      {result.safe_chunk_count
                        ? <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                        : <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-400" />}
                      <div>
                        <p className="text-xs font-medium text-[#F5F6F8]">
                          {result.safe_chunk_count
                            ? `${result.safe_chunk_count} relevant section${result.safe_chunk_count === 1 ? "" : "s"} supported this answer`
                            : "No approved knowledge supported this answer"}
                        </p>
                        <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">
                          Checked {result.retrieved_count} section{result.retrieved_count === 1 ? "" : "s"} across {citationGroups.length} source{citationGroups.length === 1 ? "" : "s"}.
                        </p>
                      </div>
                    </div>
                  </div>
                </section>

                <section>
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">Business rules</div>
                  {appliedPolicyDecisions.length ? (
                    <div className="space-y-2">
                      {appliedPolicyDecisions.map((decision) => (
                        <div key={`${decision.stage}-${decision.matched_rule_code ?? decision.action}`} className="rounded-lg border border-amber-500/20 bg-amber-500/[0.06] p-3">
                          <div className="flex items-start justify-between gap-3">
                            <div className="min-w-0">
                              <p className="truncate text-xs font-medium text-[#F5F6F8]">
                                {decision.matched_rule_name || decision.matched_rule_code || "Business policy"}
                              </p>
                              <p className="mt-1 text-[10px] text-[#AEB6C4]">{customerPolicyActionLabels[decision.action]}</p>
                              {decision.matched_phrase && (
                                <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">Matched phrase: &ldquo;{decision.matched_phrase}&rdquo;</p>
                              )}
                            </div>
                            {onOpenPolicies && (
                              <button type="button" onClick={onOpenPolicies} className="shrink-0 text-[10px] font-medium text-[#AAA8FF] hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]">
                                View policies
                              </button>
                            )}
                          </div>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <div className="flex items-start gap-2 rounded-lg border border-[#242A35] bg-[#141820] p-3">
                      <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                      <div>
                        <p className="text-xs font-medium text-[#F5F6F8]">No policy changed this answer</p>
                        <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">The AI was allowed to continue normally.</p>
                      </div>
                    </div>
                  )}
                </section>

                <section>
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">Sources used</div>
                  <div className="space-y-2">
                    {citationGroups.length ? (
                      citationGroups.map((group) => (
                        <div key={group.key} className="rounded-lg border border-[#242A35] bg-[#141820] p-3">
                          <div className="flex gap-2">
                            <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#DCE6F2]" />
                            <div className="min-w-0">
                              <p className="truncate text-xs font-semibold text-[#F5F6F8]">{group.title}</p>
                              <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">
                                {group.pages.length ? `Page${group.pages.length === 1 ? "" : "s"} ${group.pages.join(", ")}` : "Document source"}
                                {` · ${group.citations.length} supporting section${group.citations.length === 1 ? "" : "s"}`}
                              </p>
                              {group.logicalContentId && activeRun && (
                                <KnowledgeDocumentLinks
                                  contentId={group.logicalContentId}
                                  returnTo={`/dashboard/ai-agent?tab=test&runId=${encodeURIComponent(activeRun.id)}`}
                                  title={group.title}
                                />
                              )}
                            </div>
                          </div>
                          <details className="mt-2 border-t border-[#242A35] pt-2 text-[10px] text-[#8B93A1]">
                            <summary className="cursor-pointer select-none font-medium text-[#AEB6C4]">Show supporting excerpts</summary>
                            <div className="mt-2 space-y-2">
                              {group.citations.map((citation) => (
                                <div key={citation.chunk_id} className="rounded-md bg-[#0B0D12] p-2">
                                  {(citation.section_title || citation.page_number != null) && (
                                    <p className="mb-1 text-[9px] font-medium text-[#697386]">
                                      {[citation.section_title, citation.page_number != null ? `Page ${citation.page_number}` : null].filter(Boolean).join(" · ")}
                                    </p>
                                  )}
                                  <p className="line-clamp-4 leading-4">{citation.content_preview}</p>
                                </div>
                              ))}
                            </div>
                          </details>
                        </div>
                      ))
                    ) : (
                      <p className="rounded-lg border border-[#242A35] bg-[#141820] p-3 text-xs text-[#8B93A1]">No source document was cited.</p>
                    )}
                  </div>
                </section>

                <details className="rounded-lg border border-[#242A35] bg-[#10131A] p-3 text-[10px] text-[#8B93A1]">
                  <summary className="cursor-pointer select-none font-medium text-[#AEB6C4]">Technical details</summary>
                  <div className="mt-3 space-y-2">
                    <p>{result.retrieved_count} chunks retrieved · {result.safe_chunk_count} safe chunks</p>
                    {(result.policy_decisions ?? []).map((decision) => (
                      <div key={`technical-${decision.stage}-${decision.matched_rule_code ?? decision.action}`} className="flex items-start justify-between gap-2">
                        <span>{policyStageLabels[decision.stage]}</span>
                        <span className="text-right text-[#DCE6F2]">{policyActionLabels[decision.action]}</span>
                      </div>
                    ))}
                  </div>
                </details>

                <section className="border-t border-[#242A35] pt-3">
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                    Was this answer correct?
                  </div>
                  <div className="grid grid-cols-3 gap-1.5">
                    <button
                      onClick={() => void setFeedback("CORRECT")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "CORRECT"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-emerald-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "CORRECT" ? "border-emerald-400 bg-emerald-500/25 ring-1 ring-emerald-400/40" : "border-emerald-500/30 bg-emerald-500/10 hover:bg-emerald-500/20"}`}
                    >
                      {feedbackSaving === "CORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <Check className="mr-1 inline h-3 w-3" />}
                      Yes
                    </button>
                    <button
                      onClick={() => void setFeedback("NEEDS_REVIEW")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "NEEDS_REVIEW"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-amber-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "NEEDS_REVIEW" ? "border-amber-400 bg-amber-500/25 ring-1 ring-amber-400/40" : "border-amber-500/30 bg-amber-500/10 hover:bg-amber-500/20"}`}
                    >
                      {feedbackSaving === "NEEDS_REVIEW" && <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" />}
                      Needs review
                    </button>
                    <button
                      onClick={() => void setFeedback("INCORRECT")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "INCORRECT"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-rose-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "INCORRECT" ? "border-rose-400 bg-rose-500/25 ring-1 ring-rose-400/40" : "border-rose-500/30 bg-rose-500/10 hover:bg-rose-500/20"}`}
                    >
                      {feedbackSaving === "INCORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <X className="mr-1 inline h-3 w-3" />}
                      No
                    </button>
                  </div>
                  {activeRun?.feedback && (
                    <p className="mt-2 flex items-center gap-1.5 text-[10px] text-[#8B93A1]" role="status">
                      <Check className="h-3 w-3 text-emerald-400" />
                      Review saved. You can change it at any time.
                    </p>
                  )}
                  <button
                    onClick={() => void createGoldenCase()}
                    disabled={activeRun?.feedback !== "CORRECT" || goldenCreating || Boolean(activeGoldenCase)}
                    className="mt-3 flex h-9 w-full items-center justify-center gap-2 rounded-lg border border-[#242A35] bg-[#141820] text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    {goldenCreating && <RefreshCw className="h-3 w-3 animate-spin" />}
                    {goldenCreating ? "Saving test case…" : activeGoldenCase ? "Saved as a test case" : "Save as test case"}
                  </button>
                  {activeRun?.feedback !== "CORRECT" && (
                    <p className="mt-1.5 text-[10px] leading-4 text-[#697386]">Select &ldquo;Yes&rdquo; to save this response as an expected test answer.</p>
                  )}
                </section>
              </div>
            ) : (
              <p className="pt-4 text-xs leading-relaxed text-[#8B93A1]">
                Ask a question to see which business rules and knowledge sources shaped the answer.
              </p>
            )}
          </aside>
        </div>
      )}
    </div>
  );
}
