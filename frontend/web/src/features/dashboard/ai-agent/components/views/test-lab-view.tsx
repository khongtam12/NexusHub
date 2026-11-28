"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Bot, MessageSquareText, Play, X } from "lucide-react";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import { KnowledgeMediaGallery } from "@/components/media/knowledge-media-gallery";
import { TestLabHeader } from "./test-lab-header";
import { GoldenSuiteView } from "./golden-suite-view";
import { TestLabRunHistory } from "./test-lab-run-history";
import { TestLabEvaluationInspector } from "./test-lab-evaluation-inspector";
import { TestLabCopyButton } from "./test-lab-copy-button";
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
  type GoldenCaseCategory,
  type GoldenCaseSeverity,
  type GoldenExpectedSource,
  type GoldenPolicyExpectation,
  type GoldenJudgeReview,
  type GoldenMessage,
} from "@/services/fin-ai-test-lab.service";

type HumanJudgeDecision = "PASS" | "FAIL" | "UNSURE";
type JudgeDisagreementReason = NonNullable<GoldenJudgeReview["disagreement_reason"]>;

const statusClass: Record<string, string> = {
  ANSWER: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  HANDOFF: "border-amber-500/30 bg-amber-500/10 text-amber-400",
  BLOCKED: "border-rose-500/30 bg-rose-500/10 text-rose-400",
};

const outcomeLabel: Record<TestLabResult["outcome"], string> = {
  ANSWER: "Đã trả lời",
  HANDOFF: "Cần chuyển nhân viên (mô phỏng)",
  BLOCKED: "Bị chặn (mô phỏng)",
};

function testResultMessage(result: TestLabResult): string {
  if (result.answer) return result.answer;
  if (result.reason === "no_chunks_retrieved") {
    return "Không tìm thấy tài liệu phù hợp với câu hỏi. Hãy kiểm tra nguồn kiến thức hoặc thử diễn đạt cụ thể hơn.";
  }
  if (result.reason === "no_safe_retrieval_context") {
    return result.retrieved_count > 0
      ? "Đã tìm thấy tài liệu nhưng không có đoạn nội dung phù hợp để sử dụng an toàn. Hãy kiểm tra các đoạn bị bộ lọc đánh dấu trong kết quả kiểm thử."
      : "Không tìm thấy tài liệu phù hợp với câu hỏi. Hãy kiểm tra nguồn kiến thức hoặc thử diễn đạt cụ thể hơn.";
  }
  if (result.reason === "empty_draft") {
    return "AI chưa tạo được bản nháp từ tài liệu đã tìm thấy. Hãy kiểm tra tài liệu và cấu hình tạo câu trả lời.";
  }
  if (result.reason === "verification_a_failed" || result.reason === "tier_a_failed") {
    return "Bản nháp không vượt qua kiểm tra nguồn trích dẫn, số liệu hoặc thời gian hiệu lực. Hãy xem chi tiết kiểm chứng để xác định điều kiện không đạt.";
  }
  if (result.reason === "no_supported_sentences") {
    return "Không có câu trả lời nào được nguồn tài liệu xác nhận đầy đủ. Hãy kiểm tra nguồn kiến thức và kết quả kiểm chứng.";
  }
  if (result.reason === "all_chunks_flagged_injection") {
    return "Nội dung tìm thấy bị bộ lọc an toàn đánh dấu. Hãy kiểm tra tài liệu trước khi cho phép AI sử dụng.";
  }
  if (result.reason?.startsWith("policy_pre_")) {
    return "Câu hỏi không thể tiếp tục xử lý theo policy đã chọn. Hãy kiểm tra quyết định policy ở bước đầu vào.";
  }
  if (result.reason?.startsWith("policy_post_")) {
    return "Bản nháp không thể được sử dụng theo policy đã chọn. Hãy kiểm tra quyết định policy sau khi tạo câu trả lời.";
  }
  return "Không thể tạo câu trả lời cho lần kiểm thử này. Xem mã kỹ thuật bên dưới để kiểm tra nguyên nhân.";
}

function versionLabel(value: VersionOption) {
  return `v${value.version} · ${value.status.toLowerCase()}`;
}

interface TestLabViewProps {
  onOpenPolicies?: () => void;
  onOpenKnowledge?: () => void;
  onOpenInstructions?: () => void;
  initialRunId?: string;
  initialPromptVersionId?: string;
}

