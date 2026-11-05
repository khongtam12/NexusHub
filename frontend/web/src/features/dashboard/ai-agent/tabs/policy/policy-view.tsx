"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowDownUp,
  CheckCircle2,
  ChevronDown,
  ChevronsDownUp,
  ChevronsUpDown,
  HelpCircle,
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

  // Simulation Console State
  const [simulationStage, setSimulationStage] = useState<"PRE" | "POST">("PRE");
  const [simulationText, setSimulationText] = useState("");
  const [simulationResult, setSimulationResult] = useState<PolicySimulationResult | null>(null);
  const [simulating, setSimulating] = useState(false);
  const [highlightedRuleCode, setHighlightedRuleCode] = useState<string | null>(null);
  const [showSimulator, setShowSimulator] = useState(true);

  // Filters & Search for Rules in currently selected version
  const [searchQuery, setSearchQuery] = useState("");
  const [stageFilter, setStageFilter] = useState<"ALL" | "PRE" | "POST">("ALL");
  const [actionFilter, setActionFilter] = useState<"ALL" | "FORCE_HANDOFF" | "BLOCK" | "REDACT">("ALL");
  const [sortBy, setSortBy] = useState<"PRIORITY" | "ORIGINAL">("PRIORITY");
  const [allExpanded, setAllExpanded] = useState<boolean | null>(null);

  const rulesListRef = useRef<HTMLDivElement>(null);
  const highlightTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  const selected = useMemo(
    () => versions.find((item) => item.id === selectedId) ?? null,
    [versions, selectedId]
  );
  const editable = !selected || selected.status === "DRAFT";

  // Check if current draft has unsaved changes compared to selected version
  const isDirty = useMemo(() => {
    if (!selected) return rules.length > 1 || rules[0]?.code !== "" || note !== "";
    const rulesMatch = JSON.stringify(rules) === JSON.stringify(selected.rules);
    const noteMatch = (note.trim() || "") === (selected.note || "");
    return !rulesMatch || !noteMatch;
  }, [rules, note, selected]);

  const choose = (version: PolicyVersion) => {
    setSelectedId(version.id);
    setRules(version.rules && version.rules.length > 0 ? version.rules : [emptyRule()]);
    setNote(version.note ?? "");
    setSimulationResult(null);
    setHighlightedRuleCode(null);
    setAllExpanded(null);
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
        if (!cancelled) toast.error("Unable to load policy versions. Check AI service connectivity.");
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    void fetchData();
    return () => {
      cancelled = true;
      if (highlightTimeoutRef.current) clearTimeout(highlightTimeoutRef.current);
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
    setSimulationResult(null);
    setHighlightedRuleCode(null);
    setAllExpanded(null);
    toast.info("Created new policy draft.");
  };

  const createDraftFromCurrent = () => {
    if (!selected) return;
    setSelectedId(null);
    setRules(selected.rules.map((r) => ({ ...r, phrases: [...r.phrases] })));
    setNote(`Draft inherited from v${selected.version}`);
    setSimulationResult(null);
    setHighlightedRuleCode(null);
    setAllExpanded(null);
    toast.success(`Copied configuration from Policy v${selected.version} to new draft.`);
  };

  const applyTemplate = (template: PolicyPresetTemplate) => {
    setRules((items) => {
      if (items.length === 1 && !items[0].code && items[0].phrases.length === 0) {
        return [{ ...template.rule, phrases: [...template.rule.phrases] }];
      }
      return [...items, { ...template.rule, phrases: [...template.rule.phrases] }];
    });
    toast.success(`Added preset rule: ${template.title}`);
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
        "Each rule requires a valid slug (lowercase, dashes, e.g. legal-advice) and at least 1 keyword phrase."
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
          ? `Created Policy revision v${result.version}; previous revision saved to history.`
          : "Saved draft policy successfully."
      );
    } catch {
      toast.error("Unable to save Policy. Workspace Owner or Admin permission required.");
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    if (!selectedId) {
      toast.error("Please save a draft before publishing.");
      return;
    }
    setPublishing(true);
    try {
      const result = await finAiTestLabService.publishPolicy(selectedId);
      setVersions((items) => [result, ...items.filter((item) => item.id !== result.id)]);
      choose(result);
      toast.success(`Published Policy v${result.version} successfully! Rules are now active.`);
    } catch {
      toast.error("Unable to publish Policy. Please check permissions.");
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
      toast.success(`Created rollback draft from v${version.version}.`);
    } catch {
      toast.error("Unable to rollback this version.");
    } finally {
      setRollingBackId(null);
    }
  };

  // Sync simulator stage with gate filter selection
  const handleStageFilterChange = (newStage: "ALL" | "PRE" | "POST") => {
    setStageFilter(newStage);
    if (newStage === "PRE") {
      setSimulationStage("PRE");
    } else if (newStage === "POST") {
      setSimulationStage("POST");
    }
  };

  const simulate = async () => {
    if (!selectedId || !simulationText.trim()) return;
    setSimulating(true);
    try {
      const res = await finAiTestLabService.simulatePolicy(selectedId, simulationStage, simulationText.trim());
      setSimulationResult(res);
      if (res.matched && res.matched_rule_code) {
        setHighlightedRuleCode(res.matched_rule_code);
        toast.info(`Rule #${res.matched_rule_code} was triggered!`);
      } else {
        setHighlightedRuleCode(null);
      }
    } catch {
      toast.error("Unable to simulate Policy. Save a draft first and retry.");
    } finally {
      setSimulating(false);
    }
  };

  const scrollToHighlightedRule = () => {
    if (!highlightedRuleCode || !rulesListRef.current) return;
    const el = rulesListRef.current.querySelector(`[data-rule-code="${highlightedRuleCode}"]`);
    if (el) {
      el.scrollIntoView({ behavior: "smooth", block: "center" });

      // Highlight auto-clears after 3.5 seconds
      if (highlightTimeoutRef.current) clearTimeout(highlightTimeoutRef.current);
      highlightTimeoutRef.current = setTimeout(() => {
        setHighlightedRuleCode(null);
      }, 3500);
    }
  };

  // Compute preview redacted text for REDACT simulation results
  const previewRedactedText = useMemo(() => {
    if (!simulationResult || simulationResult.action !== "REDACT" || !simulationText.trim()) return null;
    let text = simulationText;
    const matchedRule = rules.find((r) => r.code === simulationResult.matched_rule_code);
    if (matchedRule && matchedRule.phrases.length > 0) {
      matchedRule.phrases.forEach((phrase) => {
        if (phrase.trim()) {
          const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
          const regex = new RegExp(escaped, "gi");
          text = text.replace(regex, "[REDACTED]");
        }
      });
    } else {
      text = text.replace(/([0-9]{4,}|otp|pin|pass|key)/gi, "[REDACTED]");
    }
    return text;
  }, [simulationResult, simulationText, rules]);

  // Counts
  const preCount = rules.filter((r) => r.stage === "PRE").length;
  const postCount = rules.filter((r) => r.stage === "POST").length;
  const enabledCount = rules.filter((r) => r.enabled).length;
  const handoffCount = rules.filter((r) => r.action === "FORCE_HANDOFF").length;
  const blockCount = rules.filter((r) => r.action === "BLOCK").length;
  const redactCount = rules.filter((r) => r.action === "REDACT").length;

  // Filtered & Sorted rules in current view
  const filteredRules = useMemo(() => {
    const list = rules.filter((rule) => {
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

    if (sortBy === "PRIORITY") {
      list.sort((a, b) => b.priority - a.priority);
    }
    return list;
  }, [rules, stageFilter, actionFilter, searchQuery, sortBy]);

  const existingCodes = useMemo(() => rules.map((r) => r.code), [rules]);

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* 1. Page Header */}
      <AgentTabHeader
        badgeText="Deterministic Policies & Guardrails"
        tagText="Zero-LLM Latency"
        title="Policies & Guardrails"
        description="Deterministic two-stage safety guardrails: Pre-Retrieval early stop (Gate 1: PRE) and Post-Generation PII/data redaction (Gate 2: POST)."
        icon={<Shield className="h-4.5 w-4.5" />}
        onOpenTestLab={onOpenTestLab}
        primaryAction={{
          label: "Create Policy Draft",
          onClick: createDraft,
        }}
      />

      {/* 2. Top Interactive KPI Cards (Click to Filter) */}
      <div className="grid grid-cols-2 gap-3.5 sm:grid-cols-4">
        <button
          type="button"
          onClick={() => handleStageFilterChange("ALL")}
          className={`text-left transition-all duration-150 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
            stageFilter === "ALL" ? "ring-1 ring-[#DCE6F2]" : ""
          }`}
        >
          <StatMetricCard
            title="Total Rules"
            value={rules.length}
            unit="rules"
            icon={<Shield className="h-4 w-4 text-[#B5BBC5]" />}
          />
        </button>

        <button
          type="button"
          onClick={() => handleStageFilterChange("PRE")}
          className={`text-left transition-all duration-150 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400 ${
            stageFilter === "PRE" ? "ring-1 ring-sky-400" : ""
          }`}
        >
          <StatMetricCard
            title="Gate 1: PRE-Retrieval"
            value={preCount}
            unit="early stop"
            badge={{ label: "Pre-Retrieval", variant: "indigo" }}
          />
        </button>

        <button
          type="button"
          onClick={() => handleStageFilterChange("POST")}
          className={`text-left transition-all duration-150 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-purple-400 ${
            stageFilter === "POST" ? "ring-1 ring-purple-400" : ""
          }`}
        >
          <StatMetricCard
            title="Gate 2: POST-Generation"
            value={postCount}
            unit="data redaction"
            badge={{ label: "Post-Generation", variant: "indigo" }}
          />
        </button>

        <button
          type="button"
          onClick={() => handleStageFilterChange("ALL")}
          className={`text-left transition-all duration-150 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400`}
        >
          <StatMetricCard
            title="Active Rules"
            value={enabledCount}
            unit={`/ ${rules.length} active`}
            valueClassName="text-lg font-bold text-emerald-400 tracking-tight"
            icon={<CheckCircle2 className="h-4 w-4 text-emerald-400" />}
          />
        </button>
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
        {/* Left Column: Rules Management & Simulation */}
        <div className="space-y-5">
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-4.5">
            {/* Version Status & Toolbar Header */}
            <div className="flex flex-col gap-3.5 border-b border-[#242A35] pb-4 sm:flex-row sm:items-center sm:justify-between">
              <div className="flex items-center gap-3">
                <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
                  <Shield className="h-4.5 w-4.5" />
                </span>
                <div>
                  <div className="flex items-center gap-2">
                    <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
                      {selected ? `Policy Version v${selected.version}` : "New Policy Draft"}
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
                        UNSAVED DRAFT
                      </span>
                    )}
                  </div>
                  <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
                    {editable
                      ? "Configure deterministic guardrails. Rules are evaluated in descending priority order."
                      : "Viewing published policy version (Read-only)."}
                  </p>
                </div>
              </div>

              {/* Action Buttons for Rules */}
              {editable && (
                <div className="flex items-center gap-2">
                  <PolicyPresetsDropdown existingRuleCodes={existingCodes} onApply={applyTemplate} />

                  <button
                    type="button"
                    onClick={() => {
                      setRules((items) => [...items, emptyRule()]);
                      setAllExpanded(true);
                    }}
                    className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    <span>Add Rule</span>
                  </button>
                </div>
              )}
            </div>

            {/* Compact 1-Line Segmented Control for Gate Navigation */}
            <div className="flex items-center justify-between gap-3">
              <div className="inline-flex h-8 items-center rounded-lg border border-[#242A35] bg-[#0B0D12] p-0.5 text-xs">
                <button
                  type="button"
                  onClick={() => handleStageFilterChange("ALL")}
                  className={`h-7 rounded-md px-3 text-xs font-semibold whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                    stageFilter === "ALL"
                      ? "bg-[#191E28] text-[#F5F6F8] border border-[#343D4C] shadow-sm"
                      : "text-[#8B93A1] hover:text-[#F5F6F8]"
                  }`}
                >
                  All Rules ({rules.length})
                </button>
                <button
                  type="button"
                  onClick={() => handleStageFilterChange("PRE")}
                  className={`h-7 rounded-md px-3 text-xs font-semibold whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                    stageFilter === "PRE"
                      ? "bg-[#191E28] text-sky-400 border border-sky-500/40 shadow-sm"
                      : "text-[#8B93A1] hover:text-sky-300"
                  }`}
                >
                  Gate 1: PRE ({preCount})
                </button>
                <button
                  type="button"
                  onClick={() => handleStageFilterChange("POST")}
                  className={`h-7 rounded-md px-3 text-xs font-semibold whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                    stageFilter === "POST"
                      ? "bg-[#191E28] text-purple-400 border border-purple-500/40 shadow-sm"
                      : "text-[#8B93A1] hover:text-purple-300"
                  }`}
                >
                  Gate 2: POST ({postCount})
                </button>
              </div>

              {/* Quick toggle simulator button */}
              <button
                type="button"
                onClick={() => setShowSimulator((v) => !v)}
                className="inline-flex items-center gap-1.5 text-xs text-[#8B93A1] hover:text-[#F5F6F8] transition-colors cursor-pointer px-2 py-1 rounded-md hover:bg-[#191E28]"
              >
                <Zap className="h-3.5 w-3.5 text-amber-400" />
                <span>{showSimulator ? "Hide Simulator" : "Open Simulator"}</span>
              </button>
            </div>

            {/* Helper banner for current active stage */}
            {stageFilter === "PRE" && (
              <div className="flex items-center gap-2 rounded-lg border border-sky-500/20 bg-sky-500/5 p-2.5 text-xs text-sky-300">
                <HelpCircle className="h-4 w-4 shrink-0 text-sky-400" />
                <span>
                  <strong>Gate 1 (PRE-Retrieval):</strong> Evaluated immediately when the customer sends a message. Stops toxic content or escalates to human agents with 0 token latency.
                </span>
              </div>
            )}
            {stageFilter === "POST" && (
              <div className="flex items-center gap-2 rounded-lg border border-purple-500/20 bg-purple-500/5 p-2.5 text-xs text-purple-300">
                <HelpCircle className="h-4 w-4 shrink-0 text-purple-400" />
                <span>
                  <strong>Gate 2 (POST-Generation):</strong> Evaluated right after the AI generates a draft response. Automatically redacts card numbers, OTP, and credentials before sending.
                </span>
              </div>
            )}

            {/* Interactive Simulation Bar */}
            {showSimulator && (
              <div className="rounded-xl border border-[#242A35] bg-[#0B0D12] p-3.5 space-y-3">
                <div className="flex flex-col sm:flex-row items-stretch gap-2">
                  <div className="relative shrink-0 sm:w-48">
                    <select
                      value={simulationStage}
                      onChange={(event) => setSimulationStage(event.target.value as "PRE" | "POST")}
                      className="h-9 w-full appearance-none rounded-lg border border-[#242A35] bg-[#141820] pl-3 pr-8 text-xs font-medium text-[#F5F6F8] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] cursor-pointer"
                    >
                      <option value="PRE">Gate 1: PRE (Pre-Retrieval)</option>
                      <option value="POST">Gate 2: POST (Post-Generation)</option>
                    </select>
                    <ChevronDown className="pointer-events-none absolute right-2.5 top-3 h-3 w-3 text-[#8B93A1]" />
                  </div>

                  <div className="relative flex-1 min-w-0">
                    <input
                      value={simulationText}
                      onChange={(event) => {
                        setSimulationText(event.target.value);
                        setSimulationResult(null);
                        setHighlightedRuleCode(null);
                      }}
                      onKeyDown={(e) => {
                        if (e.key === "Enter" && selectedId && simulationText.trim() && !simulating) {
                          e.preventDefault();
                          void simulate();
                        }
                      }}
                      placeholder="Enter test query, e.g.: I want to sue the company for refund..."
                      className="h-9 w-full rounded-lg border border-[#242A35] bg-[#141820] px-3 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                    />
                    {simulationText && (
                      <button
                        type="button"
                        onClick={() => {
                          setSimulationText("");
                          setSimulationResult(null);
                          setHighlightedRuleCode(null);
                        }}
                        className="absolute right-2.5 top-2.5 text-[#8B93A1] hover:text-[#F5F6F8] p-0.5 rounded cursor-pointer"
                      >
                        <X className="h-3 w-3" />
                      </button>
                    )}
                  </div>

                  <button
                    type="button"
                    disabled={!selectedId || !simulationText.trim() || simulating}
                    onClick={() => void simulate()}
                    className="h-9 inline-flex items-center justify-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    <Play className="h-3 w-3 fill-current" />
                    <span>{simulating ? "Testing…" : "Run Test (2ms)"}</span>
                  </button>
                </div>

                {!selectedId && (
                  <div className="text-[11px] text-amber-400 bg-amber-500/10 border border-amber-500/20 p-2 rounded-lg">
                    * Please save a draft below to enable policy simulation testing.
                  </div>
                )}

                {simulationResult && (
                  <div
                    className={`rounded-xl border p-3.5 transition-all duration-200 ease-out ${
                      !simulationResult.matched
                        ? "border-emerald-500/30 bg-emerald-500/10"
                        : simulationResult.action === "BLOCK"
                        ? "border-rose-500/30 bg-rose-500/10"
                        : simulationResult.action === "FORCE_HANDOFF"
                        ? "border-amber-500/30 bg-amber-500/10"
                        : "border-indigo-500/30 bg-indigo-500/10"
                    }`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/6 pb-2.5">
                      <div className="flex items-center gap-2">
                        <span
                          className={`inline-flex items-center gap-1 rounded-md px-2 py-0.5 text-[11px] font-bold ${
                            !simulationResult.matched
                              ? "bg-emerald-500/20 text-emerald-300 border border-emerald-500/40"
                              : simulationResult.action === "BLOCK"
                              ? "bg-rose-500/20 text-rose-300 border border-rose-500/40"
                              : simulationResult.action === "FORCE_HANDOFF"
                              ? "bg-amber-500/20 text-amber-300 border border-amber-500/40"
                              : "bg-indigo-500/20 text-indigo-300 border border-indigo-500/40"
                          }`}
                        >
                          {simulationResult.matched ? "TRIGGERED (MATCHED)" : "PASSED (SAFE)"}
                        </span>
                        <span className="text-xs font-semibold text-[#F5F6F8]">
                          {simulationResult.matched
                            ? `Action: ${simulationResult.action}`
                            : "No guardrail rule was triggered"}
                        </span>
                      </div>

                      {simulationResult.matched_rule_code && (
                        <div className="flex items-center gap-2">
                          <span className="text-[11px] text-[#8B93A1]">Matched rule:</span>
                          <code className="rounded border border-[#242A35] bg-[#0B0D12] px-2 py-0.5 font-mono text-xs text-[#DCE6F2] font-semibold">
                            #{simulationResult.matched_rule_code}
                          </code>
                          <button
                            type="button"
                            onClick={scrollToHighlightedRule}
                            className="text-[11px] font-semibold text-amber-400 hover:text-amber-300 underline underline-offset-2 cursor-pointer ml-1"
                          >
                            View rule
                          </button>
                        </div>
                      )}
                    </div>

                    <div className="mt-2 text-xs leading-relaxed text-[#B5BBC5]">
                      {simulationResult.explanation}
                    </div>

                    {/* REDACT Preview output string */}
                    {previewRedactedText && (
                      <div className="mt-2.5 rounded-lg border border-indigo-500/30 bg-[#0B0D12] p-2.5 text-xs font-mono">
                        <span className="text-[11px] font-sans text-[#8B93A1] block mb-1">
                          Redacted Output Preview:
                        </span>
                        <span className="text-indigo-300 font-semibold">{previewRedactedText}</span>
                      </div>
                    )}
                  </div>
                )}
              </div>
            )}

            {/* Search, Action Filter & Controls Toolbar */}
            <div className="flex flex-col gap-3 pt-1">
              <div className="flex flex-wrap items-center justify-between gap-2.5">
                {/* Search Bar */}
                <div className="relative flex-1 min-w-[200px] max-w-sm">
                  <Search className="absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1] pointer-events-none" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Search by slug code or keywords..."
                    className="h-8.5 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] pl-8.5 pr-8 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                  />
                  {searchQuery && (
                    <button
                      type="button"
                      onClick={() => setSearchQuery("")}
                      className="absolute right-2.5 top-2.5 text-[#8B93A1] hover:text-[#F5F6F8]"
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                  )}
                </div>

                {/* Right controls: Action Filter, Sort & Collapse All */}
                <div className="flex flex-wrap items-center gap-2">
                  {/* Action Filter with Embedded Counts */}
                  <div className="flex h-8 items-center rounded-lg border border-[#242A35] bg-[#0B0D12] p-0.5 text-xs">
                    <button
                      type="button"
                      onClick={() => setActionFilter("ALL")}
                      className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                        actionFilter === "ALL"
                          ? "bg-[#191E28] text-[#F5F6F8] font-semibold border border-[#343D4C]"
                          : "text-[#8B93A1] hover:text-[#F5F6F8]"
                      }`}
                    >
                      All ({rules.length})
                    </button>
                    <button
                      type="button"
                      onClick={() => setActionFilter("FORCE_HANDOFF")}
                      className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                        actionFilter === "FORCE_HANDOFF"
                          ? "bg-amber-500/15 text-amber-300 font-semibold border border-amber-500/40"
                          : "text-[#8B93A1] hover:text-amber-400"
                      }`}
                    >
                      Handoff ({handoffCount})
                    </button>
                    <button
                      type="button"
                      onClick={() => setActionFilter("BLOCK")}
                      className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                        actionFilter === "BLOCK"
                          ? "bg-rose-500/15 text-rose-300 font-semibold border border-rose-500/40"
                          : "text-[#8B93A1] hover:text-rose-400"
                      }`}
                    >
                      Block ({blockCount})
                    </button>
                    <button
                      type="button"
                      onClick={() => setActionFilter("REDACT")}
                      className={`h-6.5 rounded-md px-2.5 text-[11px] font-medium whitespace-nowrap transition-colors duration-150 ease-out cursor-pointer ${
                        actionFilter === "REDACT"
                          ? "bg-indigo-500/15 text-indigo-300 font-semibold border border-indigo-500/40"
                          : "text-[#8B93A1] hover:text-indigo-400"
                      }`}
                    >
                      Redact ({redactCount})
                    </button>
                  </div>

                  {/* Sort Order Toggle */}
                  <button
                    type="button"
                    onClick={() => setSortBy((v) => (v === "PRIORITY" ? "ORIGINAL" : "PRIORITY"))}
                    className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#0B0D12] px-2.5 text-[11px] font-medium text-[#8B93A1] hover:text-[#F5F6F8] transition-colors cursor-pointer"
                    title="Toggle sort order"
                  >
                    <ArrowDownUp className="h-3 w-3" />
                    <span>{sortBy === "PRIORITY" ? "Priority: P100 → P0" : "Creation Order"}</span>
                  </button>

                  {/* Collapse All / Expand All Button */}
                  <button
                    type="button"
                    onClick={() => setAllExpanded((prev) => (prev === false ? true : false))}
                    className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#0B0D12] px-2.5 text-[11px] font-medium text-[#8B93A1] hover:text-[#F5F6F8] transition-colors cursor-pointer"
                    title={allExpanded === false ? "Expand all rules" : "Collapse all rules"}
                  >
                    {allExpanded === false ? (
                      <>
                        <ChevronsUpDown className="h-3 w-3" />
                        <span>Expand All</span>
                      </>
                    ) : (
                      <>
                        <ChevronsDownUp className="h-3 w-3" />
                        <span>Collapse All</span>
                      </>
                    )}
                  </button>

                  <div className="flex items-center gap-1 text-xs text-[#8B93A1] font-mono pl-1">
                    <span>Showing</span>
                    <span className="font-bold text-[#F5F6F8]">{filteredRules.length}</span>
                    <span>/{rules.length} rules</span>
                  </div>
                </div>
              </div>
            </div>

            {/* Rules List Container */}
            <div ref={rulesListRef} className="space-y-4 pt-1">
              {filteredRules.length === 0 ? (
                <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-[#242A35] p-10 text-center bg-[#0B0D12]">
                  <ShieldAlert className="h-8 w-8 text-[#8B93A1] mb-2" />
                  <p className="text-sm font-bold text-[#F5F6F8] tracking-tight">No matching rules found</p>
                  <p className="mt-1 text-xs text-[#8B93A1]">
                    Adjust your search filter or click &quot;Add Rule&quot; to create a new guardrail.
                  </p>
                </div>
              ) : (
                filteredRules.map((rule, idx) => {
                  const actualIndex = rules.indexOf(rule);
                  const isHighlighted = highlightedRuleCode === rule.code;

                  return (
                    <div key={actualIndex >= 0 ? actualIndex : idx} data-rule-code={rule.code}>
                      <PolicyRuleCard
                        rule={rule}
                        index={actualIndex >= 0 ? actualIndex : idx}
                        editable={editable}
                        highlighted={isHighlighted}
                        expanded={allExpanded !== null ? allExpanded : undefined}
                        onUpdate={(patch) => updateRule(actualIndex, patch)}
                        onDelete={() => deleteRule(actualIndex)}
                        onAddPhrase={(p) => addPhraseToRule(actualIndex, p)}
                        onRemovePhrase={(pIdx) => removePhraseFromRule(actualIndex, pIdx)}
                      />
                    </div>
                  );
                })
              )}
            </div>

            {/* Sticky Action Bar at Bottom of Rules Column */}
            <div className="sticky bottom-4 z-20 rounded-xl border border-[#242A35] bg-[#141820]/95 backdrop-blur-md p-4 shadow-2xl transition-all">
              <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-2 mb-1">
                    <label className="text-[11px] font-semibold text-[#8B93A1]">
                      Version Audit Note
                    </label>
                    {isDirty && (
                      <span className="inline-flex items-center gap-1 rounded px-1.5 py-0.2 text-[9px] font-mono font-medium border border-amber-500/40 bg-amber-500/10 text-amber-400">
                        Unsaved changes
                      </span>
                    )}
                  </div>
                  <input
                    type="text"
                    disabled={!editable}
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                    placeholder="e.g. Added legal handoff rule and harassment block guardrail..."
                    className="w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-3.5 py-2 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
                  />
                </div>

                {editable && (
                  <div className="flex items-center gap-2.5 shrink-0 sm:self-end">
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => void save()}
                      className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-4 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                    >
                      <Save className="h-3.5 w-3.5" />
                      <span>{saving ? "Saving…" : "Save Draft"}</span>
                    </button>

                    {selected?.status === "DRAFT" && (
                      <button
                        type="button"
                        disabled={publishing || isDirty}
                        onClick={() => void publish()}
                        title={isDirty ? "Please save draft before publishing" : undefined}
                        className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
                      >
                        <Send className="h-3.5 w-3.5" />
                        <span>{publishing ? "Publishing…" : "Publish"}</span>
                      </button>
                    )}
                  </div>
                )}
              </div>
            </div>
          </section>
        </div>

        {/* Right Column: Version History Sidebar */}
        <VersionHistorySidebar
          title="Policy History"
          versions={versions}
          selectedId={selectedId}
          loading={loading}
          rollingBackId={rollingBackId}
          onSelect={choose}
          onRollback={(v) => void handleRollback(v)}
          renderSubtitle={(v) => (
            <p className="mt-1.5 line-clamp-2 text-xs text-[#B5BBC5] leading-relaxed">
              {v.note || `${v.rules.length} policy rules`}
            </p>
          )}
          renderExtraMeta={(v) => <span className="text-[#8B93A1]">{v.rules.length} rules</span>}
        />
      </div>
    </div>
  );
}
