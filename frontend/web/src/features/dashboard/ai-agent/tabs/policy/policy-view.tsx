"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowRightLeft,
  CircleHelp,
  CircleSlash2,
  Eye,
  Pencil,
  Plus,
  Save,
  Search,
  Send,
  ShieldCheck,
  Trash2,
  X,
} from "lucide-react";
import { toast } from "sonner";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import {
  finAiTestLabService,
  type PolicyRule,
  type PolicyVersion,
} from "@/services/fin-ai-test-lab.service";
import { AgentTabHeader } from "../../components/shared/agent-tab-header";
import { PublishedVersionBanner } from "../../components/shared/published-version-banner";
import { VersionHistorySidebar } from "../../components/shared/version-history-sidebar";
import {
  emptyRule,
  POLICY_ACTIONS,
  policyDisplayName,
  type PolicyAction,
  type PolicyPresetTemplate,
} from "./policy-constants";
import { PolicyGuidancePanel } from "./policy-guidance-panel";
import { PolicyPresetsDropdown } from "./policy-presets-dropdown";
import { PolicyRuleModal } from "./policy-rule-modal";
import { PolicySimulator } from "./policy-simulator";

interface PolicyViewProps {
  onOpenTestLab?: () => void;
  onSetupChanged?: () => void;
}

type ActionFilter = "ALL" | PolicyAction;

const ACTION_ICONS = {
  FORCE_HANDOFF: ArrowRightLeft,
  BLOCK: CircleSlash2,
  REDACT: ShieldCheck,
} satisfies Record<PolicyAction, typeof ArrowRightLeft>;