export function TestLabView({ onOpenPolicies, onOpenKnowledge, onOpenInstructions, initialRunId, initialPromptVersionId }: TestLabViewProps) {
  const { can } = usePermissions();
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
  const baselineTolerancePercent = 2;
  const [baselineReason, setBaselineReason] = useState("");
  const [caseStatusSavingId, setCaseStatusSavingId] = useState<string | null>(null);
  const [suiteStarting, setSuiteStarting] = useState(false);
  const [pageVisible, setPageVisible] = useState(true);
  const restoredInitialRun = useRef(false);
  const suiteRunning = suiteStarting || suiteRun?.status === "PENDING" || suiteRun?.status === "RUNNING";
  const canApproveBaseline = can(PERMISSIONS.automation.releaseAgent);
  const canManageCases = can(PERMISSIONS.automation.manageAgent);

  const load = useCallback(async () => {
    try {
      const [{ prompts, policies }, history, goldenPage, summary, latestRun, approvedBaseline, knowledgePage] = await Promise.all([
        finAiTestLabService.loadVersions(),
        finAiTestLabService.listRuns(),
        finAiTestLabService.listGoldenCases(),
        finAiTestLabService.goldenSummary(candidatePromptId || undefined),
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
  }, [candidatePromptId]);

  useEffect(() => {
    let cancelled = false;
    async function fetchData() {
      try {
        const [{ prompts, policies }, history, goldenPage, summary, latestRun, approvedBaseline, knowledgePage] = await Promise.all([
          finAiTestLabService.loadVersions(),
          finAiTestLabService.listRuns(),
          finAiTestLabService.listGoldenCases(),
          finAiTestLabService.goldenSummary(initialPromptVersionId),
          finAiTestLabService.latestGoldenSuiteRun(),
          finAiTestLabService.goldenBaseline(),
          finAiKnowledgeGenerationService.list(50),
        ]);
        if (cancelled) return;
        setPromptVersions(prompts.filter((item) => item.status !== "ARCHIVED"));
        setPolicyVersions(policies.filter((item) => item.status !== "ARCHIVED"));
        setKnowledgeGenerations(knowledgePage.items.filter((item) => item.status !== "FAILED"));
        if (initialPromptVersionId) {
          setSection("golden");
          setPromptVersionId(initialPromptVersionId);
          setCandidatePromptId(initialPromptVersionId);
        }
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
  }, [initialRunId, initialPromptVersionId]);

  useEffect(() => {
    if (isLoading) return;
    let cancelled = false;
    void finAiTestLabService.goldenSummary(candidatePromptId || undefined)
      .then((summary) => { if (!cancelled) setGoldenSummary(summary); })
      .catch(() => { if (!cancelled) toast.error("Could not refresh release readiness for these test settings."); });
    return () => { cancelled = true; };
  }, [candidatePromptId, isLoading]);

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
          setGoldenSummary(await finAiTestLabService.goldenSummary(candidatePromptId || undefined));
          if (updated.status === "COMPLETED" && updated.gate.passed) {
            toast.success("All saved questions passed.");
          } else if (updated.status === "CANCELLED") {
            toast.info("Test run cancelled.");
          } else {
            toast.warning("Test run finished. Some answers need review.");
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
  }, [candidatePromptId, pageVisible, suiteRun]);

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
      const summary = await finAiTestLabService.goldenSummary(candidatePromptId || undefined);
      setGoldenSummary(summary);
      toast.success(`Saved as a draft test question. You now have ${summary.total} saved questions.`);
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        toast.error("Mark the answer as correct before saving it as a test question.");
      } else {
        toast.error("Could not save this test question.");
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
      setGoldenSummary(await finAiTestLabService.goldenSummary(candidatePromptId || undefined));
      toast.success("Test question approved and ready for future checks.");
    } catch { toast.error("Could not approve this test question."); }
    finally { setApprovingId(null); }
  };

  const updateGolden = async (
    item: GoldenCase,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
    expectedPolicy: GoldenPolicyExpectation | null = item.expected_policy ?? null,
    expectedSources?: GoldenExpectedSource[],
  ) => {
    setMetadataSavingId(item.id);
    try {
      const updated = await finAiTestLabService.updateGoldenCase(
        item.id, category, severity, expectedPolicy, expectedSources,
      );
      setGoldenCases((items) => items.map((current) => current.id === item.id ? updated : current));
      toast.success("Test question expectations updated.");
    } catch {
      toast.error("Could not update this draft test question.");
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
    } catch { toast.error("Could not load more test questions."); }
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
        finAiTestLabService.goldenSummary(candidatePromptId || undefined),
      ]);
      setBaseline(approved);
      setSuiteRun(updatedRun);
      setGoldenSummary(summary);
      setBaselineReason("");
      toast.success("Quality standard approved. Future tests will be compared with it.");
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        toast.error("Only the workspace Owner can approve the quality standard.");
      } else {
        toast.error("Could not approve this result as the quality standard.");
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
        finAiTestLabService.goldenSummary(candidatePromptId || undefined),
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
        toast.error("Could not return this test question to draft.");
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
        finAiTestLabService.goldenSummary(candidatePromptId || undefined),
        finAiTestLabService.goldenBaseline(),
      ]);
      setGoldenCases((items) => items.filter((item) => item.id !== id));
      setGoldenSummary(summary);
      setBaseline(approvedBaseline);
      toast.success("Test question archived. Previous test results remain available.");
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        toast.error("This case cannot be archived while an evaluation suite is pending or running.");
      } else {
        toast.error("Could not archive this test question.");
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
          onBaselineReasonChange={setBaselineReason}
          onReturnToDraft={(id, reason) => void returnGoldenToDraft(id, reason)}
          onArchive={(id, reason) => void archiveGolden(id, reason)}
          onJudgeReview={reviewJudge}
          onOpenKnowledge={onOpenKnowledge}
          onOpenPolicies={onOpenPolicies}
          onOpenInstructions={onOpenInstructions}
        />
      ) : (
        <div className="grid min-h-0 flex-1 divide-y divide-[#242A35] overflow-hidden xl:grid-cols-[260px_minmax(0,1fr)_320px] xl:divide-x xl:divide-y-0">
          <TestLabRunHistory
            runs={runs}
            activeRun={activeRun}
            loading={isLoading}
            running={isRunning}
            onNewChat={() => {
              setActiveRun(null);
              setQuestion("");
            }}
            onSelectRun={(item) => {
              setActiveRun(item);
              setQuestion("");
              if (item.request.prompt_version_id) {
                setPromptVersionId(item.request.prompt_version_id);
              }
              if (item.request.policy_version_id) {
                setPolicyVersionId(item.request.policy_version_id);
              }
            }}
          />

          {/* Middle: Conversation Workspace */}
          <main className="flex min-h-0 flex-col overflow-hidden bg-[#0B0D12]">
            {/* Controls Bar */}
            <div className="flex shrink-0 items-center gap-2 border-b border-[#242A35] bg-[#141820]/60 px-3 py-2.5 overflow-x-auto no-scrollbar whitespace-nowrap">
              <span className="shrink-0 text-[10px] font-medium text-[#697386]">Testing with</span>
              <select
                value={promptVersionId}
                onChange={(event) => setPromptVersionId(event.target.value)}
                className="h-8 max-w-[200px] truncate rounded-lg border border-[#242A35] bg-[#141820] px-2.5 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] shrink-0"
              >
                <option value="">Published instructions</option>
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
                <option value="">Published policies</option>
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
                  <div key={`${message.role}-${index}`} className="group relative ml-auto max-w-[85%] select-text rounded-2xl bg-[#DCE6F2] px-4 py-2.5 pr-11 text-xs font-medium text-[#0B0D12]">
                    <span className="whitespace-pre-wrap">{message.content}</span>
                    <TestLabCopyButton text={message.content} className="absolute right-2 top-2" />
                  </div>
                ) : (
                  <div key={`${message.role}-${index}`} className="group relative max-w-[90%] select-text rounded-2xl border border-[#242A35] bg-[#141820] p-4 pr-12 text-xs leading-relaxed text-[#F5F6F8]">
                    <div className="mb-1 text-[10px] font-semibold text-[#8B93A1]">Fin AI · Previous turn</div>
                    <div className="whitespace-pre-wrap">{message.content}</div>
                    <TestLabCopyButton text={message.content} className="absolute right-2 top-2" />
                  </div>
                ))}

                {result ? (
                  <div className="max-w-[90%]">
                    <div className="mb-2 flex items-center gap-2 text-[11px] text-[#8B93A1]">
                      <Bot className="h-4 w-4 text-[#DCE6F2]" />
                      <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
                      <span className={`rounded-md border px-2 py-0.5 text-[10px] font-semibold ${statusClass[result.outcome]}`}>
                        {outcomeLabel[result.outcome]}
                      </span>
                    </div>
                    <div className="group relative select-text whitespace-pre-wrap rounded-2xl border border-[#242A35] bg-[#141820] p-4 pr-12 text-xs leading-relaxed text-[#F5F6F8]">
                      {testResultMessage(result)}
                      <TestLabCopyButton
                        text={testResultMessage(result)}
                        className="absolute right-2 top-2"
                      />
                    </div>
                    {result.outcome === "HANDOFF" && (
                      <p className="mt-1.5 text-[10px] text-[#8B93A1]">
                        Đây là kết quả kiểm thử; chưa có cuộc hội thoại nào được chuyển cho nhân viên.
                      </p>
                    )}
                    {!result.answer && result.reason && (
                      <p className="mt-1.5 break-all text-[10px] text-[#8B93A1]">
                        Mã kỹ thuật: {result.reason}
                      </p>
                    )}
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
                    <div className="group relative ml-auto max-w-[85%] select-text rounded-2xl bg-[#DCE6F2] px-4 py-2.5 pr-11 text-xs font-medium text-[#0B0D12]">
                      <span className="whitespace-pre-wrap">{pendingQuestion}</span>
                      <TestLabCopyButton text={pendingQuestion} className="absolute right-2 top-2" />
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
                    <MessageSquareText className="mx-auto h-7 w-7 text-[#8B93A1]" />
                    <h2 className="mt-3 text-sm font-semibold text-[#F5F6F8]">Try a customer question</h2>
                    <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                      Ask a question your customers commonly send. This preview never sends a message to a real customer.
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

          <TestLabEvaluationInspector
            result={result}
            activeRun={activeRun}
            feedbackSaving={feedbackSaving}
            goldenCreating={goldenCreating}
            hasSavedTestCase={Boolean(activeGoldenCase)}
            onSetFeedback={(feedback) => void setFeedback(feedback)}
            onCreateGoldenCase={() => void createGoldenCase()}
            onOpenPolicies={onOpenPolicies}
          />
        </div>
      )}
    </div>
  );
}
