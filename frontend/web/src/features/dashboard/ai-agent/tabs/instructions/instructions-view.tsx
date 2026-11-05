"use client";

import { useEffect, useMemo, useState } from "react";
import { Bot, FileText, Shield, Zap } from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type PromptVersion,
} from "@/services/fin-ai-test-lab.service";

import { AgentTabHeader } from "../../components/shared/agent-tab-header";
import { PublishedVersionBanner } from "../../components/shared/published-version-banner";
import { StatMetricCard } from "../../components/shared/stat-metric-card";
import { VersionHistorySidebar } from "../../components/shared/version-history-sidebar";

import { DEFAULT_PERSONA, STARTER_PROMPT_TEMPLATE } from "./instructions-constants";
import { PersonaStudio } from "./persona-studio";
import { InstructionsEditor } from "./instructions-editor";

interface InstructionsViewProps {
  onOpenTestLab?: () => void;
}

export function InstructionsView({ onOpenTestLab }: InstructionsViewProps) {
  const [versions, setVersions] = useState<PromptVersion[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [persona, setPersona] = useState(DEFAULT_PERSONA);
  const [instructions, setInstructions] = useState("");
  const [note, setNote] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [rollingBackId, setRollingBackId] = useState<string | null>(null);

  const selected = useMemo(
    () => versions.find((version) => version.id === selectedId) ?? null,
    [versions, selectedId]
  );
  const editable = !selected || selected.status === "DRAFT";

  const selectVersion = (version: PromptVersion) => {
    setSelectedId(version.id);
    setPersona(version.persona || DEFAULT_PERSONA);
    setInstructions(version.instructions || "");
    setNote(version.note ?? "");
  };

  useEffect(() => {
    let cancelled = false;
    async function fetchData() {
      try {
        const items = await finAiTestLabService.listPromptVersions();
        if (cancelled) return;
        setVersions(items);
        const first =
          items.find((item) => item.status === "DRAFT") ??
          items.find((item) => item.status === "PUBLISHED") ??
          items[0];
        if (first) {
          selectVersion(first);
        }
      } catch {
        if (!cancelled) toast.error("Unable to load prompt versions. Check AI service connectivity.");
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    void fetchData();
    return () => {
      cancelled = true;
    };
  }, []);

  const newDraft = () => {
    setSelectedId(null);
    setPersona(DEFAULT_PERSONA);
    setInstructions(instructions || STARTER_PROMPT_TEMPLATE);
    setNote("");
    toast.info("Created new prompt draft.");
  };

  const createDraftFromCurrent = () => {
    if (!selected) return;
    setSelectedId(null);
    setPersona(selected.persona);
    setInstructions(selected.instructions);
    setNote(`Draft inherited from v${selected.version}`);
    toast.success(`Copied configuration from Prompt v${selected.version} to new draft.`);
  };

  const save = async () => {
    if (persona.trim().length < 3) {
      toast.error("Persona must be at least 3 characters.");
      return;
    }
    if (!instructions.trim()) {
      toast.error("Instructions cannot be empty.");
      return;
    }

    setSaving(true);
    try {
      const version = selectedId
        ? await finAiTestLabService.updatePrompt(
            selectedId,
            persona.trim(),
            instructions.trim(),
            note.trim() || undefined
          )
        : await finAiTestLabService.createPrompt(
            persona.trim(),
            instructions.trim(),
            note.trim() || undefined
          );

      const refreshed = await finAiTestLabService.listPromptVersions();
      setVersions(refreshed);
      selectVersion(version);
      toast.success(
        selectedId
          ? `Created Prompt revision v${version.version}; previous revision saved to history.`
          : "Saved draft prompt successfully."
      );
    } catch {
      toast.error("Unable to save Prompt. Workspace Owner or Admin permission required.");
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    if (!selectedId || selected?.status !== "DRAFT") {
      toast.error("Only saved drafts can be published.");
      return;
    }
    setPublishing(true);
    try {
      const version = await finAiTestLabService.publishPrompt(selectedId);
      setVersions((items) => [version, ...items.filter((item) => item.id !== version.id)]);
      selectVersion(version);
      toast.success(`Published Prompt v${version.version}! This version is now live.`);
    } catch {
      toast.error("Unable to publish Prompt. Please check connectivity.");
    } finally {
      setPublishing(false);
    }
  };

  const handleRollback = async (version: PromptVersion) => {
    setRollingBackId(version.id);
    try {
      const draft = await finAiTestLabService.rollbackPrompt(version.id);
      setVersions((items) => [draft, ...items.filter((it) => it.id !== draft.id)]);
      selectVersion(draft);
      toast.success(`Created rollback draft from v${version.version}.`);
    } catch {
      toast.error("Unable to rollback this version.");
    } finally {
      setRollingBackId(null);
    }
  };

  const wordCount = useMemo(() => {
    const text = `${persona} ${instructions}`.trim();
    return text ? text.split(/\s+/).length : 0;
  }, [persona, instructions]);

  const tokenEstimate = Math.round((persona.length + instructions.length) / 3.8);

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* 1. Page Header */}
      <AgentTabHeader
        badgeText="Prompt & System Persona"
        tagText="Model Steering"
        title="Agent Instructions & Persona"
        description="Define identity, conversational tone, grounding citation logic, and behavioral boundaries for Fin AI. Published versions apply across all connected channels."
        icon={<Bot className="h-4.5 w-4.5" />}
        onOpenTestLab={onOpenTestLab}
        primaryAction={{
          label: "Create New Draft",
          onClick: newDraft,
        }}
      />

      {/* 2. Top Stats Overview Bar */}
      <div className="grid grid-cols-2 gap-3.5 sm:grid-cols-4">
        <StatMetricCard
          title="Current Version"
          value={selected ? `v${selected.version}` : "Draft"}
          badge={{
            label: selected?.status ?? "DRAFT",
            variant: selected?.status === "PUBLISHED" ? "emerald" : "amber",
          }}
          icon={<Bot className="h-4 w-4 text-[#B5BBC5]" />}
        />

        <StatMetricCard
          title="Prompt Length"
          value={wordCount}
          unit={`words (${instructions.length} chars)`}
          icon={<FileText className="h-4 w-4 text-[#B5BBC5]" />}
        />

        <StatMetricCard
          title="Token Estimate"
          value={`~${tokenEstimate}`}
          unit="tokens / turn"
          icon={<Zap className="h-4 w-4 text-amber-400" />}
        />

        <StatMetricCard
          title="Grounding Enforcement"
          value="Required"
          unit="Zero-hallucination"
          valueClassName="text-base font-bold text-emerald-400"
          icon={<Shield className="h-4 w-4 text-emerald-400" />}
        />
      </div>

      {/* 3. Read-Only Notice Banner if viewing PUBLISHED version */}
      {!editable && selected && (
        <PublishedVersionBanner
          version={selected.version}
          typeLabel="Prompt"
          onCreateDraftFromCurrent={createDraftFromCurrent}
        />
      )}

      {/* 4. Main Two-Column Layout */}
      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_310px]">
        {/* Left Column: Studio */}
        <div className="space-y-5">
          <PersonaStudio
            persona={persona}
            editable={editable}
            onChangePersona={setPersona}
          />

          <InstructionsEditor
            instructions={instructions}
            note={note}
            editable={editable}
            saving={saving}
            publishing={publishing}
            isDraft={selected?.status === "DRAFT"}
            onChangeInstructions={setInstructions}
            onChangeNote={setNote}
            onSave={() => void save()}
            onPublish={() => void publish()}
          />
        </div>

        {/* Right Column: Version History Sidebar */}
        <VersionHistorySidebar
          title="Prompt History"
          versions={versions}
          selectedId={selectedId}
          loading={loading}
          rollingBackId={rollingBackId}
          onSelect={selectVersion}
          onRollback={(v) => void handleRollback(v)}
          renderSubtitle={(v) => (
            <p className="mt-1.5 line-clamp-2 text-xs text-[#B5BBC5] leading-relaxed">
              {v.note || v.persona}
            </p>
          )}
          renderExtraMeta={(v) => (
            <span className="truncate max-w-32.5 text-[#8B93A1]">{v.persona || "Default Persona"}</span>
          )}
        />
      </div>
    </div>
  );
}
