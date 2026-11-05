"use client";

import { useState } from "react";
import { AlertTriangle, RefreshCw, RotateCcw, ShieldCheck, Sparkles } from "lucide-react";
import type {
  JudgeCalibration,
  JudgeEnforcementAudit,
  JudgeEnforcementReadiness,
  JudgeGateMode,
} from "@/services/fin-ai-test-lab.service";

const modeCopy: Record<JudgeGateMode, { label: string; description: string; tone: string }> = {
  ADVISORY: {
    label: "Observe only",
    description: "Judge scores are collected, but they cannot change a release decision.",
    tone: "border-slate-600 bg-slate-800 text-slate-200",
  },
  SHADOW_ENFORCED: {
    label: "Shadow blocking",
    description: "Records what Judge would block while deterministic checks remain authoritative.",
    tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
  },
  ENFORCED: {
    label: "Release blocking",
    description: "Judge failures, provider errors, or profile mismatches block candidate releases.",
    tone: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
};

function shortId(value?: string | null) {
  return value ? value.slice(0, 8) : "Unknown";
}

function CalibrationPanel({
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
  const minimumReviews = calibration?.minimumReviews ?? 50;
  const target = calibration?.minimumAgreementRate ?? 0.85;
  const progress = Math.min(100, minimumReviews ? (reviewed / minimumReviews) * 100 : 0);

  return (
    <section className="overflow-hidden rounded-xl border border-[#27303D] bg-[#11161E]">
      <header className="flex items-start justify-between gap-4 border-b border-[#27303D] px-5 py-4">
        <div className="flex gap-3">
          <span className="flex h-9 w-9 items-center justify-center rounded-lg border border-cyan-500/30 bg-cyan-500/10 text-cyan-300">
            <Sparkles className="h-4 w-4" />
          </span>
          <div>
            <h2 className="text-sm font-semibold text-white">Judge calibration</h2>
            <p className="mt-1 max-w-2xl text-xs leading-5 text-slate-400">
              Compare blind human decisions with the configured Judge before allowing it to affect releases.
            </p>
          </div>
        </div>
        <button type="button" onClick={onRefresh} disabled={loading} aria-label="Refresh calibration" className="rounded-md border border-[#344050] p-2 text-slate-400 hover:text-white disabled:opacity-50">
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
        </button>
      </header>

      <div className="grid lg:grid-cols-[minmax(0,1fr)_340px]">
        <div className="p-5 lg:border-r lg:border-[#27303D]">
          <div className="flex items-end justify-between gap-3">
            <div>
              <div className="text-3xl font-semibold text-white">
                {reviewed ? `${Math.round(agreementRate * 100)}%` : "—"}
              </div>
              <p className="mt-1 text-xs text-slate-400">Human agreement with Judge</p>
            </div>
            <div className="text-right text-[11px] text-slate-500">
              <div>Target {Math.round(target * 100)}%</div>
              <div>{reviewed}/{minimumReviews} decisive reviews</div>
            </div>
          </div>
          <div className="mt-4 h-2 overflow-hidden rounded-full bg-[#27303D]">
            <div className="h-full rounded-full bg-cyan-400" style={{ width: `${progress}%` }} />
          </div>
          <div className="mt-6 grid grid-cols-3 divide-x divide-[#27303D] border-t border-[#27303D] pt-5">
            <div><strong className="text-xl text-white">{reviewed}</strong><p className="mt-1 text-[10px] text-slate-500">Reviewed</p></div>
            <div className="pl-4"><strong className="text-xl text-white">{calibration?.agreed ?? 0}</strong><p className="mt-1 text-[10px] text-slate-500">Agree</p></div>
            <div className="pl-4"><strong className="text-xl text-white">{calibration?.falsePasses ?? 0}</strong><p className="mt-1 text-[10px] text-slate-500">False pass</p></div>
          </div>
        </div>
        <aside className="border-t border-[#27303D] p-5 lg:border-t-0">
          <div className="flex items-center justify-between text-xs font-semibold text-white">
            <span>Evidence collected</span><span className="text-slate-400">{reviewed}/{minimumReviews}</span>
          </div>
          <p className="mt-4 text-[11px] leading-5 text-slate-400">
            Requires at least {minimumReviews} decisive reviews, {Math.round(target * 100)}% agreement,
            critical coverage, and all required categories.
          </p>
          <div className="mt-4 border-t border-[#27303D] pt-3 text-[10px] text-slate-500">
            Profile {calibration?.profile?.route_fingerprint?.slice(0, 10) ?? "unavailable"}
            {calibration?.profile && ` · ${calibration.profile.provider}/${calibration.profile.model}`}
          </div>
          {!calibration?.eligibleForEnforcement && (
            <p className="mt-3 text-[10px] leading-4 text-amber-300">
              Calibration evidence is not yet sufficient for promotion.
            </p>
          )}
        </aside>
      </div>
    </section>
  );
}

function EnforcementPanel({
  state,
  audit,
  loading,
  canPromote,
  onChange,
}: {
  state: JudgeEnforcementReadiness | null;
  audit: JudgeEnforcementAudit[];
  loading: boolean;
  canPromote: boolean;
  onChange: (action: "SHADOW_ENFORCED" | "ENFORCED" | "ROLLBACK", reason: string) => Promise<boolean>;
}) {
  const [pendingAction, setPendingAction] = useState<"SHADOW_ENFORCED" | "ENFORCED" | "ROLLBACK" | null>(null);
  const [reason, setReason] = useState("");
  const mode = state?.effectiveMode ?? "ADVISORY";
  const copy = modeCopy[mode];
  const evidence = state?.shadowEvidence;

  const submit = async () => {
    if (!pendingAction || reason.trim().length < 3) return;
    if (await onChange(pendingAction, reason.trim())) {
      setPendingAction(null);
      setReason("");
    }
  };

  return (
    <section className="overflow-hidden rounded-xl border border-[#27303D] bg-[#11161E]">
      <div className="grid lg:grid-cols-[230px_minmax(0,1fr)_300px]">
        <div className="border-b border-[#27303D] p-5 lg:border-b-0 lg:border-r">
          <div className="flex items-center gap-2 text-sm font-semibold text-white"><ShieldCheck className="h-4 w-4 text-indigo-300" />Judge release control</div>
          <span className={`mt-4 inline-flex rounded-md border px-2.5 py-1 text-[11px] font-semibold ${copy.tone}`}>{copy.label}</span>
          <p className="mt-3 text-[11px] leading-5 text-slate-400">{copy.description}</p>
        </div>
        <div className="border-b border-[#27303D] p-5 lg:border-b-0 lg:border-r">
          <div className="flex items-center justify-between gap-4">
            <span className="text-xs font-semibold text-slate-200">Promotion evidence</span>
            <span className={`text-[10px] ${state?.profileMatches ? "text-emerald-300" : "text-rose-300"}`}>{state?.profileMatches ? "Profile pinned" : "Profile changed"}</span>
          </div>
          <div className="mt-4 grid grid-cols-3 divide-x divide-[#27303D]">
            <div className="pr-3"><strong className="text-xl text-white">{evidence?.completed_runs ?? 0}</strong><p className="text-[10px] text-slate-500">Shadow runs / {evidence?.minimum_runs ?? 3}</p></div>
            <div className="px-3"><strong className="text-xl text-white">{evidence?.would_block_cases ?? 0}</strong><p className="text-[10px] text-slate-500">Would block</p></div>
            <div className="pl-3"><strong className="text-xl text-white">{Math.round((evidence?.provider_error_rate ?? 0) * 100)}%</strong><p className="text-[10px] text-slate-500">Provider errors</p></div>
          </div>
          {!!state?.reasons.length && <div className="mt-4 flex gap-2 border-t border-[#27303D] pt-3 text-[10px] leading-4 text-amber-300"><AlertTriangle className="h-3.5 w-3.5 shrink-0" />{state.reasons[0]}</div>}
        </div>
        <div className="p-5">
          <div className="text-xs font-semibold text-slate-200">Release decision</div>
          {!canPromote ? (
            <p className="mt-3 text-[11px] leading-5 text-slate-400">Support Admin can inspect evidence. Only Super Admin can change enforcement.</p>
          ) : pendingAction ? (
            <div className="mt-3 space-y-2">
              <textarea value={reason} onChange={(event) => setReason(event.target.value)} placeholder="Why is this mode changing?" rows={3} className="w-full resize-none rounded-lg border border-[#344050] bg-[#090D13] px-3 py-2 text-[11px] text-white outline-none focus:border-indigo-400" />
              <div className="flex gap-2">
                <button type="button" onClick={() => void submit()} disabled={loading || reason.trim().length < 3} className="h-8 rounded-md bg-slate-100 px-3 text-[11px] font-semibold text-slate-950 disabled:opacity-40">Confirm change</button>
                <button type="button" onClick={() => { setPendingAction(null); setReason(""); }} className="h-8 rounded-md border border-[#344050] px-3 text-[11px] text-slate-300">Cancel</button>
              </div>
            </div>
          ) : (
            <div className="mt-3 flex flex-wrap gap-2">
              {mode === "ADVISORY" && <button type="button" onClick={() => setPendingAction("SHADOW_ENFORCED")} disabled={!state?.canStartShadow} className="h-8 rounded-md border border-amber-500/30 bg-amber-500/10 px-3 text-[11px] font-semibold text-amber-300 disabled:opacity-40">Start shadow</button>}
              {mode === "SHADOW_ENFORCED" && <button type="button" onClick={() => setPendingAction("ENFORCED")} disabled={!state?.canEnforce} className="h-8 rounded-md border border-rose-500/30 bg-rose-500/10 px-3 text-[11px] font-semibold text-rose-300 disabled:opacity-40">Enforce release gate</button>}
              {mode !== "ADVISORY" && <button type="button" onClick={() => setPendingAction("ROLLBACK")} className="inline-flex h-8 items-center gap-1.5 rounded-md border border-[#344050] px-3 text-[11px] text-slate-200"><RotateCcw className="h-3 w-3" />Roll back</button>}
            </div>
          )}
        </div>
      </div>
      {audit.length > 0 && (
        <details className="border-t border-[#27303D]">
          <summary className="cursor-pointer px-5 py-3 text-[11px] text-slate-400">View mode history ({audit.length})</summary>
          <ol className="border-t border-[#27303D] bg-[#0B1017] px-5 py-3">
            {audit.slice(0, 20).map((item) => <li key={item.id} className="grid gap-1 border-b border-[#202834] py-2 text-[10px] last:border-0 sm:grid-cols-[190px_1fr_auto]"><span className="text-slate-200">{modeCopy[item.previousMode].label} → {modeCopy[item.newMode].label}</span><span className="text-slate-400">{item.reason}</span><span className="text-slate-500">{shortId(item.changedBy)} · {new Date(item.changedAt).toLocaleString("vi-VN")}</span></li>)}
          </ol>
        </details>
      )}
    </section>
  );
}

export function JudgeEvaluationConsole(props: {
  calibration: JudgeCalibration | null;
  enforcement: JudgeEnforcementReadiness | null;
  audit: JudgeEnforcementAudit[];
  loading: boolean;
  canPromote: boolean;
  onRefresh: () => void;
  onChange: (action: "SHADOW_ENFORCED" | "ENFORCED" | "ROLLBACK", reason: string) => Promise<boolean>;
}) {
  return (
    <div className="space-y-5">
      <CalibrationPanel calibration={props.calibration} loading={props.loading} onRefresh={props.onRefresh} />
      <EnforcementPanel state={props.enforcement} audit={props.audit} loading={props.loading} canPromote={props.canPromote} onChange={props.onChange} />
    </div>
  );
}
