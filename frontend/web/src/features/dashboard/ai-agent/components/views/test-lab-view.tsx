"use client";

import { useCallback, useEffect, useState } from "react";
import { Bot, Check, FileText, FlaskConical, Play, ShieldCheck, Sparkles, X } from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type TestLabFeedback,
  type TestLabResult,
  type TestLabRunRecord,
  type VersionOption,
} from "@/services/fin-ai-test-lab.service";

const statusClass: Record<string, string> = {
  ANSWER: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  HANDOFF: "border-amber-500/30 bg-amber-500/10 text-amber-400",
  BLOCKED: "border-rose-500/30 bg-rose-500/10 text-rose-400",
};

function versionLabel(value: VersionOption) {
  return `v${value.version} · ${value.status.toLowerCase()}`;
}

export function TestLabView() {
  const [question, setQuestion] = useState("");
  const [promptVersions, setPromptVersions] = useState<VersionOption[]>([]);
  const [policyVersions, setPolicyVersions] = useState<VersionOption[]>([]);
  const [promptVersionId, setPromptVersionId] = useState("");
  const [policyVersionId, setPolicyVersionId] = useState("");
  const [runs, setRuns] = useState<TestLabRunRecord[]>([]);
  const [activeRun, setActiveRun] = useState<TestLabRunRecord | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isRunning, setIsRunning] = useState(false);

  const load = useCallback(async () => {
    try {
      const [{ prompts, policies }, history] = await Promise.all([
        finAiTestLabService.loadVersions(),
        finAiTestLabService.listRuns(),
      ]);
      setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
      setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
      setRuns(history);
      setActiveRun((current) => current ?? history[0] ?? null);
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
        const [{ prompts, policies }, history] = await Promise.all([
          finAiTestLabService.loadVersions(),
          finAiTestLabService.listRuns(),
        ]);
        if (cancelled) return;
        setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
        setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
        setRuns(history);
        setActiveRun((current) => current ?? history[0] ?? null);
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

  const run = async () => {
    if (!question.trim() || isRunning) return;
    setIsRunning(true);
    try {
      const response = await finAiTestLabService.run(
        question.trim(),
        promptVersionId || undefined,
        policyVersionId || undefined
      );
      const record: TestLabRunRecord = {
        id: response.runId,
        created_at: new Date().toISOString(),
        request: {
          question: question.trim(),
          prompt_version_id: promptVersionId || null,
          policy_version_id: policyVersionId || null,
        },
        result: response.result,
      };
      setRuns((current) => [record, ...current]);
      setActiveRun(record);
    } catch {
      toast.error("Không thể chạy sandbox. Câu hỏi không được gửi đến khách hàng.");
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
      toast.success("Đã tạo Golden Case ở trạng thái Draft.");
    } catch {
      toast.error("Không thể tạo Golden Case.");
    }
  };

  const result: TestLabResult | null = activeRun?.result ?? null;

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-[#090a0d] font-sans text-[#B5BBC5]">
      {/* Top Header */}
      <header className="flex shrink-0 flex-col gap-3 border-b border-[#1f212e] bg-[#0d0e12] px-5 py-3.5 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <FlaskConical className="h-4 w-4 text-[#DCE6F2]" />
            <h1 className="text-base font-bold text-[#F5F6F8]">AI Test Lab</h1>
            <span className="rounded-md border border-[#1f212e] bg-[#12131a] px-2 py-0.5 text-[10px] font-mono text-[#DCE6F2]">
              Sandbox
            </span>
          </div>
          <p className="mt-0.5 text-xs text-[#8B93A1]">
            Chạy câu hỏi trên pipeline thật, không gửi tin nhắn hay thay đổi dữ liệu khách hàng.
          </p>
        </div>
        <button
          onClick={() => void load()}
          className="text-xs font-semibold text-[#DCE6F2] hover:text-white transition"
        >
          Làm mới lịch sử
        </button>
      </header>

      {/* 3-Column Split */}
      <div className="grid min-h-0 flex-1 divide-y divide-[#1f212e] overflow-hidden xl:grid-cols-[260px_minmax(0,1fr)_320px] xl:divide-x xl:divide-y-0">
        {/* Left: Run History */}
        <aside className="no-scrollbar overflow-y-auto bg-[#0d0e12] p-3 border-r border-[#1f212e]">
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
                    setQuestion(item.request.question);
                  }}
                  className={`w-full rounded-lg border p-2.5 text-left transition cursor-pointer ${
                    activeRun?.id === item.id
                      ? "border-[#DCE6F2]/50 bg-[#12131a] text-[#F5F6F8] shadow-xs"
                      : "border-transparent text-[#B5BBC5] hover:border-[#1f212e] hover:bg-[#12131a]/60"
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
        <main className="flex min-h-0 flex-col overflow-hidden bg-[#090a0d]">
          {/* Controls Bar */}
          <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-[#1f212e] bg-[#0d0e12] p-3">
            <select
              value={promptVersionId}
              onChange={(event) => setPromptVersionId(event.target.value)}
              className="rounded-lg border border-[#1f212e] bg-[#12131a] px-2.5 py-1.5 text-xs text-[#F5F6F8] outline-none cursor-pointer focus:border-[#DCE6F2] transition"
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
              className="rounded-lg border border-[#1f212e] bg-[#12131a] px-2.5 py-1.5 text-xs text-[#F5F6F8] outline-none cursor-pointer focus:border-[#DCE6F2] transition"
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
          </div>

          {/* Messages Area */}
          <div className="min-h-0 flex-1 overflow-y-auto p-5">
            <div className="space-y-4">
              {activeRun && (
                <div className="ml-auto max-w-[85%] rounded-2xl bg-[#DCE6F2] text-[#090a0d] px-4 py-2.5 text-xs font-medium shadow-xs">
                  {activeRun.request.question}
                </div>
              )}

              {result ? (
                <div className="max-w-[90%]">
                  <div className="mb-2 flex items-center gap-2 text-[11px] text-[#8B93A1]">
                    <Bot className="h-4 w-4 text-[#DCE6F2]" />
                    <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
                    <span className={`rounded-md border px-2 py-0.5 text-[10px] font-semibold ${statusClass[result.outcome]}`}>
                      {result.outcome}
                    </span>
                  </div>
                  <div className="whitespace-pre-wrap rounded-2xl border border-[#1f212e] bg-[#12131a] p-4 text-xs leading-relaxed text-[#F5F6F8] shadow-xs">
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
          <div className="shrink-0 border-t border-[#1f212e] bg-[#0d0e12] p-3">
            <div className="flex gap-2 rounded-xl border border-[#1f212e] bg-[#12131a] p-1.5 focus-within:border-[#DCE6F2] transition">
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
                className="flex h-8 w-8 self-end items-center justify-center rounded-lg bg-[#DCE6F2] text-[#090a0d] hover:bg-[#EBF1F7] disabled:opacity-40 transition cursor-pointer active:scale-95 shadow-xs"
                aria-label="Chạy test"
              >
                {isRunning ? <span className="text-xs">…</span> : <Play className="h-3.5 w-3.5 fill-current" />}
              </button>
            </div>
          </div>
        </main>

        {/* Right: Evaluation Inspector */}
        <aside className="no-scrollbar overflow-y-auto bg-[#0d0e12] p-4 border-l border-[#1f212e]">
          <h2 className="border-b border-[#1f212e] pb-3 text-xs font-semibold text-[#F5F6F8]">
            Evaluation Inspector
          </h2>

          {result ? (
            <div className="space-y-4 pt-4">
              <section>
                <div className="text-xs font-medium text-[#8B93A1]">Retrieval</div>
                <div className="mt-2 grid grid-cols-2 gap-2">
                  <div className="rounded-lg border border-[#1f212e] bg-[#12131a] p-2.5 text-xs">
                    <b className="text-[#F5F6F8] font-bold text-sm">{result.retrieved_count}</b>
                    <p className="mt-0.5 text-[11px] text-[#8B93A1]">chunks tìm thấy</p>
                  </div>
                  <div className="rounded-lg border border-[#1f212e] bg-[#12131a] p-2.5 text-xs">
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
                      <div key={citation.chunk_id} className="rounded-lg border border-[#1f212e] bg-[#12131a] p-3">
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

              <section className="border-t border-[#1f212e] pt-3">
                <div className="mb-2 text-xs font-medium text-[#8B93A1]">
                  Đánh giá kết quả
                </div>
                <div className="grid grid-cols-3 gap-1.5">
                  <button
                    onClick={() => void setFeedback("CORRECT")}
                    className="rounded-lg border border-emerald-500/30 bg-emerald-500/10 py-1.5 text-xs font-medium text-emerald-400 hover:bg-emerald-500/20 transition cursor-pointer"
                  >
                    <Check className="mr-1 inline h-3 w-3" />
                    Đúng
                  </button>
                  <button
                    onClick={() => void setFeedback("NEEDS_REVIEW")}
                    className="rounded-lg border border-amber-500/30 bg-amber-500/10 py-1.5 text-xs font-medium text-amber-400 hover:bg-amber-500/20 transition cursor-pointer"
                  >
                    Xem lại
                  </button>
                  <button
                    onClick={() => void setFeedback("INCORRECT")}
                    className="rounded-lg border border-rose-500/30 bg-rose-500/10 py-1.5 text-xs font-medium text-rose-400 hover:bg-rose-500/20 transition cursor-pointer"
                  >
                    <X className="mr-1 inline h-3 w-3" />
                    Sai
                  </button>
                </div>
                <button
                  onClick={() => void createGoldenCase()}
                  className="mt-3 flex h-9 w-full items-center justify-center rounded-lg border border-[#1f212e] bg-[#12131a] text-xs font-medium text-[#F5F6F8] hover:bg-[#181a24] transition cursor-pointer shadow-xs active:scale-98"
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
    </div>
  );
}