export function PolicyView({ onSetupChanged }: PolicyViewProps) {
  const { can } = usePermissions();
  const canReleaseAgent = can(PERMISSIONS.automation.releaseAgent);
  const [versions, setVersions] = useState<PolicyVersion[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [rules, setRules] = useState<PolicyRule[]>(() => [emptyRule()]);
  const [note, setNote] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [rollingBackId, setRollingBackId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState("");
  const [actionFilter, setActionFilter] = useState<ActionFilter>("ALL");
  const [highlightedRuleCode, setHighlightedRuleCode] = useState<string | null>(
    null,
  );
  const [activeRuleCode, setActiveRuleCode] = useState<string | null>(null);
  const [showGuide, setShowGuide] = useState(false);
  const [policyModal, setPolicyModal] = useState<{
    open: boolean;
    mode: "add" | "edit";
    index: number | null;
    rule: PolicyRule | null;
    key: string;
  }>({ open: false, mode: "add", index: null, rule: null, key: "closed" });
  const modalSeqRef = useRef(0);
  const rulesListRef = useRef<HTMLDivElement>(null);

  const selected = useMemo(
    () => versions.find((version) => version.id === selectedId) ?? null,
    [selectedId, versions],
  );
  const editable = !selected || selected.status === "DRAFT";

  const choose = (version: PolicyVersion) => {
    setSelectedId(version.id);
    setRules(version.rules.length ? version.rules : [emptyRule()]);
    setNote(version.note ?? "");
    setHighlightedRuleCode(null);
    setActiveRuleCode(null);
  };

  useEffect(() => {
    let cancelled = false;
    async function load() {
      try {
        const items = await finAiTestLabService.listPolicyVersions();
        if (cancelled) return;
        setVersions(items);
        const preferred =
          items.find((item) => item.status === "DRAFT") ??
          items.find((item) => item.status === "PUBLISHED") ??
          items[0];
        if (preferred) choose(preferred);
      } catch {
        if (!cancelled)
          toast.error(
            "Could not load AI policies. Check the AI service connection.",
          );
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    void load();
    return () => {
      cancelled = true;
    };
  }, []);

  const isDirty = useMemo(() => {
    if (!selected) return true;
    return (
      JSON.stringify(rules) !== JSON.stringify(selected.rules) ||
      note.trim() !== (selected.note ?? "")
    );
  }, [note, rules, selected]);

  const isUnusedPlaceholder =
    rules.length === 1 &&
    !rules[0].name?.trim() &&
    rules[0].phrases.length === 0;
  const visibleRules = useMemo(
    () => (isUnusedPlaceholder ? [] : rules),
    [isUnusedPlaceholder, rules],
  );

  const updateRule = (index: number, patch: Partial<PolicyRule>) => {
    setRules((items) =>
      items.map((item, itemIndex) =>
        itemIndex === index ? { ...item, ...patch } : item,
      ),
    );
  };

  const deleteRule = (index: number) => {
    setRules((items) => {
      const remaining = items.filter((_, itemIndex) => itemIndex !== index);
      return remaining.length ? remaining : [emptyRule()];
    });
  };

  const createDraft = () => {
    setSelectedId(null);
    setRules([emptyRule()]);
    setNote("");
    setActionFilter("ALL");
    setHighlightedRuleCode(null);
    toast.info("New policy draft created.");
  };

  const createDraftFromCurrent = () => {
    if (!selected) return;
    setSelectedId(null);
    setRules(
      selected.rules.map((rule) => ({ ...rule, phrases: [...rule.phrases] })),
    );
    setNote(`Draft based on version ${selected.version}`);
    toast.success(`Version ${selected.version} copied to a new draft.`);
  };

  const openAddRuleModal = () => {
    const newRule = emptyRule();
    while (rules.some((item) => item.code === newRule.code)) {
      newRule.code = `${newRule.code}-copy`;
    }
    modalSeqRef.current += 1;
    setPolicyModal({
      open: true,
      mode: "add",
      index: null,
      rule: newRule,
      key: `add-${modalSeqRef.current}`,
    });
  };

  const openEditRuleModal = (rule: PolicyRule, index: number) => {
    modalSeqRef.current += 1;
    setHighlightedRuleCode(null);
    setActiveRuleCode(rule.code);
    setPolicyModal({
      open: true,
      mode: "edit",
      index,
      rule: { ...rule, phrases: [...rule.phrases] },
      key: `edit-${rule.code}-${modalSeqRef.current}`,
    });
  };

  const handleSavePolicyModal = (savedRule: PolicyRule) => {
    if (policyModal.mode === "add") {
      setRules((items) => {
        const placeholder =
          items.length === 1 && !items[0].name && items[0].phrases.length === 0;
        return placeholder ? [savedRule] : [savedRule, ...items];
      });
      setSearchQuery("");
      setActionFilter("ALL");
      setHighlightedRuleCode(null);
      setActiveRuleCode(savedRule.code);
      toast.success(`Added “${policyDisplayName(savedRule)}”.`);
    } else if (policyModal.index !== null) {
      updateRule(policyModal.index, savedRule);
      setHighlightedRuleCode(null);
      setActiveRuleCode(savedRule.code);
      toast.success(`Updated “${policyDisplayName(savedRule)}”.`);
    }
    setPolicyModal((prev) => ({ ...prev, open: false }));
  };

  const applyTemplate = (template: PolicyPresetTemplate) => {
    const templateRule = {
      ...template.rule,
      phrases: [...template.rule.phrases],
    };
    setRules((items) => {
      const placeholder =
        items.length === 1 && !items[0].name && items[0].phrases.length === 0;
      return placeholder ? [templateRule] : [templateRule, ...items];
    });
    setSearchQuery("");
    setActionFilter("ALL");
    setHighlightedRuleCode(null);
    setActiveRuleCode(templateRule.code);
    toast.success(`Added “${template.title}”.`);
  };

  const validate = () => {
    const invalid = rules.find((rule) => {
      const missingNewName =
        rule.code.startsWith("policy-") && !rule.name?.trim();
      return missingNewName || !rule.phrases.some((phrase) => phrase.trim());
    });
    if (!invalid) return true;
    toast.error("Every policy needs a name and at least one matching phrase.");
    return false;
  };

  const save = async () => {
    if (!validate()) return;
    setSaving(true);
    try {
      const sanitized = rules.map((rule) => {
        const definition = POLICY_ACTIONS[rule.action];
        return {
          ...rule,
          name: rule.name?.trim() || policyDisplayName(rule),
          description: rule.description?.trim() || undefined,
          stage: definition.stage,
          priority: definition.priority,
          phrases: rule.phrases.map((phrase) => phrase.trim()).filter(Boolean),
        } satisfies PolicyRule;
      });
      const result = selectedId
        ? await finAiTestLabService.updatePolicy(
            selectedId,
            sanitized,
            note.trim() || undefined,
          )
        : await finAiTestLabService.createPolicy(
            sanitized,
            note.trim() || undefined,
          );
      const refreshed = await finAiTestLabService.listPolicyVersions();
      setVersions(refreshed);
      choose(result);
      toast.success(
        selectedId
          ? `Saved as draft version ${result.version}.`
          : "Policy draft saved.",
      );
    } catch {
      toast.error(
        "Could not save the policy. Owner or Admin access is required.",
      );
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    if (!selectedId) return;
    setPublishing(true);
    try {
      const result = await finAiTestLabService.publishPolicy(selectedId);
      const refreshed = await finAiTestLabService.listPolicyVersions();
      setVersions(refreshed);
      choose(result);
      onSetupChanged?.();
      toast.success(`Policy version ${result.version} is now active.`);
    } catch {
      toast.error(
        "Could not publish this policy. Check permissions and release requirements.",
      );
    } finally {
      setPublishing(false);
    }
  };

  const rollback = async (version: PolicyVersion) => {
    setRollingBackId(version.id);
    try {
      const draft = await finAiTestLabService.rollbackPolicy(version.id);
      const refreshed = await finAiTestLabService.listPolicyVersions();
      setVersions(refreshed);
      choose(draft);
      toast.success(`Created a draft from version ${version.version}.`);
    } catch {
      toast.error("Could not restore this version.");
    } finally {
      setRollingBackId(null);
    }
  };

  const counts = useMemo(
    () => ({
      active: visibleRules.filter((rule) => rule.enabled).length,
      transfer: visibleRules.filter((rule) => rule.action === "FORCE_HANDOFF")
        .length,
      block: visibleRules.filter((rule) => rule.action === "BLOCK").length,
      protect: visibleRules.filter((rule) => rule.action === "REDACT").length,
    }),
    [visibleRules],
  );

  const filteredRules = useMemo(
    () =>
      visibleRules.filter((rule) => {
        if (actionFilter !== "ALL" && rule.action !== actionFilter)
          return false;
        const query = searchQuery.trim().toLowerCase();
        if (!query) return true;
        return [
          policyDisplayName(rule),
          rule.description ?? "",
          rule.code,
          ...rule.phrases,
        ].some((value) => value.toLowerCase().includes(query));
      }),
    [actionFilter, searchQuery, visibleRules],
  );

  const highlightRule = (code: string | null) => {
    setActiveRuleCode(null);
    setHighlightedRuleCode(code);
    if (!code) return;
    setActionFilter("ALL");
    window.setTimeout(() => {
      const element = rulesListRef.current?.querySelector(
        `[data-rule-code="${code}"]`,
      );
      element?.scrollIntoView({ behavior: "smooth", block: "center" });
    }, 50);
  };

  return (
    <div className="max-w-7xl space-y-5 p-6 font-sans text-[#B5BBC5] sm:p-8">
      <AgentTabHeader
        badgeText="Train Fin"
        title="Customer reply policies"
        description="Set rules for when Fin should hand over a conversation, avoid replying, or protect private customer information."
        extraActions={
          <button
            type="button"
            onClick={() => setShowGuide((value) => !value)}
            aria-expanded={showGuide}
            className={`inline-flex h-9 items-center gap-1.5 rounded-lg border px-3 text-xs font-medium transition-colors cursor-pointer ${
              showGuide
                ? "border-white/[0.18] bg-[#191E28] text-[#F5F6F8]"
                : "border-white/[0.08] bg-[#12151C] text-[#B5BBC5] hover:bg-[#191E28] hover:text-[#F5F6F8]"
            }`}
          >
            <CircleHelp className="h-3.5 w-3.5 text-[#8B93A1]" />
            <span>How it works</span>
          </button>
        }
        primaryAction={{ label: "New policy draft", onClick: createDraft }}
      />

      {showGuide && <PolicyGuidancePanel />}

      {!editable && selected && (
        <PublishedVersionBanner
          version={selected.version}
          typeLabel="Policies"
          onCreateDraftFromCurrent={createDraftFromCurrent}
        />
      )}

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_310px]">
        <section className="space-y-5 rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6">
          <div className="flex flex-col gap-3 border-b border-white/[0.06] pb-4 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-[15px] font-medium text-[#F5F6F8]">
                  {selected
                    ? selected.status === "PUBLISHED"
                      ? `Live version v${selected.version}`
                      : `Draft v${selected.version}`
                    : "New policy draft"}
                </h2>
                <span
                  className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                    selected?.status === "PUBLISHED"
                      ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                      : "border-amber-500/20 bg-amber-500/10 text-amber-200"
                  }`}
                >
                  {selected?.status === "PUBLISHED"
                    ? "Live"
                    : selected?.status === "DRAFT"
                      ? "Draft"
                      : "Unsaved"}
                </span>
                <span className="text-xs text-[#8B93A1]">
                  · {counts.active} of {visibleRules.length} active
                </span>
              </div>
              <p className="mt-1 text-xs text-[#8B93A1]">
                {editable
                  ? "Select any rule to edit, or add a new policy for Fin to follow."
                  : "This version is currently live. Start a draft copy to make edits."}
              </p>
            </div>
            {editable && (
              <div className="flex items-center gap-2">
                <PolicyPresetsDropdown
                  existingRuleCodes={visibleRules.map((rule) => rule.code)}
                  onApply={applyTemplate}
                />
                <button
                  type="button"
                  onClick={openAddRuleModal}
                  className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" /> Add policy
                </button>
              </div>
            )}
          </div>

          <div className="grid gap-3 lg:grid-cols-[minmax(220px,1fr)_auto] lg:items-center">
            <div className="relative w-full lg:max-w-md">
              <Search className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
              <input
                value={searchQuery}
                onChange={(event) => setSearchQuery(event.target.value)}
                placeholder="Search policies and phrases"
                className="h-9 w-full rounded-lg border border-white/[0.08] bg-[#0B0D12] pl-9 pr-8 text-xs text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
              />
              {searchQuery && (
                <button
                  type="button"
                  onClick={() => setSearchQuery("")}
                  className="absolute right-2.5 top-2.5 text-[#8B93A1] hover:text-[#F5F6F8] cursor-pointer"
                  aria-label="Clear search"
                >
                  <X className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
            <div className="no-scrollbar flex min-w-0 items-center gap-1.5 overflow-x-auto pb-1 lg:justify-end lg:pb-0">
              {(
                ["ALL", "FORCE_HANDOFF", "BLOCK", "REDACT"] as ActionFilter[]
              ).map((filter) => (
                <button
                  key={filter}
                  type="button"
                  onClick={() => setActionFilter(filter)}
                  aria-pressed={actionFilter === filter}
                  className={`shrink-0 whitespace-nowrap rounded-lg border px-3 py-1.5 text-[11px] font-medium transition-colors cursor-pointer ${
                    actionFilter === filter
                      ? "border-white/[0.2] bg-[#191E28] text-[#F5F6F8]"
                      : "border-white/[0.07] bg-[#0B0D12] text-[#8B93A1] hover:text-[#F5F6F8]"
                  }`}
                >
                  {filter === "ALL"
                    ? `All (${visibleRules.length})`
                    : `${POLICY_ACTIONS[filter].shortLabel} (${counts[filter === "FORCE_HANDOFF" ? "transfer" : filter === "BLOCK" ? "block" : "protect"]})`}
                </button>
              ))}
            </div>
          </div>

          {/* Policy List */}
          <div ref={rulesListRef}>
            {filteredRules.length > 0 ? (
              <div className="divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.07] bg-[#0B0D12]/60">
                {filteredRules.map((rule) => {
                  const index = rules.indexOf(rule);
                  const definition = POLICY_ACTIONS[rule.action];
                  const ActionIcon = ACTION_ICONS[rule.action];
                  const isTestMatched = highlightedRuleCode === rule.code;
                  const isSelectedRule = activeRuleCode === rule.code;
                  const visiblePhrases = rule.phrases.slice(0, 4);
                  const remainingPhraseCount = Math.max(
                    0,
                    rule.phrases.length - visiblePhrases.length,
                  );

                  return (
                    <div
                      key={rule.code}
                      data-rule-code={rule.code}
                      onClick={() => openEditRuleModal(rule, index)}
                      className={`group flex flex-col gap-3 px-4 py-4 transition-colors cursor-pointer sm:flex-row sm:items-center sm:justify-between ${
                        isTestMatched
                          ? "bg-amber-500/[0.06] ring-1 ring-inset ring-amber-400/40"
                          : isSelectedRule
                            ? "bg-[#161922] ring-1 ring-inset ring-white/[0.2]"
                            : rule.enabled
                              ? "hover:bg-[#161922]"
                              : "opacity-65 hover:bg-[#161922]/60"
                      }`}
                    >
                      <div className="flex min-w-0 flex-1 items-start gap-3">
                        <span className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
                          <ActionIcon className="h-4 w-4" />
                        </span>

                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <h3 className="truncate text-xs sm:text-sm font-medium text-[#F5F6F8]">
                              {policyDisplayName(rule)}
                            </h3>
                            <span className="rounded-full border border-white/[0.08] bg-[#161922] px-2 py-0.5 text-[11px] text-[#9BA3B2]">
                              {definition.shortLabel}
                            </span>
                            {isTestMatched && (
                              <span className="rounded-full border border-amber-500/25 bg-amber-500/10 px-2 py-0.5 text-[10px] font-medium text-amber-300">
                                Matched by test
                              </span>
                            )}
                          </div>

                          {rule.description && (
                            <p className="mt-1 line-clamp-1 text-xs text-[#8B93A1]">
                              {rule.description}
                            </p>
                          )}

                          {rule.phrases.length > 0 && (
                            <div className="mt-2 flex flex-wrap items-center gap-1.5">
                              {visiblePhrases.map((phrase, phraseIdx) => (
                                <span
                                  key={`${rule.code}-phrase-${phraseIdx}`}
                                  className="rounded-md border border-white/[0.07] bg-[#12151C] px-2 py-0.5 text-[11px] text-[#D1D7E0]"
                                >
                                  {phrase}
                                </span>
                              ))}
                              {remainingPhraseCount > 0 && (
                                <span className="rounded-md border border-white/[0.07] bg-[#12151C] px-2 py-0.5 text-[11px] text-[#8B93A1]">
                                  +{remainingPhraseCount} more
                                </span>
                              )}
                            </div>
                          )}
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-2 self-end sm:self-center">
                        <button
                          type="button"
                          disabled={!editable}
                          onClick={(event) => {
                            event.stopPropagation();
                            updateRule(index, { enabled: !rule.enabled });
                          }}
                          aria-pressed={rule.enabled}
                          className={`rounded-full border px-2.5 py-1 text-[11px] font-medium transition-colors disabled:cursor-not-allowed ${
                            rule.enabled
                              ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                              : "border-white/[0.08] bg-[#161922] text-[#8B93A1]"
                          } ${editable ? "cursor-pointer hover:opacity-90" : ""}`}
                        >
                          {rule.enabled ? "Active" : "Paused"}
                        </button>

                        <button
                          type="button"
                          onClick={(event) => {
                            event.stopPropagation();
                            openEditRuleModal(rule, index);
                          }}
                          className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#161922] px-2.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:border-white/[0.16] hover:text-[#F5F6F8] cursor-pointer"
                          aria-label={
                            editable
                              ? `Edit ${policyDisplayName(rule)}`
                              : `View ${policyDisplayName(rule)}`
                          }
                        >
                          {editable ? (
                            <Pencil className="h-3.5 w-3.5" />
                          ) : (
                            <Eye className="h-3.5 w-3.5" />
                          )}
                          <span>{editable ? "Edit" : "View"}</span>
                        </button>

                        {editable && (
                          <button
                            type="button"
                            onClick={(event) => {
                              event.stopPropagation();
                              deleteRule(index);
                            }}
                            className="flex h-8 w-8 items-center justify-center rounded-lg border border-transparent text-[#8B93A1] transition-colors hover:border-rose-500/20 hover:bg-rose-500/10 hover:text-rose-300 cursor-pointer"
                            aria-label={`Delete ${policyDisplayName(rule)}`}
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            ) : visibleRules.length === 0 ? (
              <div className="rounded-xl border border-dashed border-white/[0.12] bg-[#0B0D12]/60 p-8 text-center">
                <p className="text-sm font-medium text-[#F5F6F8]">
                  No policies added yet
                </p>
                <p className="mt-1 text-xs text-[#8B93A1]">
                  Add a policy or start from a template so Fin knows when to
                  hand over or protect customer data.
                </p>
                {editable && (
                  <button
                    type="button"
                    onClick={openAddRuleModal}
                    className="mt-4 inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-4 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
                  >
                    <Plus className="h-3.5 w-3.5" /> Add first policy
                  </button>
                )}
              </div>
            ) : (
              <div className="rounded-xl border border-dashed border-white/[0.12] bg-[#0B0D12]/60 p-8 text-center">
                <p className="text-sm font-medium text-[#F5F6F8]">
                  No policies match this filter
                </p>
                <p className="mt-1 text-xs text-[#8B93A1]">
                  Clear the search or choose another policy category.
                </p>
              </div>
            )}
          </div>

          {/* Sample Message Tester placed calmly below the Policy List */}
          <PolicySimulator
            versionId={selectedId}
            hasUnsavedChanges={isDirty}
            onMatchedRule={highlightRule}
          />

          {/* Static Footer Action Bar (no floating overlap) */}
          <div className="rounded-xl border border-white/[0.07] bg-[#0B0D12]/70 p-4">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
              <label className="min-w-0 flex-1 space-y-1.5">
                <span className="text-xs font-medium text-[#8B93A1]">
                  What changed in this draft?
                </span>
                <input
                  disabled={!editable}
                  value={note}
                  onChange={(event) => setNote(event.target.value)}
                  placeholder="For example: Added legal request transfer rule"
                  className="h-9 w-full rounded-lg border border-white/[0.08] bg-[#12151C] px-3 text-xs text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2] disabled:opacity-60"
                />
              </label>
              {editable && (
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => void save()}
                    className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#161922] px-4 text-xs font-medium text-[#F5F6F8] transition-colors hover:bg-[#191E28] disabled:opacity-50 cursor-pointer"
                  >
                    <Save className="h-3.5 w-3.5" />
                    {saving ? "Saving…" : "Save draft"}
                  </button>
                  {selected?.status === "DRAFT" && (
                    <button
                      type="button"
                      disabled={!canReleaseAgent || publishing || isDirty}
                      onClick={() => void publish()}
                      title={
                        !canReleaseAgent
                          ? "Requires permission to release Fin AI."
                          : isDirty
                            ? "Save your latest changes before publishing"
                            : undefined
                      }
                      className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-4 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer"
                    >
                      <Send className="h-3.5 w-3.5" />
                      {publishing ? "Publishing…" : "Publish"}
                    </button>
                  )}
                </div>
              )}
            </div>
          </div>
        </section>

        <VersionHistorySidebar
          title="Policy history"
          versions={versions}
          selectedId={selectedId}
          loading={loading}
          rollingBackId={rollingBackId}
          onSelect={choose}
          onRollback={
            canReleaseAgent ? (version) => void rollback(version) : undefined
          }
          renderSubtitle={(version) => (
            <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-[#B5BBC5]">
              {version.note || "No change note added."}
            </p>
          )}
          renderExtraMeta={(version) => (
            <span className="text-[#8B93A1]">
              {version.rules.length}{" "}
              {version.rules.length === 1 ? "policy" : "policies"}
            </span>
          )}
        />
      </div>

      <PolicyRuleModal
        open={policyModal.open}
        mode={policyModal.mode}
        modalKey={policyModal.key}
        initialRule={policyModal.rule}
        editable={editable}
        onCancel={() => {
          setActiveRuleCode(null);
          setPolicyModal((prev) => ({ ...prev, open: false }));
        }}
        onSave={handleSavePolicyModal}
      />
    </div>
  );
}
