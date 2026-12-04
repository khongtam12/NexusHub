"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { MessageSquareText } from "lucide-react";
import { toast } from "sonner";
import { Avatar } from "@/components/ui/avatar";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import { membershipService, type Teammate } from "@/services/membership.service";
import { finAiTestLabService, type PromptReleaseEvidence, type PromptValidation, type PromptVersion } from "@/services/fin-ai-test-lab.service";
import { AgentTabHeader } from "../../components/shared/agent-tab-header";
import { ConfirmationModal } from "../../components/shared/confirmation-modal";
import { PublishedVersionBanner } from "../../components/shared/published-version-banner";
import { VersionHistorySidebar } from "../../components/shared/version-history-sidebar";
import { DEFAULT_PERSONA, STARTER_PROMPT_TEMPLATE } from "./instructions-constants";
import { InstructionDeploymentStatus } from "./instruction-deployment-status";
import { InstructionValidationPanel } from "./instruction-validation-panel";
import { InstructionVersionDiff } from "./instruction-version-diff";
import { InstructionsEditor } from "./instructions-editor";
import { PersonaStudio } from "./persona-studio";

interface InstructionsViewProps {
  onOpenTestLab?: (promptVersionId?: string) => void;
  onDirtyChange?: (dirty: boolean) => void;
  onSetupChanged?: () => void;
}
interface EditorSnapshot { persona: string; instructions: string; note: string; }
const snapshot = (persona: string, instructions: string, note: string): EditorSnapshot => ({ persona, instructions, note });

