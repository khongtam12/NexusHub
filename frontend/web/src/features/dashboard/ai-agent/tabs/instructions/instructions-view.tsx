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
        if (!cancelled) toast.error("Không thể tải danh sách Prompt versions.");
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
    toast.info("Đã tạo bản nháp Prompt mới.");
  };

  const createDraftFromCurrent = () => {
    if (!selected) return;
    setSelectedId(null);
    setPersona(selected.persona);
    setInstructions(selected.instructions);
    setNote(`Bản nháp kế thừa từ v${selected.version}`);
    toast.success(`Đã sao chép cấu hình từ Prompt v${selected.version} sang bản nháp mới.`);
  };

  const save = async () => {
    if (persona.trim().length < 3) {
      toast.error("Persona cần có độ dài tối thiểu 3 ký tự.");
      return;
    }
    if (!instructions.trim()) {
      toast.error("Nội dung hướng dẫn doanh nghiệp không được để trống.");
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
          ? `Đã tạo Prompt revision v${version.version}; revision trước được lưu trong lịch sử.`
          : "Đã lưu Prompt bản nháp thành công."
      );
    } catch {
      toast.error("Không thể lưu Prompt. Yêu cầu quyền Owner hoặc Admin workspace.");
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    if (!selectedId || selected?.status !== "DRAFT") {
      toast.error("Chỉ có thể phát hành bản nháp đã lưu.");
      return;
    }
    setPublishing(true);
    try {
      const version = await finAiTestLabService.publishPrompt(selectedId);
      setVersions((items) => [version, ...items.filter((item) => item.id !== version.id)]);
      selectVersion(version);
      toast.success(`Đã phát hành Prompt v${version.version}! Phiên bản này đang có hiệu lực.`);
    } catch {
      toast.error("Không thể phát hành Prompt. Hãy kiểm tra lại kết nối.");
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
      toast.success(`Đã tạo bản nháp Rollback từ v${version.version}.`);
    } catch {
      toast.error("Không thể tạo bản rollback.");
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
        title="Chỉ Dẫn & Tính Cách Fin AI (Instructions)"
        description="Định hình danh xưng, phong cách hội thoại, logic trích dẫn từ tri thức và các ranh giới ứng xử cho Fin AI khi trả lời khách hàng. Phiên bản xuất bản sẽ áp dụng cho toàn bộ kênh giao tiếp."
        icon={<Bot className="h-4.5 w-4.5" />}
        onOpenTestLab={onOpenTestLab}
        primaryAction={{
          label: "Tạo bản nháp mới",
          onClick: newDraft,
        }}
      />

      {/* 2. Top Stats Overview Bar */}
      <div className="grid grid-cols-2 gap-3.5 sm:grid-cols-4">
        <StatMetricCard
          title="Phiên bản hiện tại"
          value={selected ? `v${selected.version}` : "Draft"}
          badge={{
            label: selected?.status ?? "DRAFT",
            variant: selected?.status === "PUBLISHED" ? "emerald" : "amber",
          }}
          icon={<Bot className="h-4 w-4 text-[#B5BBC5]" />}
        />

        <StatMetricCard
          title="Độ dài văn bản"
          value={wordCount}
          unit={`từ (${instructions.length} ký tự)`}
          icon={<FileText className="h-4 w-4 text-[#B5BBC5]" />}
        />

        <StatMetricCard
          title="Ước lượng Tokens"
          value={`~${tokenEstimate}`}
          unit="tokens / turn"
          icon={<Zap className="h-4 w-4 text-amber-400" />}
        />

        <StatMetricCard
          title="Grounding Enforcement"
          value="Bắt buộc"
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
          title="Lịch sử Prompt"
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
