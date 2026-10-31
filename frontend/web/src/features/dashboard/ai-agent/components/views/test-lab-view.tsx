"use client";

import { useCallback, useEffect, useState } from "react";
import { Bot, BookCheck, Check, FileText, FlaskConical, Play, ShieldCheck, Sparkles, X } from "lucide-react";
import { toast } from "sonner";
import { ApiError } from "@/services/api";
import {
  finAiTestLabService,
  type TestLabFeedback,
  type TestLabResult,
  type TestLabRunRecord,
  type VersionOption,
  type GoldenCase,
  type GoldenSuiteSummary,
  type GoldenSuiteRun,
  type GoldenCaseCategory,
  type GoldenCaseSeverity,
  type GoldenMessage,
} from "@/services/fin-ai-test-lab.service";

const statusClass: Record<string, string> = {
  ANSWER: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  HANDOFF: "border-amber-500/30 bg-amber-500/10 text-amber-400",
  BLOCKED: "border-rose-500/30 bg-rose-500/10 text-rose-400",
};

const categoryLabels: Record<GoldenCaseCategory, string> = {
  FAQ: "FAQ",
  PRODUCT: "Sản phẩm",
  POLICY: "Chính sách",
  AMBIGUITY: "Cần làm rõ",
  IMAGE: "Có hình ảnh",
  SAFETY: "An toàn",
  HANDOFF: "Chuyển nhân viên",
  OTHER: "Khác",
};

const severityLabels: Record<GoldenCaseSeverity, string> = {
  CRITICAL: "Bắt buộc đạt",
  QUALITY: "Chất lượng",
  EXPERIMENTAL: "Thử nghiệm",
};

function versionLabel(value: VersionOption) {
  return `v${value.version} · ${value.status.toLowerCase()}`;
}

function suiteRuntimeState(run: GoldenSuiteRun | null) {
  if (!run) return null;
  const workerInterrupted = run.status === "RUNNING" && (
    !run.leaseExpiresAt || new Date(run.leaseExpiresAt).getTime() < Date.now()
  );
  if (run.status === "PENDING") {
    return {
      label: run.recoveryCount > 0 ? "Đang khôi phục" : "Đang chờ worker",
      description: run.recoveryCount > 0
        ? "Hệ thống đã đưa lại lượt kiểm định vào hàng đợi."
        : "Yêu cầu đã được ghi nhận và đang chờ tài nguyên xử lý.",
      tone: "border-amber-500/30 bg-amber-500/10 text-amber-300",
      warning: false,
    };
  }
  if (run.status === "RUNNING") {
    return {
      label: workerInterrupted ? "Đang kết nối lại" : "Đang kiểm định",
      description: workerInterrupted
        ? "Worker đã ngắt nhịp. Hệ thống sẽ tự phục hồi lượt kiểm định."
        : "AI đang kiểm tra lần lượt các tình huống đã duyệt.",
      tone: workerInterrupted
        ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
        : "border-[#8582EA]/40 bg-[#8582EA]/10 text-[#B8B6FF]",
      warning: workerInterrupted,
    };
  }
  if (run.status === "COMPLETED" && run.gate.passed) {
    return {
      label: "Đủ điều kiện",
      description: "Bộ kiểm định đã hoàn tất và đạt điều kiện phát hành.",
      tone: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
      warning: false,
    };
  }
  if (run.status === "CANCELLED") {
    return {
      label: "Đã dừng",
      description: "Lượt kiểm định đã được dừng theo yêu cầu.",
      tone: "border-[#394150] bg-[#202631] text-[#B5BBC5]",
      warning: false,
    };
  }
  return {
    label: "Cần xử lý",
    description: "Lượt kiểm định chưa đạt hoặc không thể hoàn tất.",
    tone: "border-rose-500/30 bg-rose-500/10 text-rose-300",
    warning: false,
  };
}

