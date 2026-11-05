"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowRight, Bot, BookCheck, Check, FileText, FlaskConical, GitCompare, History, Play, Plus, RefreshCw, Sparkles, X } from "lucide-react";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { ApiError } from "@/services/api";
import { KnowledgeMediaGallery } from "@/components/media/knowledge-media-gallery";
import { membershipService, type Teammate } from "@/services/membership.service";
import {
  finAiKnowledgeGenerationService,
  type KnowledgeGeneration,
} from "@/services/fin-ai-knowledge-generation.service";
import {
  finAiTestLabService,
  type TestLabFeedback,
  type TestLabResult,
  type TestLabRunRecord,
  type VersionOption,
  type GoldenCase,
  type GoldenSuiteSummary,
  type GoldenSuiteRun,
  type GoldenSuiteBaseline,
  type GoldenSuiteBaselineAudit,
  type GoldenCaseCategory,
  type GoldenCaseSeverity,
  type GoldenPolicyExpectation,
  type GoldenJudgeEvaluation,
  type JudgeCalibration,
  type PolicyAssertionAction,
  type PolicyAssertionStage,
  type GoldenMessage,
} from "@/services/fin-ai-test-lab.service";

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

function versionLabel(value: VersionOption) {
  return `v${value.version} · ${value.status.toLowerCase()}`;
}

function judgeAverage(judge: GoldenJudgeEvaluation) {
  const scores = [judge.correctness, judge.groundedness, judge.relevance, judge.policy_compliance]
    .filter((value): value is number => typeof value === "number");
  return scores.length ? scores.reduce((total, value) => total + value, 0) / scores.length : null;
}

const JUDGE_MIN_REVIEW_SAMPLES = 30;
const JUDGE_RECOMMENDED_REVIEW_SAMPLES = 50;
const JUDGE_TARGET_AGREEMENT = 0.85;

