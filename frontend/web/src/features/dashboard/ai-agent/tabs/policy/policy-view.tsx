"use client";

import { useEffect, useMemo, useState } from "react";
import {
  CheckCircle2,
  ChevronDown,
  FlaskConical,
  Play,
  Plus,
  Save,
  Search,
  Send,
  Shield,
  ShieldAlert,
  X,
  Zap,
} from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type PolicyRule,
  type PolicyVersion,
  type PolicySimulationResult,
} from "@/services/fin-ai-test-lab.service";

import { AgentTabHeader } from "../../components/shared/agent-tab-header";
import { PublishedVersionBanner } from "../../components/shared/published-version-banner";
import { StatMetricCard } from "../../components/shared/stat-metric-card";
import { VersionHistorySidebar } from "../../components/shared/version-history-sidebar";

import { emptyRule, type PolicyPresetTemplate } from "./policy-constants";
import { PolicyPresetsDropdown } from "./policy-presets-dropdown";
import { PolicyRuleCard } from "./policy-rule-card";

interface PolicyViewProps {
  onOpenTestLab?: () => void;
}

export function PolicyView({ onOpenTestLab }: PolicyViewProps) {
  const [versions, setVersions] = useState<PolicyVersion[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [rules, setRules] = useState<PolicyRule[]>([emptyRule()]);
  const [note, setNote] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [rollingBackId, setRollingBackId] = useState<string | null>(null);
  const [simulationStage, setSimulationStage] = useState<"PRE" | "POST">("PRE");
  const [simulationText, setSimulationText] = useState("");
  const [simulationResult, setSimulationResult] = useState<PolicySimulationResult | null>(null);
  const [simulating, setSimulating] = useState(false);

  // Filters & Search for Rules in currently selected version
  const [searchQuery, setSearchQuery] = useState("");
  const [stageFilter, setStageFilter] = useState<"ALL" | "PRE" | "POST">("ALL");
  const [actionFilter, setActionFilter] = useState<"ALL" | "FORCE_HANDOFF" | "BLOCK" | "REDACT">("ALL");

  const selected = useMemo(
    () => versions.find((item) => item.id === selectedId) ?? null,
    [versions, selectedId]
  );
  const editable = !selected || selected.status === "DRAFT";

  const choose = (version: PolicyVersion) => {
    setSelectedId(version.id);
    setRules(version.rules && version.rules.length > 0 ? version.rules : [emptyRule()]);
    setNote(version.note ?? "");
  };

  useEffect(() => {
    let cancelled = false;
    async function fetchData() {
      try {
        const items = await finAiTestLabService.listPolicyVersions();
        if (cancelled) return;
        setVersions(items);
        const first =
          items.find((item) => item.status === "DRAFT") ??
          items.find((item) => item.status === "PUBLISHED") ??
          items[0];
        if (first) {
          choose(first);
        }
      } catch {
        if (!cancelled) toast.error("Không thể tải danh sách Policy versions. Hãy kiểm tra kết nối AI service.");
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    void fetchData();
    return () => {
      cancelled = true;
    };
  }, []);

  const updateRule = (index: number, patch: Partial<PolicyRule>) => {
    setRules((items) =>
      items.map((item, i) => (i === index ? { ...item, ...patch } : item))
    );
  };

  const deleteRule = (index: number) => {
    setRules((items) => {
      const updated = items.filter((_, i) => i !== index);
      return updated.length > 0 ? updated : [emptyRule()];
    });
  };

  const addPhraseToRule = (index: number, phrase: string) => {
    const trimmed = phrase.trim();
    if (!trimmed) return;
    setRules((items) =>
      items.map((item, i) => {
        if (i !== index) return item;
        if (item.phrases.includes(trimmed)) return item;
        return { ...item, phrases: [...item.phrases, trimmed] };
      })
    );
  };

  const removePhraseFromRule = (ruleIndex: number, phraseIndex: number) => {
    setRules((items) =>
      items.map((item, i) => {
        if (i !== ruleIndex) return item;
        return {
          ...item,
          phrases: item.phrases.filter((_, pIdx) => pIdx !== phraseIndex),
        };
      })
    );
  };

  const createDraft = () => {
    setSelectedId(null);
    setRules([emptyRule()]);
    setNote("");
    toast.info("Đã tạo phiên bản Policy Draft mới.");
  };

  const createDraftFromCurrent = () => {
    if (!selected) return;
    setSelectedId(null);
    setRules(selected.rules.map((r) => ({ ...r, phrases: [...r.phrases] })));
    setNote(`Bản nháp kế thừa từ v${selected.version}`);
    toast.success(`Đã sao chép cấu hình từ v${selected.version} sang bản nháp mới.`);
  };

  const applyTemplate = (template: PolicyPresetTemplate) => {
    setRules((items) => {
      if (items.length === 1 && !items[0].code && items[0].phrases.length === 0) {
        return [{ ...template.rule, phrases: [...template.rule.phrases] }];
      }
      return [...items, { ...template.rule, phrases: [...template.rule.phrases] }];
    });
    toast.success(`Đã thêm quy tắc mẫu: ${template.title}`);
  };

  const validRules = () => {
    if (rules.length === 0) return false;
    return rules.every((rule) => {
      const validCode = /^[a-z0-9][a-z0-9_-]*$/.test(rule.code.trim());
      const hasPhrases = rule.phrases.some((p) => p.trim().length > 0);
      return validCode && hasPhrases;
    });
  };

  const save = async () => {
    if (!validRules()) {
      toast.error(
        "Mỗi rule cần có mã định danh (chữ thường, gạch ngang, ví dụ: legal-advice) và ít nhất 1 cụm từ khóa."
      );
      return;
    }
    setSaving(true);
    try {
      const sanitizedRules: PolicyRule[] = rules.map((r) => ({
        ...r,
        code: r.code.trim(),
        priority: Number(r.priority) || 0,
        phrases: r.phrases.map((p) => p.trim()).filter(Boolean),
      }));

      const result = selectedId
        ? await finAiTestLabService.updatePolicy(selectedId, sanitizedRules, note.trim() || undefined)
        : await finAiTestLabService.createPolicy(sanitizedRules, note.trim() || undefined);

      const refreshed = await finAiTestLabService.listPolicyVersions();
      setVersions(refreshed);
      choose(result);
      toast.success(
        selectedId
          ? `Đã tạo Policy revision v${result.version}; revision trước được lưu trong lịch sử.`
          : "Đã lưu bản nháp Policy thành công."
      );
    } catch {
      toast.error("Không thể lưu Policy. Yêu cầu quyền Owner hoặc Admin workspace.");
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    if (!selectedId) {
      toast.error("Hãy lưu bản nháp trước khi phát hành.");
      return;
    }
    setPublishing(true);
    try {
      const result = await finAiTestLabService.publishPolicy(selectedId);
      setVersions((items) => [result, ...items.filter((item) => item.id !== result.id)]);
      choose(result);
      toast.success(`Đã phát hành Policy v${result.version} thành công! Quy tắc đã có hiệu lực.`);
    } catch {
      toast.error("Không thể phát hành Policy. Hãy kiểm tra lại quyền.");
    } finally {
      setPublishing(false);
    }
  };

  const handleRollback = async (version: PolicyVersion) => {
    setRollingBackId(version.id);
    try {
      const draft = await finAiTestLabService.rollbackPolicy(version.id);
      setVersions((items) => [draft, ...items.filter((it) => it.id !== draft.id)]);
      choose(draft);
      toast.success(`Đã tạo bản nháp Rollback từ v${version.version}.`);
    } catch {
      toast.error("Không thể rollback phiên bản này.");
    } finally {
      setRollingBackId(null);
    }
  };

  const simulate = async () => {
    if (!selectedId || !simulationText.trim()) return;
    setSimulating(true);
    try {
      setSimulationResult(
        await finAiTestLabService.simulatePolicy(selectedId, simulationStage, simulationText.trim())
      );
    } catch {
      toast.error("Không thể mô phỏng Policy. Hãy lưu bản nháp trước và thử lại.");
    } finally {
      setSimulating(false);
    }
  };

  // Filtered rules in current view
  const filteredRules = useMemo(() => {
    return rules.filter((rule) => {
      if (stageFilter !== "ALL" && rule.stage !== stageFilter) return false;
      if (actionFilter !== "ALL" && rule.action !== actionFilter) return false;
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase();
        const codeMatch = rule.code.toLowerCase().includes(q);
        const phraseMatch = rule.phrases.some((p) => p.toLowerCase().includes(q));
        if (!codeMatch && !phraseMatch) return false;
      }
      return true;
    });
  }, [rules, stageFilter, actionFilter, searchQuery]);

  const preCount = rules.filter((r) => r.stage === "PRE").length;
  const postCount = rules.filter((r) => r.stage === "POST").length;
  const enabledCount = rules.filter((r) => r.enabled).length;

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* 1. Page Header */}
      <AgentTabHeader
        badgeText="Deterministic Policies & Guardrails"
        tagText="Zero-LLM Latency"
        title="Chính Sách & Quy Tắc An Toàn (Policies)"
        description="Quy định bắt buộc được kiểm tra xác định trước khi tìm kiếm tri thức (PRE) hoặc trước khi trả lời (POST). Đảm bảo an toàn tuyệt đối, tuân thủ pháp lý và ngăn ngừa rủi ro cho Fin AI."
        icon={<Shield className="h-4.5 w-4.5" />}
        onOpenTestLab={onOpenTestLab}
        primaryAction={{
          label: "Tạo Policy Draft mới",
          onClick: createDraft,
        }}
      />

      {/* 2. Top Stats Overview Bar */}
      <div className="grid grid-cols-2 gap-3.5 sm:grid-cols-4">
        <StatMetricCard
          title="Tổng số quy tắc"
          value={rules.length}
          unit="rules"
          icon={<Shield className="h-4 w-4 text-[#B5BBC5]" />}
        />

        <StatMetricCard
          title="Giai đoạn PRE"
          value={preCount}
          unit="chặn sớm"
          badge={{ label: "Trước Retrieval", variant: "indigo" }}
        />

        <StatMetricCard
          title="Giai đoạn POST"
          value={postCount}
          unit="lọc kết quả"
          badge={{ label: "Trước Gửi tin", variant: "indigo" }}
        />

        <StatMetricCard
          title="Đang kích hoạt"
          value={enabledCount}
          unit={`/ ${rules.length} hoạt động`}
          valueClassName="text-lg font-bold text-emerald-400 tracking-tight"
          icon={<CheckCircle2 className="h-4 w-4 text-emerald-400" />}
        />
      </div>

      {/* 3. Read-Only Notice Banner if viewing PUBLISHED version */}
      {!editable && selected && (
        <PublishedVersionBanner
          version={selected.version}
          typeLabel="Policy"
          onCreateDraftFromCurrent={createDraftFromCurrent}
        />
      )}

      {/* 4. Main Two-Column Layout: Rules Editor + Version History */}
      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_310px]">
        {/* Left Column: Rules Management */}
        <div className="space-y-5">
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-5">
            {/* Section Header */}
            <div className="flex flex-col gap-3.5 border-b border-[#242A35] pb-4.5 sm:flex-row sm:items-center sm:justify-between">
              <div className="flex items-center gap-3">
                <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
                  <Shield className="h-4.5 w-4.5" />
                </span>
                <div>
                  <div className="flex items-center gap-2">
                    <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
                      {selected ? `Policy Version v${selected.version}` : "Policy Bản Nháp Mới"}
                    </h2>
                    {selected ? (
                      <span
                        className={`inline-flex items-center rounded-lg border px-2 py-0.5 text-[10px] font-semibold ${
                          selected.status === "PUBLISHED"
                            ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400"
                            : selected.status === "DRAFT"
                            ? "border-amber-500/30 bg-amber-500/10 text-amber-400"
                            : "border-[#242A35] bg-[#191E28] text-[#8B93A1]"
                        }`}
                      >
                        {selected.status}
                      </span>
                    ) : (
                      <span className="rounded-lg border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-[10px] font-semibold text-amber-400">
                        DRAFT CHƯA LƯU
                      </span>
                    )}
                  </div>
                  <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
                    {editable
                      ? "Chỉnh sửa mã định danh, giai đoạn kiểm tra, hành động và cụm từ khóa kích hoạt"
                      : "Chế độ xem chi tiết quy tắc đã xuất bản"}
                  </p>
                </div>
              </div>

              {/* Action Buttons for Rules */}
              {editable && (
                <div className="flex items-center gap-2">
                  <PolicyPresetsDropdown onApply={applyTemplate} />

                  <button
                    type="button"
                    onClick={() => setRules((items) => [...items, emptyRule()])}
                    className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-3 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    <span>Thêm quy tắc</span>
                  </button>
                </div>
              )}
            </div>

            {/* Filter and Search Bar for Rules */}
            <div className="flex flex-col gap-3 pt-1">
              {/* Search Bar */}
              <div className="relative w-full">
                <Search className="absolute left-3 top-2.5 h-4 w-4 text-[#8B93A1]" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Tìm quy tắc theo mã slug hoặc từ khóa..."
                  className="h-9 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] pl-9 pr-8 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                />
                {searchQuery && (
                  <button
                    type="button"
                    onClick={() => setSearchQuery("")}
                    className="absolute right-2.5 top-2.5 text-[#8B93A1] hover:text-[#F5F6F8] cursor-pointer"
                  >
                    <X className="h-4 w-4" />
                  </button>
                )}
              </div>

              {/* Segmented Filters & Stats Counter */}
              <div className="flex flex-wrap items-center justify-between gap-2.5">
                <div className="flex flex-wrap items-center gap-2">
                  {/* Stage Segmented Control */}
                  <div className="flex h-8 items-center rounded-lg border border-[#242A35] bg-[#0B0D12] p-0.5 text-xs">
                    <span className="px-2 text-[10px] uppercase font-semibold text-[#8B93A1] whitespace-nowrap">
                      Stage
                    </span>
                    {(["ALL", "PRE", "POST"] as const).map((stage) => (
                      <button
                        key={stage}
                        type="button"
                        onClick={() => setStageFilter(stage)}
                        className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2] ${
                          stageFilter === stage
                            ? "bg-[#191E28] text-[#F5F6F8] font-semibold border border-[#343D4C]"
                            : "text-[#8B93A1] hover:text-[#F5F6F8]"
                        }`}
                      >
                        {stage}
                      </button>
                    ))}
                  </div>

                  {/* Action Segmented Control */}
                  <div className="flex h-8 items-center rounded-lg border border-[#242A35] bg-[#0B0D12] p-0.5 text-xs">
                    <span className="px-2 text-[10px] uppercase font-semibold text-[#8B93A1] whitespace-nowrap">
                      Action
                    </span>
                    {(["ALL", "FORCE_HANDOFF", "BLOCK", "REDACT"] as const).map((act) => (
                      <button
                        key={act}
                        type="button"
                        onClick={() => setActionFilter(act)}
                        className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2] ${
                          actionFilter === act
                            ? "bg-[#191E28] text-[#F5F6F8] font-semibold border border-[#343D4C]"
                            : "text-[#8B93A1] hover:text-[#F5F6F8]"
                        }`}
                      >
                        {act === "ALL"
                          ? "Tất cả"
                          : act === "FORCE_HANDOFF"
                          ? "Handoff"
                          : act === "BLOCK"
                          ? "Block"
                          : "Redact"}
                      </button>
                    ))}
                  </div>

                  {(stageFilter !== "ALL" || actionFilter !== "ALL" || searchQuery.trim()) && (
                    <button
                      type="button"
                      onClick={() => {
                        setStageFilter("ALL");
                        setActionFilter("ALL");
                        setSearchQuery("");
                      }}
                      className="text-[11px] text-[#8B93A1] hover:text-[#F5F6F8] whitespace-nowrap cursor-pointer px-1.5"
                    >
                      Đặt lại
                    </button>
                  )}
                </div>

                <div className="flex items-center gap-1.5 text-xs text-[#8B93A1] whitespace-nowrap font-mono">
                  <span>Hiển thị</span>
                  <span className="font-bold text-[#F5F6F8]">{filteredRules.length}</span>
                  <span>/</span>
                  <span>{rules.length} quy tắc</span>
                </div>
              </div>
            </div>

            {/* Rules List */}
            <div className="space-y-4 pt-2">
              {filteredRules.length === 0 ? (
                <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-[#242A35] p-10 text-center bg-[#0B0D12]">
                  <ShieldAlert className="h-8 w-8 text-[#8B93A1] mb-2" />
                  <p className="text-sm font-bold text-[#F5F6F8] tracking-tight">Không tìm thấy quy tắc nào</p>
                  <p className="mt-1 text-xs text-[#8B93A1]">
                    Hãy điều chỉnh bộ lọc hoặc nhấn &quot;Thêm quy tắc&quot; để thiết lập.
                  </p>
                </div>
              ) : (
                filteredRules.map((rule, idx) => {
                  const actualIndex = rules.indexOf(rule);

                  return (
                    <PolicyRuleCard
                      key={actualIndex >= 0 ? actualIndex : idx}
                      rule={rule}
                      index={actualIndex >= 0 ? actualIndex : idx}
                      editable={editable}
                      onUpdate={(patch) => updateRule(actualIndex, patch)}
                      onDelete={() => deleteRule(actualIndex)}
                      onAddPhrase={(p) => addPhraseToRule(actualIndex, p)}
                      onRemovePhrase={(pIdx) => removePhraseFromRule(actualIndex, pIdx)}
                    />
                  );
                })
              )}
            </div>

            {/* Note and Actions for Draft */}
            <div className="pt-4.5 border-t border-[#242A35] space-y-4">
              <div>
                <label className="block text-xs font-semibold text-[#8B93A1] mb-1.5">
                  Ghi chú phiên bản (Audit Note)
                </label>
                <input
                  type="text"
                  disabled={!editable}
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  placeholder="Ví dụ: Bổ sung quy tắc handoff cho khiếu nại tài chính và chặn từ ngữ bạo lực..."
                  className="w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-4 py-2.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
                />
              </div>

              {editable && (
                <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                  <div className="text-xs text-[#8B93A1]">
                    * Các thay đổi chỉ có hiệu lực với khách hàng sau khi nhấn{" "}
                    <strong className="text-[#F5F6F8]">Phát hành (Publish)</strong>.
                  </div>

                  <div className="flex items-center gap-2.5">
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => void save()}
                      className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-4 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                    >
                      <Save className="h-3.5 w-3.5" />
                      <span>{saving ? "Đang lưu…" : "Lưu Bản Nháp (Draft)"}</span>
                    </button>

                    {selected?.status === "DRAFT" && (
                      <button
                        type="button"
                        disabled={publishing}
                        onClick={() => void publish()}
                        className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
                      >
                        <Send className="h-3.5 w-3.5" />
                        <span>{publishing ? "Đang xuất bản…" : "Phát hành (Publish)"}</span>
                      </button>
                    )}
                  </div>
                </div>
              )}
            </div>
          </section>

          {/* Policy Simulation Console */}
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-4">
            <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-[#242A35] pb-4">
              <div className="flex items-center gap-3">
                <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
                  <FlaskConical className="h-4 w-4" />
                </span>
                <div>
                  <div className="flex items-center gap-2">
                    <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
                      Mô Phỏng & Kiểm Thử Xác Định
                    </h2>
                    <span className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[10px] font-mono border border-emerald-500/30 bg-emerald-500/10 text-emerald-400 font-medium">
                      <Zap className="h-3 w-3" />
                      Zero-LLM ~2ms
                    </span>
                  </div>
                  <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
                    Kiểm tra câu hỏi thử nghiệm với các quy tắc xác định của phiên bản hiện tại trước khi xuất bản.
                  </p>
                </div>
              </div>
            </div>

            <div className="flex flex-col sm:flex-row items-stretch gap-2.5">
              <div className="relative shrink-0 sm:w-44">
                <select
                  value={simulationStage}
                  onChange={(event) => setSimulationStage(event.target.value as "PRE" | "POST")}
                  className="h-10 w-full appearance-none rounded-lg border border-[#242A35] bg-[#0B0D12] pl-3 pr-8 text-xs font-medium text-[#F5F6F8] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] cursor-pointer"
                >
                  <option value="PRE">Stage: PRE (Trước Retrieval)</option>
                  <option value="POST">Stage: POST (Sau Tạo nháp)</option>
                </select>
                <ChevronDown className="pointer-events-none absolute right-2.5 top-3.5 h-3.5 w-3.5 text-[#8B93A1]" />
              </div>

              <div className="relative flex-1 min-w-0">
                <input
                  value={simulationText}
                  onChange={(event) => {
                    setSimulationText(event.target.value);
                    setSimulationResult(null);
                  }}
                  onKeyDown={(e) => {
                    if (e.key === "Enter" && selectedId && simulationText.trim() && !simulating) {
                      e.preventDefault();
                      void simulate();
                    }
                  }}
                  placeholder="Nhập câu thử nghiệm, ví dụ: Tôi muốn gặp nhân viên hỗ trợ ngay..."
                  className="h-10 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-3.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                />
                {simulationText && (
                  <button
                    type="button"
                    onClick={() => {
                      setSimulationText("");
                      setSimulationResult(null);
                    }}
                    className="absolute right-2.5 top-3 text-[#8B93A1] hover:text-[#F5F6F8] p-0.5 rounded cursor-pointer"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>

              <button
                type="button"
                disabled={!selectedId || !simulationText.trim() || simulating}
                onClick={() => void simulate()}
                className="h-10 inline-flex items-center justify-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
              >
                <Play className="h-3 w-3 fill-current" />
                <span>{simulating ? "Đang chạy…" : "Kiểm tra"}</span>
              </button>
            </div>

            {!selectedId && (
              <div className="flex items-center gap-2 rounded-lg border border-amber-500/25 bg-amber-500/10 p-3 text-xs text-amber-300">
                <span>Vui lòng lưu bản nháp Policy để có thể chạy mô phỏng chính sách.</span>
              </div>
            )}

            {simulationResult && (
              <div
                className={`rounded-xl border p-4.5 transition-colors duration-150 ease-out ${
                  simulationResult.matched
                    ? "border-amber-500/30 bg-amber-500/8"
                    : "border-emerald-500/30 bg-emerald-500/8"
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/6 pb-3">
                  <div className="flex items-center gap-2">
                    <span
                      className={`inline-flex items-center gap-1.5 rounded-md px-2 py-0.5 text-xs font-bold tracking-tight ${
                        simulationResult.matched
                          ? "bg-amber-500/20 text-amber-300 border border-amber-500/40"
                          : "bg-emerald-500/20 text-emerald-300 border border-emerald-500/40"
                      }`}
                    >
                      {simulationResult.matched ? "TRIGGERED" : "PASSED"}
                    </span>
                    <span className="text-xs font-medium text-[#F5F6F8]">
                      {simulationResult.matched
                        ? `Khớp hành động ${simulationResult.action}`
                        : "Không có quy tắc nào bị kích hoạt"}
                    </span>
                  </div>

                  {simulationResult.matched_rule_code && (
                    <div className="flex items-center gap-1.5 text-xs text-[#8B93A1]">
                      <span>Mã quy tắc:</span>
                      <code className="rounded border border-[#242A35] bg-[#0B0D12] px-2 py-0.5 font-mono text-xs text-[#DCE6F2]">
                        {simulationResult.matched_rule_code}
                      </code>
                    </div>
                  )}
                </div>

                <div className="mt-3 text-xs leading-relaxed text-[#B5BBC5]">
                  {simulationResult.explanation}
                </div>
              </div>
            )}
          </section>
        </div>

        {/* Right Column: Version History Sidebar */}
        <VersionHistorySidebar
          title="Lịch sử Policy"
          versions={versions}
          selectedId={selectedId}
          loading={loading}
          rollingBackId={rollingBackId}
          onSelect={choose}
          onRollback={(v) => void handleRollback(v)}
          renderSubtitle={(v) => (
            <p className="mt-1.5 line-clamp-2 text-xs text-[#B5BBC5] leading-relaxed">
              {v.note || `${v.rules.length} quy tắc chính sách`}
            </p>
          )}
          renderExtraMeta={(v) => <span className="text-[#8B93A1]">{v.rules.length} rules</span>}
        />
      </div>
    </div>
  );
}