export function InstructionsView({ onOpenTestLab, onDirtyChange, onSetupChanged }: InstructionsViewProps) {
  const tenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canReleaseAgent = can(PERMISSIONS.automation.releaseAgent);
  const [versions, setVersions] = useState<PromptVersion[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [persona, setPersona] = useState(DEFAULT_PERSONA);
  const [instructions, setInstructions] = useState("");
  const [note, setNote] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [rollingBackId, setRollingBackId] = useState<string | null>(null);
  const [validation, setValidation] = useState<PromptValidation | null>(null);
  const [validatedContentKey, setValidatedContentKey] = useState("");
  const [validationLoading, setValidationLoading] = useState(false);
  const [evidence, setEvidence] = useState<PromptReleaseEvidence | null>(null);
  const [evidenceLoading, setEvidenceLoading] = useState(false);
  const [actors, setActors] = useState<Record<string, Teammate>>({});
  const [diffOpen, setDiffOpen] = useState(false);
  const [publishConfirmationOpen, setPublishConfirmationOpen] = useState(false);
  const [cleanSnapshot, setCleanSnapshot] = useState<EditorSnapshot | null>(null);
  const [discardAction, setDiscardAction] = useState<(() => void) | null>(null);

  const selected = useMemo(() => versions.find((item) => item.id === selectedId) ?? null, [versions, selectedId]);
  const live = useMemo(() => versions.find((item) => item.status === "PUBLISHED") ?? null, [versions]);
  const editable = !selected || selected.status === "DRAFT";
  const currentSnapshot = useMemo(() => snapshot(persona, instructions, note), [persona, instructions, note]);
  const contentKey = useMemo(() => JSON.stringify([persona.trim(), instructions.trim()]), [persona, instructions]);
  const currentValidation = validatedContentKey === contentKey ? validation : null;
  const currentEvidence = evidence?.prompt_version_id === selectedId ? evidence : null;
  const isDirty = !loading && editable && JSON.stringify(currentSnapshot) !== JSON.stringify(cleanSnapshot);

  const applyVersion = useCallback((version: PromptVersion) => {
    const next = snapshot(version.persona || DEFAULT_PERSONA, version.instructions || "", version.note ?? "");
    setCleanSnapshot(next);
    setSelectedId(version.id);
    setPersona(next.persona);
    setInstructions(next.instructions);
    setNote(next.note);
  }, []);
  const afterDiscardConfirmation = useCallback((action: () => void) => {
    if (!isDirty) action();
    else setDiscardAction(() => action);
  }, [isDirty]);
  const selectVersion = useCallback((version: PromptVersion) => {
    afterDiscardConfirmation(() => applyVersion(version));
  }, [afterDiscardConfirmation, applyVersion]);

  useEffect(() => { onDirtyChange?.(isDirty); return () => onDirtyChange?.(false); }, [isDirty, onDirtyChange]);
  useEffect(() => {
    const beforeUnload = (event: BeforeUnloadEvent) => { if (isDirty) { event.preventDefault(); event.returnValue = ""; } };
    window.addEventListener("beforeunload", beforeUnload);
    return () => window.removeEventListener("beforeunload", beforeUnload);
  }, [isDirty]);

  useEffect(() => {
    let cancelled = false;
    void finAiTestLabService.listPromptVersions().then((items) => {
      if (cancelled) return;
      setVersions(items);
      const first = items.find((item) => item.status === "DRAFT") ?? items.find((item) => item.status === "PUBLISHED") ?? items[0];
      if (first) applyVersion(first); else setCleanSnapshot(snapshot(DEFAULT_PERSONA, "", ""));
    }).catch(() => toast.error("Could not load AI guidance versions.")).finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [applyVersion]);

  useEffect(() => {
    if (!tenantId || versions.length === 0) return;
    const ids = versions.flatMap((item) => [item.created_by, item.updated_by, item.published_by].filter(Boolean) as string[]);
    void membershipService.resolveTeammates(tenantId, ids).then((people) => {
      const resolved: Record<string, Teammate> = {};
      people.forEach((person) => [person.id, person.agentId, person.userId].filter(Boolean).forEach((id) => { resolved[id as string] = person; }));
      setActors(resolved);
    }).catch(() => setActors({}));
  }, [tenantId, versions]);

  useEffect(() => {
    if (!editable || !persona.trim() || !instructions.trim()) return;
    const timer = window.setTimeout(() => {
      setValidationLoading(true);
      const requestedKey = contentKey;
      void finAiTestLabService.validatePrompt(persona.trim(), instructions.trim()).then((result) => {
        setValidation(result);
        setValidatedContentKey(requestedKey);
      }).catch(() => setValidation(null)).finally(() => setValidationLoading(false));
    }, 400);
    return () => window.clearTimeout(timer);
  }, [editable, persona, instructions, contentKey]);

  useEffect(() => {
    if (!selectedId || selected?.status !== "DRAFT" || isDirty) return;
    let cancelled = false;
    async function loadEvidence() {
      setEvidenceLoading(true);
      try {
        const result = await finAiTestLabService.promptReleaseEvidence(selectedId as string);
        if (!cancelled) setEvidence(result);
      } catch {
        if (!cancelled) setEvidence(null);
      } finally {
        if (!cancelled) setEvidenceLoading(false);
      }
    }
    void loadEvidence();
    return () => { cancelled = true; };
  }, [selectedId, selected?.status, isDirty]);

  const newDraft = () => {
    afterDiscardConfirmation(() => {
      setCleanSnapshot(null);
      setSelectedId(null);
      setPersona(DEFAULT_PERSONA);
      setInstructions(STARTER_PROMPT_TEMPLATE);
      setNote("");
      toast.info("New draft started. Customers still use the live version.");
    });
  };
  const createDraftFromCurrent = () => {
    if (!selected) return;
    afterDiscardConfirmation(() => {
      setCleanSnapshot(null);
      setSelectedId(null);
      setPersona(selected.persona);
      setInstructions(selected.instructions);
      setNote(`Draft based on v${selected.version}`);
    });
  };

  const save = async () => {
    if (!currentValidation?.valid) { toast.error("Wait for the guidance check, then fix any issues before saving."); return; }
    setSaving(true);
    try {
      const version = selectedId
        ? await finAiTestLabService.updatePrompt(selectedId, persona.trim(), instructions.trim(), note.trim() || undefined)
        : await finAiTestLabService.createPrompt(persona.trim(), instructions.trim(), note.trim() || undefined);
      const refreshed = await finAiTestLabService.listPromptVersions();
      setVersions(refreshed);
      applyVersion(version);
      toast.success(`Draft v${version.version} saved. You can test replies or publish it now.`);
    } catch { toast.error("Could not save this draft. Owner or Admin access is required."); }
    finally { setSaving(false); }
  };
  const openTest = () => {
    if (isDirty) { toast.error("Save your changes before testing them."); return; }
    if (!selectedId) { toast.error("Save this draft before testing it."); return; }
    onOpenTestLab?.(selectedId);
  };
  const publish = async () => {
    if (!selectedId || selected?.status !== "DRAFT" || !currentValidation?.valid || isDirty) return;
    setPublishing(true);
    try {
      const version = await finAiTestLabService.publishPrompt(selectedId);
      const refreshed = await finAiTestLabService.listPromptVersions();
      setVersions(refreshed);
      applyVersion(version);
      setPublishConfirmationOpen(false);
      onSetupChanged?.();
      toast.success(`v${version.version} is now live for new customer replies.`);
    } catch (error) {
      const data = error instanceof ApiError ? error.data as { detail?: { message?: string } } : undefined;
      toast.error(data?.detail?.message ?? "Could not publish these instructions. Review the checks and try again.");
    } finally { setPublishing(false); }
  };
  const executeRollback = async (version: PromptVersion) => {
    setRollingBackId(version.id);
    try {
      const draft = await finAiTestLabService.rollbackPrompt(version.id);
      const refreshed = await finAiTestLabService.listPromptVersions();
      setVersions(refreshed);
      applyVersion(draft);
      toast.success(`Created a safe draft from v${version.version}. Customers are unchanged.`);
    } catch { toast.error("Could not create a draft from this version."); }
    finally { setRollingBackId(null); }
  };
  const handleRollback = (version: PromptVersion) => {
    afterDiscardConfirmation(() => { void executeRollback(version); });
  };

  const canPublish = Boolean(canReleaseAgent && selected?.status === "DRAFT" && !isDirty && currentValidation?.valid);
  const publishBlockedReason = !canReleaseAgent
    ? "Requires permission to release Fin AI."
    : isDirty
      ? "Save these instruction changes before publishing."
      : !currentValidation?.valid
        ? "Fix the instruction checks shown above before continuing."
        : undefined;
  const actorFor = (version: PromptVersion) => actors[(version.status === "PUBLISHED" ? version.published_by : version.updated_by) || version.created_by];
  const combined = (p: string, i: string) => `Communication style\n${p}\n\nCustomer response guidance\n${i}`;

  return <div className="mx-auto max-w-7xl space-y-5 p-6 font-sans text-[#B5BBC5] sm:p-8">
    <AgentTabHeader badgeText="Train Fin" title="How Fin replies to customers" description="Choose Fin's tone and write practical instructions for helping customers." icon={<MessageSquareText className="h-4 w-4" />} onOpenTestLab={openTest} primaryAction={{ label: "Start a new draft", onClick: newDraft }} />
    <InstructionDeploymentStatus selected={selected} live={live} dirty={isDirty} evidence={currentEvidence} evidenceLoading={evidenceLoading} onSave={() => void save()} onTest={openTest} onCompare={() => setDiffOpen(true)} />
    <InstructionValidationPanel validation={currentValidation} loading={validationLoading} />
    {!editable && selected && <PublishedVersionBanner version={selected.version} typeLabel="Instructions" onCreateDraftFromCurrent={createDraftFromCurrent} />}
    <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_310px]">
      <div className="space-y-5">
        <PersonaStudio persona={persona} editable={editable} onChangePersona={setPersona} />
        <InstructionsEditor instructions={instructions} note={note} editable={editable} saving={saving} publishing={publishing} isDraft={selected?.status === "DRAFT"} dirty={isDirty} canPublish={canPublish} publishBlockedReason={publishBlockedReason} onChangeInstructions={setInstructions} onChangeNote={setNote} onSave={() => void save()} onTest={openTest} onPublish={() => setPublishConfirmationOpen(true)} />
      </div>
      <VersionHistorySidebar title="Change history" versions={versions} selectedId={selectedId} loading={loading} rollingBackId={rollingBackId} onSelect={selectVersion} onRollback={canReleaseAgent ? handleRollback : undefined} renderSubtitle={(version) => <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-[#B5BBC5]">{version.note || "No change note was added."}</p>} renderExtraMeta={(version) => {
        const actor = actorFor(version);
        const actorId = (version.status === "PUBLISHED" ? version.published_by : version.updated_by) || version.created_by;
        return <span className="flex min-w-0 items-center gap-1.5"><Avatar src={actor?.avatarUrl} name={actor?.name ?? actorId} seed={actorId} size={20} /><span className="max-w-24 truncate text-[#8B93A1]">{actor?.name ?? actorId?.slice(0, 8) ?? "Unknown"}</span></span>;
      }} />
    </div>
    <InstructionVersionDiff open={diffOpen} fromLabel={live ? `Live · v${live.version}` : "No live version"} toLabel={selected ? `${selected.status === "DRAFT" ? "Draft" : "Version"} v${selected.version}` : "New draft"} before={live ? combined(live.persona, live.instructions) : ""} after={combined(persona, instructions)} onClose={() => setDiffOpen(false)} />
    <ConfirmationModal
      open={publishConfirmationOpen}
      type={
        currentEvidence && currentEvidence.last_run_total > 0 && currentEvidence.last_run_passed < currentEvidence.last_run_total
          ? "warning"
          : "success"
      }
      title={`Publish instructions v${selected?.version ?? ""}?`}
      description={
        currentEvidence && currentEvidence.last_run_total > 0 && currentEvidence.last_run_passed >= currentEvidence.last_run_total
          ? "Your saved sample questions passed. New customer replies will follow these instructions as soon as they are published."
          : "New customer replies will follow these updated instructions immediately. You can also test sample replies anytime in Test Replies."
      }
      confirmText="Publish for customers"
      cancelText="Keep editing"
      loading={publishing}
      onCancel={() => setPublishConfirmationOpen(false)}
      onConfirm={() => void publish()}
    />
    <ConfirmationModal
      open={Boolean(discardAction)}
      type="warning"
      title="Discard unsaved changes?"
      description="Your latest edits have not been saved. If you continue, those edits will be lost."
      confirmText="Discard changes"
      cancelText="Keep editing"
      onCancel={() => setDiscardAction(null)}
      onConfirm={() => {
        const action = discardAction;
        setDiscardAction(null);
        action?.();
      }}
    />
  </div>;
}