function JudgeCalibrationPanel({
  calibration,
  loading,
  onRefresh,
}: {
  calibration: JudgeCalibration | null;
  loading: boolean;
  onRefresh: () => void;
}) {
  const reviewed = calibration?.reviewed ?? 0;
  const agreementRate = calibration?.agreementRate ?? 0;
  const hasMinimumSample = reviewed >= JUDGE_MIN_REVIEW_SAMPLES;
  const meetsAgreementTarget = agreementRate >= JUDGE_TARGET_AGREEMENT;
  const sampleProgress = Math.min(100, (reviewed / JUDGE_RECOMMENDED_REVIEW_SAMPLES) * 100);
  const status = reviewed === 0
    ? { label: "No calibration data", tone: "text-[#B5BBC5] border-[#394150] bg-[#202631]" }
    : !hasMinimumSample
      ? { label: "Collecting evidence", tone: "text-amber-300 border-amber-500/30 bg-amber-500/10" }
      : !meetsAgreementTarget
        ? { label: "Needs review", tone: "text-rose-300 border-rose-500/30 bg-rose-500/10" }
        : { label: "Ready for release review", tone: "text-emerald-300 border-emerald-500/30 bg-emerald-500/10" };

  return (
    <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
      <div className="flex flex-wrap items-start justify-between gap-3 border-b border-[#242A35] px-5 py-4">
        <div className="flex items-start gap-3">
          <div className="mt-0.5 rounded-lg border border-sky-400/20 bg-sky-400/10 p-2 text-sky-300">
            <Sparkles className="h-4 w-4" />
          </div>
          <div>
            <h3 className="text-sm font-semibold text-[#F5F6F8]">Judge calibration</h3>
            <p className="mt-1 max-w-2xl text-xs leading-5 text-[#8B93A1]">
              Compare independent AI reviews with Owner and Admin decisions before using the Judge in a release gate.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <span className={`rounded-md border px-2 py-1 text-[10px] font-semibold ${status.tone}`}>
            {status.label}
          </span>
          <button
            type="button"
            onClick={onRefresh}
            disabled={loading}
            aria-label="Refresh Judge calibration"
            className="rounded-md border border-[#343D4C] p-1.5 text-[#8B93A1] hover:text-[#F5F6F8] disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          </button>
        </div>
      </div>

      <div className="grid lg:grid-cols-[minmax(0,1fr)_320px]">
        <div className="p-5">
          <div className="flex items-end justify-between gap-4">
            <div>
              <div className="text-3xl font-semibold tracking-tight text-[#F5F6F8]">
                {reviewed ? `${Math.round(agreementRate * 100)}%` : "—"}
              </div>
              <div className="mt-1 text-xs text-[#8B93A1]">Human agreement with the Judge</div>
            </div>
            <div className="text-right text-[10px] leading-4 text-[#697386]">
              <div>Target {Math.round(JUDGE_TARGET_AGREEMENT * 100)}%</div>
              <div>{reviewed}/{JUDGE_MIN_REVIEW_SAMPLES} minimum reviews</div>
            </div>
          </div>
          <div className="mt-4 h-2 overflow-hidden rounded-full bg-[#242A35]" aria-label={`Judge agreement ${Math.round(agreementRate * 100)}%`}>
            <div
              className={`h-full rounded-full ${meetsAgreementTarget ? "bg-emerald-400" : "bg-sky-400"}`}
              style={{ width: `${Math.min(100, agreementRate * 100)}%` }}
            />
          </div>
          <div className="mt-5 grid grid-cols-3 divide-x divide-[#242A35] border-t border-[#242A35] pt-4">
            {[
              ["Reviewed", reviewed],
              ["Agree", calibration?.agreed ?? 0],
              ["Disagree", calibration?.disagreed ?? 0],
            ].map(([label, value]) => (
              <div key={label} className="px-3 first:pl-0 last:pr-0">
                <div className="text-lg font-semibold text-[#F5F6F8]">{value}</div>
                <div className="mt-0.5 text-[10px] text-[#8B93A1]">{label}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="border-t border-[#242A35] bg-[#10141B] p-5 lg:border-l lg:border-t-0">
          <div className="flex items-center justify-between text-[11px]">
            <span className="font-semibold text-[#DCE6F2]">Evidence collected</span>
            <span className="text-[#8B93A1]">{reviewed}/{JUDGE_RECOMMENDED_REVIEW_SAMPLES}</span>
          </div>
          <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-[#242A35]">
            <div className="h-full rounded-full bg-[#8582EA]" style={{ width: `${sampleProgress}%` }} />
          </div>
          <p className="mt-4 text-[11px] leading-5 text-[#8B93A1]">
            {reviewed === 0
              ? "Open an Independent review on a completed case, then choose Agree or Disagree to start calibration."
              : !hasMinimumSample
                ? `Review ${JUDGE_MIN_REVIEW_SAMPLES - reviewed} more result${JUDGE_MIN_REVIEW_SAMPLES - reviewed === 1 ? "" : "s"} before assessing reliability. Fifty reviews are recommended.`
                : !meetsAgreementTarget
                  ? "The sample is large enough, but agreement remains below the recommended threshold. Review disagreements before enforcement."
                  : "The evidence meets the initial sample and agreement targets. Enabling enforcement still requires an explicit release decision."}
          </p>
          <p className="mt-3 border-t border-[#242A35] pt-3 text-[10px] leading-4 text-amber-300">
            Judge results remain advisory and do not currently change Golden Suite pass or fail status.
          </p>
        </div>
      </div>
    </section>
  );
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

function shortId(value?: string | null) {
  return value ? value.slice(0, 8) : "None";
}

function BaselineHistoryLedger() {
  const tenantId = useActiveWorkspace();
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<GoldenSuiteBaselineAudit[]>([]);
  const [actors, setActors] = useState<Record<string, Teammate>>({});
  const [loading, setLoading] = useState(false);
  const [loaded, setLoaded] = useState(false);

  const loadHistory = useCallback(async () => {
    setLoading(true);
    try {
      const history = await finAiTestLabService.goldenBaselineHistory();
      setItems(history);
      if (tenantId) {
        try {
          const teammates = await membershipService.resolveTeammates(
            tenantId,
            history.map((item) => item.changedBy),
          );
          const resolved: Record<string, Teammate> = {};
          teammates.forEach((teammate) => {
            [teammate.id, teammate.agentId, teammate.userId].filter(Boolean).forEach((id) => {
              resolved[id as string] = teammate;
            });
          });
          setActors(resolved);
        } catch {
          setActors({});
        }
      }
      setLoaded(true);
    } catch {
      toast.error("Could not load baseline history.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    if (open && !loaded) void loadHistory();
  }, [loadHistory, loaded, open]);

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="inline-flex h-7 items-center gap-1.5 rounded-md border border-[#343D4C] px-2 text-[10px] font-medium text-[#B5BBC5] hover:border-[#596273] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
      >
        <History className="h-3 w-3" />
        View history
      </button>

      {open && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/60" role="dialog" aria-modal="true" aria-labelledby="baseline-history-title">
          <button className="min-w-0 flex-1 cursor-default" aria-label="Close baseline history" onClick={() => setOpen(false)} />
          <aside className="flex h-full w-full max-w-lg flex-col border-l border-[#343D4C] bg-[#10141B] shadow-2xl">
            <header className="flex items-start justify-between gap-4 border-b border-[#242A35] px-5 py-5">
              <div>
                <h2 id="baseline-history-title" className="text-base font-semibold text-[#F5F6F8]">Baseline history</h2>
                <p className="mt-1 max-w-sm text-xs leading-5 text-[#8B93A1]">
                  Owner approvals that changed the quality standard used by release checks. Latest 50 changes are shown.
                </p>
              </div>
              <button onClick={() => setOpen(false)} className="rounded-md p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]" aria-label="Close">
                <X className="h-4 w-4" />
              </button>
            </header>

            <div className="flex items-center justify-between border-b border-[#242A35] px-5 py-3">
              <span className="text-[11px] text-[#8B93A1]">{items.length} recorded change{items.length === 1 ? "" : "s"}</span>
              <button
                onClick={() => void loadHistory()}
                disabled={loading}
                className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#B8B6FF] disabled:opacity-50"
              >
                <RefreshCw className={`h-3 w-3 ${loading ? "animate-spin" : ""}`} /> Refresh
              </button>
            </div>

            <div className="min-h-0 flex-1 overflow-y-auto px-5 py-5">
              {loading && items.length === 0 ? (
                <p className="py-12 text-center text-xs text-[#8B93A1]">Loading baseline history…</p>
              ) : items.length === 0 ? (
                <div className="border-l-2 border-[#343D4C] py-2 pl-4">
                  <p className="text-sm font-medium text-[#F5F6F8]">No baseline has been approved</p>
                  <p className="mt-1 text-xs leading-5 text-[#8B93A1]">A history entry appears after an Owner approves the first passing suite.</p>
                </div>
              ) : (
                <ol className="relative ml-1 border-l border-[#343D4C]">
                  {items.map((item, index) => {
                    const replaced = Boolean(item.previousBaselineId);
                    const oldTolerance = item.previousTolerance?.quality_pass_rate;
                    const newTolerance = item.newTolerance.quality_pass_rate;
                    const actor = actors[item.changedBy];
                    const actorName = actor?.name || `Member ${shortId(item.changedBy)}`;
                    const initials = actorName
                      .split(/\s+/)
                      .filter(Boolean)
                      .slice(0, 2)
                      .map((part) => part[0]?.toUpperCase())
                      .join("") || "?";
                    return (
                      <li key={item.id} className="relative pb-7 pl-6 last:pb-1">
                        <span className={`absolute -left-[5px] top-1 h-2.5 w-2.5 rounded-full border-2 border-[#10141B] ${index === 0 ? "bg-[#8582EA]" : "bg-[#596273]"}`} />
                        <div className="flex flex-wrap items-start justify-between gap-2">
                          <div>
                            <p className="text-xs font-semibold text-[#F5F6F8]">{replaced ? "Baseline replaced" : "Initial baseline approved"}</p>
                            <p className="mt-1 text-[10px] text-[#8B93A1]">{new Date(item.changedAt).toLocaleString("vi-VN")}</p>
                          </div>
                          {index === 0 && <span className="rounded border border-[#8582EA]/30 bg-[#8582EA]/10 px-1.5 py-0.5 text-[9px] font-semibold text-[#B8B6FF]">LATEST</span>}
                        </div>

                        <div className="mt-3 flex items-center gap-2" title={`Actor ID: ${item.changedBy}`}>
                          <span className="flex h-7 w-7 shrink-0 items-center justify-center overflow-hidden rounded-full border border-[#343D4C] bg-[#242A35] text-[9px] font-semibold text-[#DCE6F2]">
                            {actor?.avatarUrl ? (
                              <img src={actor.avatarUrl} alt="" className="h-full w-full object-cover" />
                            ) : initials}
                          </span>
                          <div className="min-w-0">
                            <p className="truncate text-xs font-medium text-[#D6DAE1]">{actorName}</p>
                            <p className="truncate text-[9px] text-[#6F7887]">{actor?.email || `ID ${shortId(item.changedBy)}`}</p>
                          </div>
                        </div>

                        <div className="mt-3 flex items-center gap-2 text-[10px] text-[#B5BBC5]">
                          {replaced && (
                            <>
                              <span className="rounded bg-[#191E28] px-2 py-1">Run {shortId(item.previousRunId)}</span>
                              <ArrowRight className="h-3 w-3 text-[#596273]" />
                            </>
                          )}
                          <span className="rounded bg-[#191E28] px-2 py-1">Run {shortId(item.newRunId)}</span>
                        </div>

                        <p className="mt-3 text-xs leading-5 text-[#D6DAE1]">
                          {item.reason || (replaced ? "No replacement reason was recorded." : "First approved release benchmark.")}
                        </p>
                        <p className="mt-2 text-[10px] text-[#8B93A1]">
                          Accepted quality drop: {oldTolerance == null ? "—" : `${(oldTolerance * 100).toFixed(1)}%`}
                          <span className="px-1.5">→</span>{(newTolerance * 100).toFixed(1)}%
                        </p>
                      </li>
                    );
                  })}
                </ol>
              )}
            </div>
          </aside>
        </div>
      )}
    </>
  );
}

function GoldenSuiteView({
  cases, summary, suiteRun, loading, running, hasMore, approvingId, metadataSavingId,
  baseline, baselineSaving, canApproveBaseline,
  canManageCases, caseStatusSavingId,
  baselineTolerancePercent,
  baselineReason,
  judgeCalibration, judgeCalibrationLoading,
  promptVersions, policyVersions, knowledgeGenerations,
  candidatePromptId, candidatePolicyId, candidateKnowledgeId,
  onApprove, onUpdate, onLoadMore, onRun, onCancel, onSetBaseline,
  onCandidatePromptChange, onCandidatePolicyChange, onCandidateKnowledgeChange,
  onBaselineToleranceChange,
  onBaselineReasonChange,
  onReturnToDraft, onArchive, onJudgeReview, onRefreshJudgeCalibration,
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
  judgeCalibration: JudgeCalibration | null;
  judgeCalibrationLoading: boolean;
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
  onJudgeReview: (caseId: string, verdict: "AGREE" | "DISAGREE") => Promise<void>;
  onRefreshJudgeCalibration: () => void;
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
                <h2 className="text-base font-semibold text-[#F5F6F8]">Release evaluation suite</h2>
                <p className="mt-1 max-w-2xl text-xs leading-5 text-[#8B93A1]">
                  Golden Cases are reviewed examples that define expected AI behavior. Drafts never affect a release until an Owner or Admin approves them.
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
                    {baselineSaving ? "Approving baseline..." : "Set as baseline"}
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
                  <Play className="h-3.5 w-3.5 fill-current" /> Run approved suite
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
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.recall_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Ground truth recalled</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.mrr_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Reciprocal rank (MRR)</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.ndcg_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Ranking quality (nDCG)</div></div>
                </div>
              </div>
              <div className="border-t border-[#242A35] pt-4 lg:border-l lg:border-t-0 lg:pl-5 lg:pt-0">
                <h3 className="text-xs font-semibold text-[#F5F6F8]">Release quality gate</h3>
                <div className="mt-3 space-y-2 text-xs">
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Critical cases</span><span className="text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</span></div>
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Quality pass rate</span><span className="text-[#F5F6F8]">{Math.round(suiteRun.gate.quality_pass_rate * 100)}% / required {Math.round(suiteRun.gate.quality_min_pass_rate * 100)}%</span></div>
                </div>
                {suiteRun.gate.violations.length > 0 && <ul className="mt-3 space-y-1 text-[11px] leading-4 text-amber-300">{suiteRun.gate.violations.map((item) => <li key={item}>{item}</li>)}</ul>}
                <div className="mt-4 border-t border-[#242A35] pt-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] font-semibold text-[#F5F6F8]">Approved baseline</span>
                    <div className="flex items-center gap-2">
                      {currentIsBaseline && <span className="rounded border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.5 text-[9px] font-semibold text-emerald-300">CURRENT</span>}
                      <BaselineHistoryLedger />
                    </div>
                  </div>
                  {baseline ? (
                    <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">
                      Approved {new Date(baseline.approvedAt).toLocaleString("vi-VN")} by {baseline.approvedBy}. Maximum metric drop: {Math.round(baseline.tolerance.recall_at_k * 100)}%.
                    </p>
                  ) : (
                    <p className="mt-1 text-[10px] leading-4 text-amber-300">No Owner-approved baseline. Live release remains blocked.</p>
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

        {canManageCases && (
          <JudgeCalibrationPanel
            calibration={judgeCalibration}
            loading={judgeCalibrationLoading}
            onRefresh={onRefreshJudgeCalibration}
          />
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
                          const judge = runByCase.get(item.id)!.judge!;
                          const average = judgeAverage(judge);
                          const expanded = judgeDetailId === item.id;
                          const tone = judge.status === "PASSED"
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
                                Independent review
                                {average != null ? ` ${Math.round(average * 100)}%` : ` ${judge.status.toLowerCase()}`}
                                <span className="rounded border border-[#343D4C] px-1 py-0.5 text-[8px] text-[#8B93A1]">Advisory</span>
                              </button>
                              {expanded && (
                                <div className="mt-2 space-y-1.5 rounded-lg border border-[#242A35] bg-[#0B0D12] p-2 text-[9px]">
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
                                  {judge.status !== "NOT_RUN" && (
                                    <div className="flex items-center justify-between gap-2 border-t border-[#242A35] pt-2">
                                      <span className="text-[8px] text-[#8B93A1]">
                                        {runByCase.get(item.id)?.judgeReview
                                          ? `Reviewed: ${runByCase.get(item.id)?.judgeReview?.verdict.toLowerCase()}`
                                          : "Does this review match your assessment?"}
                                      </span>
                                      <div className="flex gap-1">
                                        <button
                                          type="button"
                                          disabled={judgeReviewSavingId === item.id}
                                          onClick={async () => {
                                            setJudgeReviewSavingId(item.id);
                                            await onJudgeReview(item.id, "AGREE");
                                            setJudgeReviewSavingId(null);
                                          }}
                                          className="rounded border border-emerald-500/25 px-1.5 py-1 text-[8px] text-emerald-300 disabled:opacity-40"
                                        >Agree</button>
                                        <button
                                          type="button"
                                          disabled={judgeReviewSavingId === item.id}
                                          onClick={async () => {
                                            setJudgeReviewSavingId(item.id);
                                            await onJudgeReview(item.id, "DISAGREE");
                                            setJudgeReviewSavingId(null);
                                          }}
                                          className="rounded border border-rose-500/25 px-1.5 py-1 text-[8px] text-rose-300 disabled:opacity-40"
                                        >Disagree</button>
                                      </div>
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

export function TestLabView() {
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
  const [judgeCalibration, setJudgeCalibration] = useState<JudgeCalibration | null>(null);
  const [judgeCalibrationLoading, setJudgeCalibrationLoading] = useState(false);
  const [caseStatusSavingId, setCaseStatusSavingId] = useState<string | null>(null);
  const [suiteStarting, setSuiteStarting] = useState(false);
  const [pageVisible, setPageVisible] = useState(true);
  const suiteRunning = suiteStarting || suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const canApproveBaseline = userRole === "OWNER" || userRole === "SYS_OWNER";
  const canManageCases = ["OWNER", "ADMIN", "SYS_OWNER", "SYS_ADMIN"].includes(userRole ?? "");

  const loadJudgeCalibration = useCallback(async (notifyOnError = true) => {
    if (!canManageCases) return;
    setJudgeCalibrationLoading(true);
    try {
      setJudgeCalibration(await finAiTestLabService.getJudgeCalibration());
    } catch {
      if (notifyOnError) toast.error("Could not load Judge calibration.");
    } finally {
      setJudgeCalibrationLoading(false);
    }
  }, [canManageCases]);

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
      void loadJudgeCalibration(false);
    } catch {
      toast.error("Unable to load Test Lab. Check workspace permissions and AI service connectivity.");
    } finally {
      setIsLoading(false);
    }
  }, [loadJudgeCalibration]);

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
        setActiveRun((current) => (current ? history.find((item) => item.id === current.id) ?? null : null));
        setGoldenCases(goldenPage.items);
        setGoldenCursor(goldenPage.nextCursor ?? null);
        setGoldenHasMore(goldenPage.hasMore);
        setGoldenSummary(summary);
        setSuiteRun(latestRun);
        setBaseline(approvedBaseline);
        void loadJudgeCalibration(false);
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
  }, [loadJudgeCalibration]);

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
    setIsRunning(true);
    try {
      const messages: GoldenMessage[] = activeRun
        ? [
            ...(activeRun.request.messages?.length
              ? activeRun.request.messages
              : [{ role: "USER" as const, content: activeRun.request.question }]),
            ...(activeRun.result.answer
              ? [{ role: "ASSISTANT" as const, content: activeRun.result.answer }]
              : []),
            { role: "USER", content: question.trim() },
          ]
        : [{ role: "USER", content: question.trim() }];
      const response = await finAiTestLabService.run(
        question.trim(),
        messages,
        promptVersionId || undefined,
        policyVersionId || undefined
      );
      const record: TestLabRunRecord = {
        id: response.runId,
        created_at: new Date().toISOString(),
        request: {
          question: question.trim(),
          messages,
          prompt_version_id: promptVersionId || null,
          policy_version_id: policyVersionId || null,
        },
        result: response.result,
      };
      setRuns((current) => [record, ...current]);
      setActiveRun(record);
      setQuestion("");
    } catch (error) {
      if (error instanceof ApiError && error.status === 503) {
        toast.error("AI service is temporarily overloaded. Please try again in a few minutes.");
      } else {
        toast.error("Unable to run sandbox test. Query was not sent to customers.");
      }
    } finally {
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

  const reviewJudge = async (caseId: string, verdict: "AGREE" | "DISAGREE") => {
    if (!suiteRun) return;
    try {
      await finAiTestLabService.submitJudgeReview(suiteRun.id, caseId, verdict);
      const [updatedRun, calibration] = await Promise.all([
        finAiTestLabService.getGoldenSuiteRun(suiteRun.id),
        finAiTestLabService.getJudgeCalibration(),
      ]);
      setSuiteRun(updatedRun);
      setJudgeCalibration(calibration);
      toast.success(verdict === "AGREE"
        ? "Judge review confirmed."
        : "Disagreement recorded for calibration.");
    } catch {
      toast.error("Could not save the Judge review.");
    }
  };

  const result: TestLabResult | null = activeRun?.result ?? null;
  const activeGoldenCase = activeRun
    ? goldenCases.find((item) => item.source_run_id === activeRun.id && item.status !== "ARCHIVED")
    : undefined;

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-[#0B0D12] font-sans text-[#B5BBC5]">
      {/* Top Header */}
      <header className="flex shrink-0 flex-col gap-3 border-b border-[#242A35] bg-[#0B0D12] px-5 py-3.5 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <FlaskConical className="h-4 w-4 text-[#DCE6F2]" />
            <h1 className="text-base font-bold text-[#F5F6F8]">AI Test Lab</h1>
            <span className="rounded-md border border-[#242A35] bg-[#141820] px-2 py-0.5 text-[10px] font-mono text-[#DCE6F2]">
              Sandbox
            </span>
          </div>
          <p className="mt-0.5 text-xs text-[#8B93A1]">
            Run queries on the live pipeline without dispatching messages or modifying customer data.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="flex rounded-lg border border-[#242A35] bg-[#141820] p-1">
            <button
              onClick={() => setSection("sandbox")}
              className={`rounded-md px-3 py-1.5 text-xs transition-colors duration-150 ease-out cursor-pointer ${
                section === "sandbox"
                  ? "bg-[#191E28] text-[#F5F6F8] font-semibold border border-[#343D4C]"
                  : "text-[#8B93A1] hover:text-[#F5F6F8] hover:bg-[#191E28]/60"
              }`}
            >
              Sandbox runs
            </button>
            <button
              onClick={() => setSection("golden")}
              className={`rounded-md px-3 py-1.5 text-xs transition-colors duration-150 ease-out cursor-pointer ${
                section === "golden"
                  ? "bg-[#191E28] text-[#F5F6F8] font-semibold border border-[#343D4C]"
                  : "text-[#8B93A1] hover:text-[#F5F6F8] hover:bg-[#191E28]/60"
              }`}
            >
              Golden suite {goldenSummary ? `(${goldenSummary.total})` : ""}
            </button>
          </div>
          <button
            onClick={() => void load()}
            className="text-xs font-semibold text-[#DCE6F2] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] px-2 py-1 rounded"
          >
            Refresh
          </button>
        </div>
      </header>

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
          judgeCalibration={judgeCalibration}
          judgeCalibrationLoading={judgeCalibrationLoading}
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
          onRefreshJudgeCalibration={() => void loadJudgeCalibration()}
        />
      ) : (
        <div className="grid min-h-0 flex-1 divide-y divide-[#242A35] overflow-hidden xl:grid-cols-[260px_minmax(0,1fr)_320px] xl:divide-x xl:divide-y-0">
          {/* Left: Run History */}
          <aside className="no-scrollbar overflow-y-auto bg-[#0B0D12] p-3 border-r border-[#242A35]">
            <div className="mb-2 flex items-center justify-between text-xs font-medium text-[#8B93A1]">
              <div className="flex items-center gap-1.5">
                <span>Run History</span>
                <span className="font-mono text-[11px] text-[#697386]">({runs.length})</span>
              </div>
              <button
                type="button"
                onClick={() => {
                  setActiveRun(null);
                  setQuestion("");
                }}
                className={`flex items-center gap-1 rounded-md px-2 py-1 text-[11px] font-medium transition-colors duration-150 cursor-pointer ${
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

            {isLoading ? (
              <p className="p-3 text-xs text-[#8B93A1]">Loading…</p>
            ) : runs.length === 0 ? (
              <p className="p-3 text-xs leading-relaxed text-[#8B93A1]">
                No test runs yet. Enter a customer query below to test AI before enabling for live users.
              </p>
            ) : (
              <div className="space-y-1.5">
                {runs.map((item) => (
                  <button
                    key={item.id}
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
                    className={`w-full rounded-lg border p-2.5 text-left transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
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
                ) : (
                  <div className="mx-auto mt-20 max-w-sm text-center">
                    <FlaskConical className="mx-auto h-8 w-8 text-[#DCE6F2]" />
                    <h2 className="mt-3 text-sm font-semibold text-[#F5F6F8]">New Conversation</h2>
                    <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                      Enter a customer question below to test the AI pipeline in the Sandbox environment.
                    </p>
                  </div>
                )}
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

          {/* Right: Evaluation Inspector */}
          <aside className="no-scrollbar overflow-y-auto bg-[#0B0D12] p-4 border-l border-[#242A35]">
            <h2 className="border-b border-[#242A35] pb-3 text-xs font-semibold text-[#F5F6F8]">
              Evaluation Inspector
            </h2>

            {result ? (
              <div className="space-y-4 pt-4">
                <section>
                  <div className="text-xs font-medium text-[#8B93A1]">Retrieval</div>
                  <div className="mt-2 grid grid-cols-2 gap-2">
                    <div className="rounded-lg border border-[#242A35] bg-[#141820] p-2.5 text-xs">
                      <b className="text-[#F5F6F8] font-bold text-sm">{result.retrieved_count}</b>
                      <p className="mt-0.5 text-[11px] text-[#8B93A1]">chunks retrieved</p>
                    </div>
                    <div className="rounded-lg border border-[#242A35] bg-[#141820] p-2.5 text-xs">
                      <b className="text-[#F5F6F8] font-bold text-sm">{result.safe_chunk_count}</b>
                      <p className="mt-0.5 text-[11px] text-[#8B93A1]">safe chunks</p>
                    </div>
                  </div>
                </section>

                <section>
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">Policy decisions</div>
                  {(result.policy_decisions ?? []).length ? (
                    <div className="space-y-2">
                      {result.policy_decisions.map((decision) => (
                        <div key={`${decision.stage}-${decision.matched_rule_code ?? decision.action}`} className="flex items-center justify-between gap-3 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-2">
                          <div>
                            <p className="text-[11px] font-medium text-[#F5F6F8]">{policyStageLabels[decision.stage]}</p>
                            <p className="mt-0.5 text-[9px] text-[#697386]">{decision.matched_rule_code ? `Rule: ${decision.matched_rule_code}` : "No policy rule matched"}</p>
                          </div>
                          <span className={`rounded border px-2 py-1 text-[9px] font-semibold ${decision.action === "ALLOW" ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300" : "border-amber-500/30 bg-amber-500/10 text-amber-300"}`}>
                            {policyActionLabels[decision.action]}
                          </span>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <p className="text-[10px] leading-4 text-[#697386]">The request stopped before the Policy Engine produced a decision.</p>
                  )}
                </section>

                <section>
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                    Citations
                  </div>
                  <div className="space-y-2">
                    {result.citations.length ? (
                      result.citations.map((citation) => (
                        <div key={citation.chunk_id} className="rounded-lg border border-[#242A35] bg-[#141820] p-3">
                          <div className="flex gap-2">
                            <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#DCE6F2]" />
                            <div className="min-w-0">
                              <p className="truncate text-xs font-semibold text-[#F5F6F8]">
                                {citation.title || "Source document"}
                              </p>
                              <p className="mt-1 line-clamp-3 text-[11px] leading-relaxed text-[#8B93A1]">
                                {citation.content_preview}
                              </p>
                            </div>
                          </div>
                        </div>
                      ))
                    ) : (
                      <p className="text-xs text-[#8B93A1]">No citations.</p>
                    )}
                  </div>
                </section>

                <section className="border-t border-[#242A35] pt-3">
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                    Feedback & Calibration
                  </div>
                  <div className="grid grid-cols-3 gap-1.5">
                    <button
                      onClick={() => void setFeedback("CORRECT")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "CORRECT"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-emerald-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "CORRECT" ? "border-emerald-400 bg-emerald-500/25 ring-1 ring-emerald-400/40" : "border-emerald-500/30 bg-emerald-500/10 hover:bg-emerald-500/20"}`}
                    >
                      {feedbackSaving === "CORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <Check className="mr-1 inline h-3 w-3" />}
                      Correct
                    </button>
                    <button
                      onClick={() => void setFeedback("NEEDS_REVIEW")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "NEEDS_REVIEW"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-amber-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "NEEDS_REVIEW" ? "border-amber-400 bg-amber-500/25 ring-1 ring-amber-400/40" : "border-amber-500/30 bg-amber-500/10 hover:bg-amber-500/20"}`}
                    >
                      {feedbackSaving === "NEEDS_REVIEW" && <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" />}
                      Review
                    </button>
                    <button
                      onClick={() => void setFeedback("INCORRECT")}
                      disabled={Boolean(feedbackSaving)}
                      aria-pressed={activeRun?.feedback === "INCORRECT"}
                      className={`rounded-lg border py-1.5 text-xs font-medium text-rose-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "INCORRECT" ? "border-rose-400 bg-rose-500/25 ring-1 ring-rose-400/40" : "border-rose-500/30 bg-rose-500/10 hover:bg-rose-500/20"}`}
                    >
                      {feedbackSaving === "INCORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <X className="mr-1 inline h-3 w-3" />}
                      Incorrect
                    </button>
                  </div>
                  {activeRun?.feedback && (
                    <p className="mt-2 flex items-center gap-1.5 text-[10px] text-[#8B93A1]" role="status">
                      <Check className="h-3 w-3 text-emerald-400" />
                      Feedback saved. You can change this selection at any time.
                    </p>
                  )}
                  <button
                    onClick={() => void createGoldenCase()}
                    disabled={activeRun?.feedback !== "CORRECT" || goldenCreating || Boolean(activeGoldenCase)}
                    className="mt-3 flex h-9 w-full items-center justify-center gap-2 rounded-lg border border-[#242A35] bg-[#141820] text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    {goldenCreating && <RefreshCw className="h-3 w-3 animate-spin" />}
                    {goldenCreating ? "Creating Golden Case…" : activeGoldenCase ? "Added to Golden Suite" : "Create Golden Case"}
                  </button>
                  {activeRun?.feedback !== "CORRECT" && (
                    <p className="mt-1.5 text-[10px] leading-4 text-[#697386]">Select “Correct” to use this response as the expected ground truth answer.</p>
                  )}
                </section>
              </div>
            ) : (
              <p className="pt-4 text-xs leading-relaxed text-[#8B93A1]">
                Run a query to inspect retrieval, citations, and verification outcomes.
              </p>
            )}
          </aside>
        </div>
      )}
    </div>
  );
}