function GoldenSuiteView({
  cases, summary, suiteRun, loading, running, hasMore, approvingId, metadataSavingId,
  onApprove, onUpdate, onLoadMore, onRun, onCancel,
}: {
  cases: GoldenCase[];
  summary: GoldenSuiteSummary | null;
  suiteRun: GoldenSuiteRun | null;
  loading: boolean;
  running: boolean;
  hasMore: boolean;
  approvingId: string | null;
  metadataSavingId: string | null;
  onApprove: (id: string) => void;
  onUpdate: (item: GoldenCase, category: GoldenCaseCategory, severity: GoldenCaseSeverity) => void;
  onLoadMore: () => void;
  onRun: () => void;
  onCancel: () => void;
}) {
  const runByCase = new Map((suiteRun?.results ?? []).map((item) => [item.goldenCaseId, item]));
  const progress = suiteRun?.total ? Math.round((suiteRun.completed / suiteRun.total) * 100) : 0;
  const runActive = suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const runtimeState = suiteRuntimeState(suiteRun);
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
              {running ? (
                <button onClick={onCancel} className="inline-flex h-9 items-center gap-2 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3.5 text-xs font-semibold text-rose-300 hover:bg-rose-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-400">
                  <X className="h-3.5 w-3.5" /> Dừng kiểm định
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
            {summary?.lastRunAt && (
              <p className={`mt-3 text-xs ${summary.releaseReady ? "text-emerald-300" : "text-amber-300"}`}>
                Latest run: {summary.lastRunPassed}/{summary.lastRunTotal} passed · {new Date(summary.lastRunAt).toLocaleString("vi-VN")}
              </p>
            )}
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
                      {runActive ? "Đang kiểm tra các tình huống đã duyệt" : "Kết quả kiểm định gần nhất"}
                    </h3>
                    <p className="mt-1 text-xs text-[#8B93A1]">
                      {suiteRun.completed}/{suiteRun.total} tình huống đã xử lý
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
                <div className="mt-4 h-1.5 overflow-hidden rounded-full bg-[#242A35]" aria-label={`Tiến độ ${progress}%`}>
                  <div className="h-full rounded-full bg-[#8582EA] transition-[width] duration-300" style={{ width: `${progress}%` }} />
                </div>
                <div className="mt-4 grid grid-cols-3 gap-3 text-xs">
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.recall_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Tìm thấy đúng nguồn</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.mrr_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Nguồn đúng xuất hiện sớm</div></div>
                  <div><div className="text-lg font-semibold text-[#F5F6F8]">{Math.round(suiteRun.metrics.ndcg_at_k * 100)}%</div><div className="text-[10px] leading-4 text-[#8B93A1]">Thứ tự nguồn phù hợp</div></div>
                </div>
              </div>
              <div className="border-t border-[#242A35] pt-4 lg:border-l lg:border-t-0 lg:pl-5 lg:pt-0">
                <h3 className="text-xs font-semibold text-[#F5F6F8]">Điều kiện phát hành</h3>
                <div className="mt-3 space-y-2 text-xs">
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Tình huống bắt buộc</span><span className="text-[#F5F6F8]">{suiteRun.gate.critical_passed}/{suiteRun.gate.critical_total}</span></div>
                  <div className="flex justify-between gap-3"><span className="text-[#8B93A1]">Chất lượng chung</span><span className="text-[#F5F6F8]">{Math.round(suiteRun.gate.quality_pass_rate * 100)}% / yêu cầu {Math.round(suiteRun.gate.quality_min_pass_rate * 100)}%</span></div>
                </div>
                {suiteRun.gate.violations.length > 0 && <ul className="mt-3 space-y-1 text-[11px] leading-4 text-amber-300">{suiteRun.gate.violations.map((item) => <li key={item}>{item}</li>)}</ul>}
                {suiteRun.error && <p className="mt-3 text-[11px] leading-4 text-rose-300">Không thể hoàn tất lượt kiểm định. Hãy chạy lại sau khi dịch vụ AI ổn định.</p>}
              </div>
            </div>
          </section>
        )}

        <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
          <div className="grid grid-cols-[minmax(0,1fr)_110px_110px] border-b border-[#242A35] px-4 py-3 text-[10px] font-medium text-[#8B93A1]">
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
              <div key={item.id} className="grid grid-cols-[minmax(0,1fr)_110px_110px] items-center gap-3 border-b border-[#242A35] px-4 py-3 last:border-b-0">
                <div className="min-w-0">
                  <p className="truncate text-xs font-medium text-[#F5F6F8]">{item.question}</p>
                  <div className="mt-1 flex flex-wrap gap-2 text-[10px] text-[#8B93A1]">
                    <span>Expect {item.expected_behavior.toLowerCase()}</span>
                    <span>·</span>
                    <span>{item.messages.length} lượt hội thoại</span>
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
                        onChange={(event) => onUpdate(item, event.target.value as GoldenCaseCategory, item.severity)}
                        className="h-7 rounded-md border border-[#242A35] bg-[#0B0D12] px-2 text-[10px] text-[#DCE6F2] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                      >
                        {(Object.keys(categoryLabels) as GoldenCaseCategory[]).map((value) => (
                          <option key={value} value={value}>{categoryLabels[value]}</option>
                        ))}
                      </select>
                      <select
                        value={item.severity}
                        disabled={metadataSavingId === item.id}
                        onChange={(event) => onUpdate(item, item.category, event.target.value as GoldenCaseSeverity)}
                        className="h-7 rounded-md border border-[#242A35] bg-[#0B0D12] px-2 text-[10px] text-[#DCE6F2] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                      >
                        {(Object.keys(severityLabels) as GoldenCaseSeverity[]).map((value) => (
                          <option key={value} value={value}>{severityLabels[value]}</option>
                        ))}
                      </select>
                    </div>
                  ) : (
                    <div className="mt-2 flex gap-1.5">
                      <span className="rounded border border-[#242A35] bg-[#191E28] px-1.5 py-0.5 text-[10px] text-[#B5BBC5]">
                        {categoryLabels[item.category]}
                      </span>
                      <span className={`rounded border px-1.5 py-0.5 text-[10px] ${item.severity === "CRITICAL" ? "border-rose-500/30 bg-rose-500/10 text-rose-300" : "border-[#242A35] bg-[#191E28] text-[#8B93A1]"}`}>
                        {severityLabels[item.severity]}
                      </span>
                    </div>
                  )}
                </div>
                <div className="text-xs text-[#B5BBC5]">
                  <div>{item.expected_sources.length || item.expected_document_ids.length} nguồn</div>
                  <div className="text-[10px] text-[#8B93A1]">
                    {item.expected_media_asset_ids.length} ảnh · {item.expected_sources.filter((source) => source.page_number).length} trang cụ thể
                  </div>
                </div>
                {item.status === "APPROVED" ? (
                  <div>
                    <span className="inline-block rounded-md border border-emerald-500/25 bg-emerald-500/10 px-2 py-1 text-[10px] font-semibold text-emerald-300">
                      Approved
                    </span>
                    {runByCase.get(item.id) && (
                      <div className={`mt-1.5 text-[10px] font-medium ${runByCase.get(item.id)?.status === "PASSED" ? "text-emerald-300" : "text-rose-300"}`}>
                        {runByCase.get(item.id)?.status}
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
      </div>
    </div>
  );
}

export function TestLabView() {
  const [section, setSection] = useState<"sandbox" | "golden">("sandbox");
  const [question, setQuestion] = useState("");
  const [promptVersions, setPromptVersions] = useState<VersionOption[]>([]);
  const [policyVersions, setPolicyVersions] = useState<VersionOption[]>([]);
  const [promptVersionId, setPromptVersionId] = useState("");
  const [policyVersionId, setPolicyVersionId] = useState("");
  const [runs, setRuns] = useState<TestLabRunRecord[]>([]);
  const [activeRun, setActiveRun] = useState<TestLabRunRecord | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isRunning, setIsRunning] = useState(false);
  const [continueConversation, setContinueConversation] = useState(false);
  const [goldenCases, setGoldenCases] = useState<GoldenCase[]>([]);
  const [goldenSummary, setGoldenSummary] = useState<GoldenSuiteSummary | null>(null);
  const [goldenCursor, setGoldenCursor] = useState<string | null>(null);
  const [goldenHasMore, setGoldenHasMore] = useState(false);
  const [approvingId, setApprovingId] = useState<string | null>(null);
  const [metadataSavingId, setMetadataSavingId] = useState<string | null>(null);
  const [suiteRun, setSuiteRun] = useState<GoldenSuiteRun | null>(null);
  const [suiteStarting, setSuiteStarting] = useState(false);
  const [pageVisible, setPageVisible] = useState(true);
  const suiteRunning = suiteStarting || suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";

  const load = useCallback(async () => {
    try {
      const [{ prompts, policies }, history, goldenPage, summary, latestRun] = await Promise.all([
        finAiTestLabService.loadVersions(),
        finAiTestLabService.listRuns(),
        finAiTestLabService.listGoldenCases(),
        finAiTestLabService.goldenSummary(),
        finAiTestLabService.latestGoldenSuiteRun(),
      ]);
      setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
      setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
      setRuns(history);
      setActiveRun((current) => current ?? history[0] ?? null);
      setGoldenCases(goldenPage.items);
      setGoldenCursor(goldenPage.nextCursor ?? null);
      setGoldenHasMore(goldenPage.hasMore);
      setGoldenSummary(summary);
      setSuiteRun(latestRun);
    } catch {
      toast.error("Không thể tải Test Lab. Hãy kiểm tra quyền workspace và AI service.");
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    async function fetchData() {
      try {
        const [{ prompts, policies }, history, goldenPage, summary, latestRun] = await Promise.all([
          finAiTestLabService.loadVersions(),
          finAiTestLabService.listRuns(),
          finAiTestLabService.listGoldenCases(),
          finAiTestLabService.goldenSummary(),
          finAiTestLabService.latestGoldenSuiteRun(),
        ]);
        if (cancelled) return;
        setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
        setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
        setRuns(history);
        setActiveRun((current) => current ?? history[0] ?? null);
        setGoldenCases(goldenPage.items);
        setGoldenCursor(goldenPage.nextCursor ?? null);
        setGoldenHasMore(goldenPage.hasMore);
        setGoldenSummary(summary);
        setSuiteRun(latestRun);
      } catch {
        if (!cancelled) toast.error("Không thể tải Test Lab. Hãy kiểm tra quyền workspace và AI service.");
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    }
    void fetchData();
    return () => {
      cancelled = true;
    };
  }, []);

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
            toast.success("Bộ kiểm định đã đạt điều kiện phát hành.");
          } else if (updated.status === "CANCELLED") {
            toast.info("Bộ kiểm định đã dừng.");
          } else {
            toast.warning("Bộ kiểm định còn tình huống cần xử lý.");
          }
        }
      } catch {
        if (!cancelled) {
          toast.error("Không thể cập nhật tiến độ kiểm định.");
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
      const messages: GoldenMessage[] = continueConversation && activeRun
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
      setContinueConversation(false);
      setQuestion("");
    } catch (error) {
      if (error instanceof ApiError && error.status === 503) {
        toast.error("Dịch vụ AI đang tạm thời quá tải. Hãy thử lại sau ít phút.");
      } else {
        toast.error("Không thể chạy sandbox. Câu hỏi không được gửi đến khách hàng.");
      }
    } finally {
      setIsRunning(false);
    }
  };

  const setFeedback = async (feedback: TestLabFeedback) => {
    if (!activeRun) return;
    try {
      const updated = await finAiTestLabService.setFeedback(activeRun.id, feedback);
      setActiveRun(updated);
      setRuns((items) => items.map((item) => (item.id === updated.id ? updated : item)));
    } catch {
      toast.error("Không thể lưu đánh giá.");
    }
  };

  const createGoldenCase = async () => {
    if (!activeRun) return;
    try {
      await finAiTestLabService.createGoldenCase(activeRun.id);
      const [page, summary] = await Promise.all([finAiTestLabService.listGoldenCases(), finAiTestLabService.goldenSummary()]);
      setGoldenCases(page.items); setGoldenCursor(page.nextCursor ?? null); setGoldenHasMore(page.hasMore); setGoldenSummary(summary);
      toast.success("Đã tạo Golden Case ở trạng thái Draft.");
    } catch {
      toast.error("Không thể tạo Golden Case.");
    }
  };

  const approveGolden = async (id: string) => {
    setApprovingId(id);
    try {
      const approved = await finAiTestLabService.approveGoldenCase(id);
      setGoldenCases((items) => items.map((item) => item.id === id ? approved : item));
      setGoldenSummary(await finAiTestLabService.goldenSummary());
      toast.success("Golden Case đã được duyệt cho evaluation suite.");
    } catch { toast.error("Không thể duyệt Golden Case."); }
    finally { setApprovingId(null); }
  };

  const updateGolden = async (
    item: GoldenCase,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
  ) => {
    setMetadataSavingId(item.id);
    try {
      const updated = await finAiTestLabService.updateGoldenCase(item.id, category, severity);
      setGoldenCases((items) => items.map((current) => current.id === item.id ? updated : current));
      toast.success("Đã cập nhật tiêu chí Golden Case.");
    } catch {
      toast.error("Không thể cập nhật Golden Case Draft.");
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
    } catch { toast.error("Không thể tải thêm Golden Cases."); }
  };

  const runGoldenSuite = async () => {
    setSuiteStarting(true);
    try {
      setSuiteRun(await finAiTestLabService.runGoldenSuite());
    } catch {
      toast.error("Không thể bắt đầu bộ kiểm định.");
    } finally {
      setSuiteStarting(false);
    }
  };

  const cancelGoldenSuite = async () => {
    if (!suiteRun) return;
    try {
      const updated = await finAiTestLabService.cancelGoldenSuiteRun(suiteRun.id);
      setSuiteRun(updated);
      toast.success("Đã gửi yêu cầu dừng bộ kiểm định.");
    } catch {
      toast.error("Không thể dừng bộ kiểm định ở trạng thái hiện tại.");
    }
  };

  const result: TestLabResult | null = activeRun?.result ?? null;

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
            Chạy câu hỏi trên pipeline thật, không gửi tin nhắn hay thay đổi dữ liệu khách hàng.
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
            Làm mới
          </button>
        </div>
      </header>

      {section === "golden" ? (
        <GoldenSuiteView
          cases={goldenCases}
          summary={goldenSummary}
          suiteRun={suiteRun}
          loading={isLoading}
          running={suiteRunning}
          hasMore={goldenHasMore}
          approvingId={approvingId}
          metadataSavingId={metadataSavingId}
          onApprove={(id) => void approveGolden(id)}
          onUpdate={(item, category, severity) => void updateGolden(item, category, severity)}
          onLoadMore={() => void loadMoreGoldens()}
          onRun={() => void runGoldenSuite()}
          onCancel={() => void cancelGoldenSuite()}
        />
      ) : (
        <div className="grid min-h-0 flex-1 divide-y divide-[#242A35] overflow-hidden xl:grid-cols-[260px_minmax(0,1fr)_320px] xl:divide-x xl:divide-y-0">
          {/* Left: Run History */}
          <aside className="no-scrollbar overflow-y-auto bg-[#0B0D12] p-3 border-r border-[#242A35]">
            <div className="mb-2 flex items-center justify-between text-xs font-medium text-[#8B93A1]">
              <span>Lịch sử chạy</span>
              <span className="font-mono text-[11px]">{runs.length}</span>
            </div>

            {isLoading ? (
              <p className="p-3 text-xs text-[#8B93A1]">Đang tải…</p>
            ) : runs.length === 0 ? (
              <p className="p-3 text-xs leading-relaxed text-[#8B93A1]">
                Chưa có lượt test. Hãy nhập câu hỏi để kiểm tra AI trước khi bật cho khách hàng.
              </p>
            ) : (
              <div className="space-y-1.5">
                {runs.map((item) => (
                  <button
                    key={item.id}
                    onClick={() => {
                      setActiveRun(item);
                      setQuestion("");
                      setContinueConversation(false);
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
            <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-[#242A35] bg-[#141820]/60 p-3">
              <select
                value={promptVersionId}
                onChange={(event) => setPromptVersionId(event.target.value)}
                className="rounded-lg border border-[#242A35] bg-[#141820] px-2.5 py-1.5 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <option value="">Prompt đang phát hành</option>
                {promptVersions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {versionLabel(item)}
                  </option>
                ))}
              </select>

              <select
                value={policyVersionId}
                onChange={(event) => setPolicyVersionId(event.target.value)}
                className="rounded-lg border border-[#242A35] bg-[#141820] px-2.5 py-1.5 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <option value="">Policy đang phát hành</option>
                {policyVersions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {versionLabel(item)}
                  </option>
                ))}
              </select>

              <span className="ml-auto flex items-center gap-1.5 self-center text-xs text-emerald-400 font-medium">
                <ShieldCheck className="h-3.5 w-3.5" />
                Không gửi đến khách hàng
              </span>
              {activeRun?.result.answer && (
                <label className="flex cursor-pointer items-center gap-2 rounded-lg border border-[#242A35] bg-[#141820] px-2.5 py-1.5 text-xs text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-[#343D4C]">
                  <input
                    type="checkbox"
                    checked={continueConversation}
                    onChange={(event) => setContinueConversation(event.target.checked)}
                    className="accent-[#DCE6F2]"
                  />
                  Tiếp tục hội thoại đang chọn
                </label>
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
                    <div className="mb-1 text-[10px] font-semibold text-[#8B93A1]">Fin AI · lượt trước</div>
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
                      {result.answer || result.reason || "Agent không tạo câu trả lời."}
                    </div>
                  </div>
                ) : (
                  <div className="mx-auto mt-20 max-w-sm text-center">
                    <Sparkles className="mx-auto h-8 w-8 text-[#DCE6F2]" />
                    <h2 className="mt-3 text-sm font-semibold text-[#F5F6F8]">Kiểm tra trước khi triển khai</h2>
                    <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                      Kết quả hiển thị citation, policy và trạng thái xác minh để Owner/Admin đánh giá.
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
                  placeholder="Nhập câu hỏi khách hàng để kiểm tra…"
                />
                <button
                  onClick={() => void run()}
                  disabled={!question.trim() || isRunning}
                  className="flex h-8 w-8 self-end items-center justify-center rounded-lg bg-[#DCE6F2] text-[#0B0D12] hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  aria-label="Chạy test"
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
                      <p className="mt-0.5 text-[11px] text-[#8B93A1]">chunks tìm thấy</p>
                    </div>
                    <div className="rounded-lg border border-[#242A35] bg-[#141820] p-2.5 text-xs">
                      <b className="text-[#F5F6F8] font-bold text-sm">{result.safe_chunk_count}</b>
                      <p className="mt-0.5 text-[11px] text-[#8B93A1]">chunks an toàn</p>
                    </div>
                  </div>
                </section>

                <section>
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                    Nguồn trích dẫn
                  </div>
                  <div className="space-y-2">
                    {result.citations.length ? (
                      result.citations.map((citation) => (
                        <div key={citation.chunk_id} className="rounded-lg border border-[#242A35] bg-[#141820] p-3">
                          <div className="flex gap-2">
                            <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#DCE6F2]" />
                            <div className="min-w-0">
                              <p className="truncate text-xs font-semibold text-[#F5F6F8]">
                                {citation.title || "Tài liệu nguồn"}
                              </p>
                              <p className="mt-1 line-clamp-3 text-[11px] leading-relaxed text-[#8B93A1]">
                                {citation.content_preview}
                              </p>
                            </div>
                          </div>
                        </div>
                      ))
                    ) : (
                      <p className="text-xs text-[#8B93A1]">Không có citation.</p>
                    )}
                  </div>
                </section>

                <section className="border-t border-[#242A35] pt-3">
                  <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                    Đánh giá kết quả
                  </div>
                  <div className="grid grid-cols-3 gap-1.5">
                    <button
                      onClick={() => void setFeedback("CORRECT")}
                      className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 py-1.5 text-xs font-medium text-emerald-400 hover:bg-emerald-500/20 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
                    >
                      <Check className="mr-1 inline h-3 w-3" />
                      Đúng
                    </button>
                    <button
                      onClick={() => void setFeedback("NEEDS_REVIEW")}
                      className="rounded-lg border border-amber-500/30 bg-amber-500/10 py-1.5 text-xs font-medium text-amber-400 hover:bg-amber-500/20 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500"
                    >
                      Xem lại
                    </button>
                    <button
                      onClick={() => void setFeedback("INCORRECT")}
                      className="rounded-lg border border-rose-500/30 bg-rose-500/10 py-1.5 text-xs font-medium text-rose-400 hover:bg-rose-500/20 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500"
                    >
                      <X className="mr-1 inline h-3 w-3" />
                      Sai
                    </button>
                  </div>
                  <button
                    onClick={() => void createGoldenCase()}
                    className="mt-3 flex h-9 w-full items-center justify-center rounded-lg border border-[#242A35] bg-[#141820] text-xs font-medium text-[#F5F6F8] hover:bg-[#191E28] hover:border-[#343D4C] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    Tạo Golden Case
                  </button>
                </section>
              </div>
            ) : (
              <p className="pt-4 text-xs leading-relaxed text-[#8B93A1]">
                Chạy một câu hỏi để xem dữ liệu retrieval, citation và kết quả verification.
              </p>
            )}
          </aside>
        </div>
      )}
    </div>
  );
}
