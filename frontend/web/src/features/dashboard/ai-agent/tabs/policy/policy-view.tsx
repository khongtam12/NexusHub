"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowRightLeft,
  CheckCircle2,
  ChevronsDownUp,
  ChevronsUpDown,
  CircleSlash2,
  Plus,
  Save,
  Search,
  Send,
  Shield,
  ShieldCheck,
  X,
} from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type PolicyRule,
  type PolicyVersion,
} from "@/services/fin-ai-test-lab.service";
import { AgentTabHeader } from "../../components/shared/agent-tab-header";
import { PublishedVersionBanner } from "../../components/shared/published-version-banner";
import { StatMetricCard } from "../../components/shared/stat-metric-card";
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
import { PolicyRuleCard } from "./policy-rule-card";
import { PolicySimulator } from "./policy-simulator";

interface PolicyViewProps {
  onOpenTestLab?: () => void;
}

type ActionFilter = "ALL" | PolicyAction;

export function PolicyView({ onOpenTestLab }: PolicyViewProps) {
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
  const [allExpanded, setAllExpanded] = useState<boolean | null>(null);
  const [highlightedRuleCode, setHighlightedRuleCode] = useState<string | null>(null);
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
    setAllExpanded(null);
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
        if (!cancelled) toast.error("Could not load AI policies. Check the AI service connection.");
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
    return JSON.stringify(rules) !== JSON.stringify(selected.rules) || note.trim() !== (selected.note ?? "");
  }, [note, rules, selected]);

  const updateRule = (index: number, patch: Partial<PolicyRule>) => {
    setRules((items) => items.map((item, itemIndex) => itemIndex === index ? { ...item, ...patch } : item));
  };

  const deleteRule = (index: number) => {
    setRules((items) => {
      const remaining = items.filter((_, itemIndex) => itemIndex !== index);
      return remaining.length ? remaining : [emptyRule()];
    });
  };

  const addPhrase = (index: number, phrase: string) => {
    const value = phrase.trim();
    if (!value) return;
    setRules((items) => items.map((item, itemIndex) => {
      if (itemIndex !== index || item.phrases.includes(value)) return item;
      return { ...item, phrases: [...item.phrases, value] };
    }));
  };

  const removePhrase = (ruleIndex: number, phraseIndex: number) => {
    setRules((items) => items.map((item, itemIndex) => itemIndex === ruleIndex
      ? { ...item, phrases: item.phrases.filter((_, index) => index !== phraseIndex) }
      : item));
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
    setRules(selected.rules.map((rule) => ({ ...rule, phrases: [...rule.phrases] })));
    setNote(`Draft based on version ${selected.version}`);
    toast.success(`Version ${selected.version} copied to a new draft.`);
  };

  const addBlankRule = () => {
    const newRule = emptyRule();
    while (rules.some((item) => item.code === newRule.code)) newRule.code = `${newRule.code}-copy`;
    setRules((items) => {
      const isUnusedPlaceholder = items.length === 1 && !items[0].name && items[0].phrases.length === 0;
      return isUnusedPlaceholder ? [newRule] : [newRule, ...items];
    });
    setSearchQuery("");
    setActionFilter("ALL");
    setAllExpanded(null);
    setHighlightedRuleCode(newRule.code);
    window.setTimeout(() => {
      rulesListRef.current?.scrollTo({ top: 0, behavior: "auto" });
    }, 50);
  };

  const applyTemplate = (template: PolicyPresetTemplate) => {
    const templateRule = { ...template.rule, phrases: [...template.rule.phrases] };
    setRules((items) => {
      const isUnusedPlaceholder = items.length === 1 && !items[0].name && items[0].phrases.length === 0;
      return isUnusedPlaceholder ? [templateRule] : [templateRule, ...items];
    });
    setSearchQuery("");
    setActionFilter("ALL");
    setAllExpanded(null);
    setHighlightedRuleCode(templateRule.code);
    window.setTimeout(() => {
      rulesListRef.current?.scrollTo({ top: 0, behavior: "auto" });
    }, 50);
    toast.success(`Added “${template.title}”.`);
  };

  const validate = () => {
    const invalid = rules.find((rule) => {
      const missingNewName = rule.code.startsWith("policy-") && !rule.name?.trim();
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
        ? await finAiTestLabService.updatePolicy(selectedId, sanitized, note.trim() || undefined)
        : await finAiTestLabService.createPolicy(sanitized, note.trim() || undefined);
      const refreshed = await finAiTestLabService.listPolicyVersions();
      setVersions(refreshed);
      choose(result);
      toast.success(selectedId ? `Saved as draft version ${result.version}.` : "Policy draft saved.");
    } catch {
      toast.error("Could not save the policy. Owner or Admin access is required.");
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
      toast.success(`Policy version ${result.version} is now active.`);
    } catch {
      toast.error("Could not publish this policy. Check permissions and release requirements.");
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

  const counts = useMemo(() => ({
    active: rules.filter((rule) => rule.enabled).length,
    transfer: rules.filter((rule) => rule.action === "FORCE_HANDOFF").length,
    block: rules.filter((rule) => rule.action === "BLOCK").length,
    protect: rules.filter((rule) => rule.action === "REDACT").length,
  }), [rules]);

  const filteredRules = useMemo(() => rules.filter((rule) => {
    if (actionFilter !== "ALL" && rule.action !== actionFilter) return false;
    const query = searchQuery.trim().toLowerCase();
    if (!query) return true;
    return [policyDisplayName(rule), rule.description ?? "", rule.code, ...rule.phrases]
      .some((value) => value.toLowerCase().includes(query));
  }), [actionFilter, rules, searchQuery]);

  const highlightRule = (code: string | null) => {
    setHighlightedRuleCode(code);
    if (!code) return;
    setActionFilter("ALL");
    window.setTimeout(() => {
      const element = rulesListRef.current?.querySelector(`[data-rule-code="${code}"]`);
      element?.scrollIntoView({ behavior: "smooth", block: "center" });
    }, 50);
  };

  return (
    <div className="max-w-7xl space-y-6 p-6 font-sans text-[#B5BBC5] sm:p-8">
      <AgentTabHeader
        badgeText="AI response policies"
        tagText="Business rules"
        title="Policies & Guardrails"
        description="Decide when Fin should answer, stop, or transfer a conversation. The technical checks are applied automatically."
        icon={<Shield className="h-4.5 w-4.5" />}
        onOpenTestLab={onOpenTestLab}
        primaryAction={{ label: "Create policy draft", onClick: createDraft }}
      />

      <PolicyGuidancePanel />

      <div className="grid grid-cols-2 gap-3.5 sm:grid-cols-4">
        <StatMetricCard title="Active policies" value={counts.active} unit={`of ${rules.length}`} icon={<CheckCircle2 className="h-4 w-4 text-emerald-400" />} />
        <StatMetricCard title="Transfer to team" value={counts.transfer} unit="policies" icon={<ArrowRightLeft className="h-4 w-4 text-amber-400" />} />
        <StatMetricCard title="Do not answer" value={counts.block} unit="policies" icon={<CircleSlash2 className="h-4 w-4 text-rose-400" />} />
        <StatMetricCard title="Protect data" value={counts.protect} unit="policies" icon={<ShieldCheck className="h-4 w-4 text-[#AEB9FF]" />} />
      </div>

      {!editable && selected && (
        <PublishedVersionBanner version={selected.version} typeLabel="Policy" onCreateDraftFromCurrent={createDraftFromCurrent} />
      )}

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_310px]">
        <section className="space-y-5 rounded-xl border border-[#242A35] bg-[#141820] p-6">
          <div className="flex flex-col gap-3 border-b border-[#242A35] pb-4 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <div className="flex items-center gap-2">
                <h2 className="text-[15px] font-semibold text-[#F5F6F8]">
                  {selected ? `Policy version ${selected.version}` : "New policy draft"}
                </h2>
                <span className={`rounded-full border px-2 py-0.5 text-[10px] font-semibold ${
                  selected?.status === "PUBLISHED"
                    ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400"
                    : "border-amber-500/30 bg-amber-500/10 text-amber-400"
                }`}>
                  {selected?.status === "PUBLISHED" ? "ACTIVE" : selected?.status ?? "UNSAVED"}
                </span>
              </div>
              <p className="mt-1 text-xs text-[#8B93A1]">
                {editable ? "Add the situations your AI should handle differently." : "This active version is read-only. Create a draft to make changes."}
              </p>
            </div>
            {editable && (
              <div className="flex items-center gap-2">
                <PolicyPresetsDropdown existingRuleCodes={rules.map((rule) => rule.code)} onApply={applyTemplate} />
                <button type="button" onClick={addBlankRule} className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#242A35] px-3.5 text-xs font-semibold text-[#F5F6F8] hover:border-[#343D4C] hover:bg-[#191E28]">
                  <Plus className="h-3.5 w-3.5" /> Add policy
                </button>
              </div>
            )}
          </div>

          <PolicySimulator versionId={selectedId} hasUnsavedChanges={isDirty} onMatchedRule={highlightRule} />

          <div className="grid gap-3 lg:grid-cols-[minmax(220px,1fr)_auto] lg:items-center">
            <div className="relative w-full lg:max-w-md">
              <Search className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
              <input
                value={searchQuery}
                onChange={(event) => setSearchQuery(event.target.value)}
                placeholder="Search policies and phrases"
                className="h-9 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] pl-9 pr-8 text-xs text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
              />
              {searchQuery && <button type="button" onClick={() => setSearchQuery("")} className="absolute right-2.5 top-2.5 text-[#8B93A1]"><X className="h-3.5 w-3.5" /></button>}
            </div>
            <div className="no-scrollbar flex min-w-0 items-center gap-2 overflow-x-auto pb-1 lg:justify-end lg:pb-0">
              {(["ALL", "FORCE_HANDOFF", "BLOCK", "REDACT"] as ActionFilter[]).map((filter) => (
                <button
                  key={filter}
                  type="button"
                  onClick={() => setActionFilter(filter)}
                  aria-pressed={actionFilter === filter}
                  className={`shrink-0 whitespace-nowrap rounded-lg border px-2.5 py-2 text-[11px] font-medium ${actionFilter === filter ? "border-[#8798FF] bg-[#8798FF]/10 text-[#DCE6F2]" : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1] hover:text-[#F5F6F8]"}`}
                >
                  {filter === "ALL" ? `All (${rules.length})` : `${POLICY_ACTIONS[filter].shortLabel} (${counts[filter === "FORCE_HANDOFF" ? "transfer" : filter === "BLOCK" ? "block" : "protect"]})`}
                </button>
              ))}
              <button type="button" onClick={() => setAllExpanded((value) => value === false)} className="shrink-0 rounded-lg border border-[#242A35] bg-[#0B0D12] p-2 text-[#8B93A1] hover:text-[#F5F6F8]" aria-label={allExpanded === false ? "Expand all" : "Collapse all"}>
                {allExpanded === false ? <ChevronsUpDown className="h-4 w-4" /> : <ChevronsDownUp className="h-4 w-4" />}
              </button>
            </div>
          </div>

          <div
            ref={rulesListRef}
            className="max-h-[70vh] min-h-[260px] space-y-4 overflow-y-auto pr-2 scroll-smooth"
          >
            {filteredRules.length ? filteredRules.map((rule) => {
              const index = rules.indexOf(rule);
              return (
                <div key={rule.code} data-rule-code={rule.code}>
                  <PolicyRuleCard
                    rule={rule}
                    index={index}
                    editable={editable}
                    highlighted={highlightedRuleCode === rule.code}
                    expanded={allExpanded ?? undefined}
                    onUpdate={(patch) => updateRule(index, patch)}
                    onDelete={() => deleteRule(index)}
                    onAddPhrase={(phrase) => addPhrase(index, phrase)}
                    onRemovePhrase={(phraseIndex) => removePhrase(index, phraseIndex)}
                  />
                </div>
              );
            }) : (
              <div className="rounded-xl border border-dashed border-[#343D4C] bg-[#0B0D12] p-8 text-center">
                <p className="text-sm font-semibold text-[#F5F6F8]">No policies match this filter</p>
                <p className="mt-1 text-xs text-[#8B93A1]">Clear the search or choose another policy type.</p>
              </div>
            )}
          </div>

          <div className="sticky bottom-4 z-20 rounded-xl border border-[#343D4C] bg-[#141820]/95 p-4 shadow-2xl backdrop-blur-md">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
              <label className="min-w-0 flex-1 space-y-1.5">
                <span className="text-[11px] font-semibold text-[#8B93A1]">What changed in this draft?</span>
                <input disabled={!editable} value={note} onChange={(event) => setNote(event.target.value)} placeholder="For example: Added legal request transfer policy" className="h-9 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2] disabled:opacity-60" />
              </label>
              {editable && (
                <div className="flex gap-2">
                  <button type="button" disabled={saving} onClick={() => void save()} className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#343D4C] px-4 text-xs font-semibold text-[#F5F6F8] hover:bg-[#191E28] disabled:opacity-50"><Save className="h-3.5 w-3.5" />{saving ? "Saving…" : "Save draft"}</button>
                  {selected?.status === "DRAFT" && <button type="button" disabled={publishing || isDirty} onClick={() => void publish()} title={isDirty ? "Save your latest changes before publishing" : undefined} className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] hover:bg-[#EBF1F7] disabled:cursor-not-allowed disabled:opacity-40"><Send className="h-3.5 w-3.5" />{publishing ? "Publishing…" : "Publish"}</button>}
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
          onRollback={(version) => void rollback(version)}
          renderSubtitle={(version) => <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-[#B5BBC5]">{version.note || `${version.rules.length} policies`}</p>}
          renderExtraMeta={(version) => <span className="text-[#8B93A1]">{version.rules.length} policies</span>}
        />
      </div>
    </div>
  );
}
