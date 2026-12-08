"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Modal, Tooltip, TreeSelect } from "antd";
import {
  ArrowLeftOutlined,
  ArrowRightOutlined,
  CheckCircleFilled,
  CloudUploadOutlined,
  EditOutlined,
  FilePdfOutlined,
  FileTextOutlined,
  FolderOutlined,
  GithubOutlined,
  GlobalOutlined,
  LoadingOutlined,
  LockOutlined,
  SnippetsOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { useKnowledgeFoldersStore } from "@/stores/knowledge-folders-store";
import type { AuthorityLevel, ContentType } from "@/services/knowledge-content.service";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import { createUntitledContent } from "../lib/create-untitled-content";
import { buildFolderTreeData } from "../lib/folder-tree";
import { KnowledgeAuthorityField } from "./knowledge-authority-field";
import { CreateSourceModal } from "./create-source-modal";
import { GithubRepoPickerModal } from "./github-repo-picker-modal";
import { GithubEntryChoiceModal } from "./github-entry-choice-modal";
import { useGithubSourceEntry } from "../hooks/use-github-source-entry";

type Step = "root" | "manual" | "external";

interface ManualOption {
  type: ContentType;
  label: string;
  description: string;
  icon: React.ReactNode;
}

const MANUAL_OPTIONS: ManualOption[] = [
  {
    type: "PUBLIC_ARTICLE",
    label: "Public article",
    description: "For Help Center and Fin AI",
    icon: <FileTextOutlined />,
  },
  {
    type: "INTERNAL_ARTICLE",
    label: "Internal article",
    description: "For agents and Fin AI only",
    icon: <LockOutlined />,
  },
  {
    type: "SNIPPET",
    label: "Snippet",
    description: "Short reusable answer",
    icon: <SnippetsOutlined />,
  },
];

interface ConnectorOption {
  kind: ConnectorKind;
  label: string;
  description: string;
  hint?: string;
  icon: React.ReactNode;
}

const CONNECTOR_OPTIONS: ConnectorOption[] = [
  {
    kind: "WEBSITE_CRAWL",
    label: "Website",
    description: "Crawl one page or a whole site",
    icon: <GlobalOutlined />,
  },
  {
    kind: "PDF_UPLOAD",
    label: "Upload a document",
    description: "PDF files, many at once",
    icon: <FilePdfOutlined />,
  },
  {
    kind: "GITHUB",
    label: "GitHub",
    description: "Sync Markdown from a repo",
    hint: "Connected: pick a repo. Not connected: connect your account or paste a public repo.",
    icon: <GithubOutlined />,
  },
];

const FOCUS_RING =
  "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-orange-500/60";

interface NewContentEntryModalProps {
  folderId: string | null;
  initialManualType?: ContentType;
  onClose: () => void;
}

function BranchCard({
  icon,
  accent,
  label,
  description,
  chips,
  onClick,
}: {
  icon: React.ReactNode;
  accent: string;
  label: string;
  description: string;
  chips: string[];
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`group flex cursor-pointer flex-col gap-4 rounded-2xl border border-white/8 bg-white/[0.02] p-5 text-left transition hover:border-orange-500/50 hover:bg-white/[0.04] ${FOCUS_RING}`}
    >
      <div className="flex items-start justify-between">
        <span className={`flex h-11 w-11 items-center justify-center rounded-xl text-lg ${accent}`}>
          {icon}
        </span>
        <ArrowRightOutlined className="text-sm text-slate-600 transition group-hover:translate-x-0.5 group-hover:text-orange-400" />
      </div>
      <div>
        <div className="text-[15px] font-semibold text-white">{label}</div>
        <div className="mt-1 text-xs text-slate-400">{description}</div>
      </div>
      <div className="flex flex-wrap gap-1.5 border-t border-white/5 pt-3">
        {chips.map((chip) => (
          <span key={chip} className="rounded-md bg-white/5 px-2 py-0.5 text-[11px] text-slate-400">
            {chip}
          </span>
        ))}
      </div>
    </button>
  );
}

function FormatCard({
  option,
  selected,
  disabled,
  onSelect,
}: {
  option: ManualOption;
  selected: boolean;
  disabled: boolean;
  onSelect: () => void;
}) {
  return (
    <button
      type="button"
      role="radio"
      aria-checked={selected}
      disabled={disabled}
      onClick={onSelect}
      className={`relative flex h-full cursor-pointer flex-col items-start gap-3 rounded-xl border p-4 text-left transition disabled:cursor-not-allowed disabled:opacity-60 ${FOCUS_RING} ${
        selected
          ? "border-orange-500/60 bg-orange-500/10"
          : "border-white/8 bg-white/[0.02] hover:border-white/20 hover:bg-white/[0.04]"
      }`}
    >
      {selected && <CheckCircleFilled className="absolute right-3 top-3 text-base text-orange-400" />}
      <span
        className={`flex h-9 w-9 items-center justify-center rounded-lg text-base ${
          selected ? "bg-orange-500/20 text-orange-300" : "bg-white/5 text-slate-300"
        }`}
      >
        {option.icon}
      </span>
      <div>
        <div className="text-sm font-medium text-white">{option.label}</div>
        <div className="mt-0.5 text-xs text-slate-500">{option.description}</div>
      </div>
    </button>
  );
}

function ConnectorCard({
  option,
  loading,
  onClick,
}: {
  option: ConnectorOption;
  loading: boolean;
  onClick: () => void;
}) {
  const card = (
    <button
      type="button"
      disabled={loading}
      onClick={onClick}
      className={`group flex h-full w-full cursor-pointer flex-col items-start gap-3 rounded-xl border border-white/8 bg-white/[0.02] p-4 text-left transition hover:border-orange-500/50 hover:bg-white/[0.04] disabled:cursor-wait disabled:opacity-60 ${FOCUS_RING}`}
    >
      <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-white/5 text-base text-slate-300 transition group-hover:text-white">
        {loading ? <LoadingOutlined /> : option.icon}
      </span>
      <div>
        <div className="text-sm font-medium text-white">{option.label}</div>
        <div className="mt-0.5 text-xs text-slate-500">{option.description}</div>
      </div>
    </button>
  );
  return option.hint ? <Tooltip title={option.hint}>{card}</Tooltip> : card;
}

function FolderTargetRow({
  value,
  treeData,
  disabled,
  onChange,
}: {
  value: string | null;
  treeData: ReturnType<typeof buildFolderTreeData>;
  disabled?: boolean;
  onChange: (value: string | null) => void;
}) {
  return (
    <div className="flex items-center gap-3 rounded-xl border border-white/8 bg-white/[0.02] px-3 py-1.5">
      <FolderOutlined className="text-slate-400" />
      <span className="shrink-0 text-xs font-medium text-slate-400">Save to</span>
      <TreeSelect
        className="min-w-0 flex-1"
        variant="borderless"
        allowClear
        showSearch
        treeDefaultExpandAll
        placeholder="No folder (uncategorized)"
        treeData={treeData}
        treeNodeFilterProp="title"
        value={value ?? undefined}
        disabled={disabled}
        onChange={(next) => onChange((next as string | undefined) ?? null)}
      />
    </div>
  );
}

export function NewContentEntryModal({ folderId, initialManualType, onClose }: NewContentEntryModalProps) {
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const canManual = hasPermission("knowledge:manage_content");
  const canExternal = hasPermission("knowledge:manage_sources");
  const canPickBranch = canManual && canExternal;

  const [step, setStep] = useState<Step>(() => {
    if (initialManualType && canManual) return "manual";
    if (canPickBranch) return "root";
    if (canManual) return "manual";
    return "external";
  });
  const [pickedConnector, setPickedConnector] = useState<ConnectorKind | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [selectedType, setSelectedType] = useState<ContentType | null>(initialManualType ?? null);
  const [authorityLevel, setAuthorityLevel] = useState<AuthorityLevel>();
  const [targetFolderId, setTargetFolderId] = useState<string | null>(folderId);

  const { folders } = useKnowledgeFolders();
  const foldersLoaded = useKnowledgeFoldersStore((s) => s.hasLoaded);
  const folderTreeData = buildFolderTreeData(folders);
  // A folder deleted elsewhere (stale ?folderId=) must not reach the TreeSelect
  // as a raw id or be sent to the backend.
  const effectiveFolderId =
    targetFolderId && foldersLoaded && !folders.some((f) => f.id === targetFolderId)
      ? null
      : targetFolderId;

  const {
    repoPickerConnectionId,
    closeRepoPicker,
    showEntryChoice,
    closeEntryChoice,
    openGithubEntry,
    isCheckingGithubConnection,
  } = useGithubSourceEntry();

  if (repoPickerConnectionId) {
    return (
      <GithubRepoPickerModal
        connectionId={repoPickerConnectionId}
        initialFolderId={effectiveFolderId}
        onClose={() => {
          closeRepoPicker();
          onClose();
        }}
        onCreated={(sourceId, runId) => {
          closeRepoPicker();
          const params = new URLSearchParams({ connectorKind: "GITHUB" });
          if (sourceId && runId) {
            params.set("justCreatedSourceId", sourceId);
            params.set("justCreatedRunId", runId);
          }
          router.push(`/dashboard/knowledge/sources/manage?${params.toString()}`);
          onClose();
        }}
      />
    );
  }

  if (showEntryChoice) {
    return (
      <GithubEntryChoiceModal
        onClose={() => {
          closeEntryChoice();
          onClose();
        }}
        onChoosePublicRepo={() => {
          closeEntryChoice();
          setPickedConnector("GITHUB");
        }}
      />
    );
  }

  if (pickedConnector) {
    return (
      <CreateSourceModal
        initialConnectorKind={pickedConnector}
        lockConnectorKind
        initialFolderId={effectiveFolderId}
        onClose={onClose}
        onCreated={(sourceId, runId) => {
          const params = new URLSearchParams({ connectorKind: pickedConnector });
          if (sourceId && runId) {
            params.set("justCreatedSourceId", sourceId);
            params.set("justCreatedRunId", runId);
          }
          router.push(`/dashboard/knowledge/sources/manage?${params.toString()}`);
          onClose();
        }}
      />
    );
  }

  const handleConnectorPick = (kind: ConnectorKind) => {
    if (kind === "GITHUB") {
      openGithubEntry();
      return;
    }
    setPickedConnector(kind);
  };

  const canCreate = selectedType != null && authorityLevel != null && !isCreating;

  const handleCreate = async () => {
    if (!selectedType || !authorityLevel) return;
    setIsCreating(true);
    try {
      const content = await createUntitledContent(selectedType, effectiveFolderId, authorityLevel);
      router.push(`/dashboard/knowledge/contents/${content.id}`);
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create content");
      setIsCreating(false);
    }
  };

  const showBack = !initialManualType && canPickBranch && step !== "root";
  const title =
    step === "root" ? "New content" : step === "manual" ? "Write content" : "Connect a source";
  const subtitle =
    step === "root"
      ? "Choose how you want to add knowledge"
      : step === "manual"
        ? `${showBack ? "Step 2 of 2 · " : ""}Pick a format and a document type, then open the editor`
        : `${showBack ? "Step 2 of 2 · " : ""}Sync content from outside NexusHub`;

  return (
    <Modal
      title={
        <div className="flex items-center gap-3">
          {showBack && (
            <button
              type="button"
              aria-label="Back"
              onClick={() => setStep("root")}
              disabled={isCreating}
              className={`flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-lg border border-white/10 text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-50 ${FOCUS_RING}`}
            >
              <ArrowLeftOutlined className="text-[13px]" />
            </button>
          )}
          <div>
            <div className="text-base font-semibold leading-tight">{title}</div>
            <div className="mt-0.5 text-xs font-normal text-slate-400">{subtitle}</div>
          </div>
        </div>
      }
      open
      width={720}
      onCancel={isCreating ? undefined : onClose}
      maskClosable={!isCreating}
      footer={
        step === "manual" ? (
          <div className="flex justify-end gap-2">
            <Button onClick={onClose} disabled={isCreating}>
              Cancel
            </Button>
            <Button
              type="primary"
              loading={isCreating}
              disabled={!canCreate}
              onClick={handleCreate}
            >
              Create & open editor
            </Button>
          </div>
        ) : null
      }
    >
      <div className="pt-2">
        {step === "root" && (
          <div className="grid gap-4 sm:grid-cols-2">
            <BranchCard
              icon={<EditOutlined />}
              accent="bg-orange-500/15 text-orange-300"
              label="Write content"
              description="Write directly in NexusHub"
              chips={["Public article", "Internal article", "Snippet"]}
              onClick={() => setStep("manual")}
            />
            <BranchCard
              icon={<CloudUploadOutlined />}
              accent="bg-sky-500/15 text-sky-300"
              label="Connect a source"
              description="Sync content from outside NexusHub"
              chips={["Website", "PDF", "GitHub"]}
              onClick={() => setStep("external")}
            />
          </div>
        )}

        {step === "manual" && (
          <div className="space-y-6">
            <FolderTargetRow
              value={effectiveFolderId}
              treeData={folderTreeData}
              disabled={isCreating}
              onChange={setTargetFolderId}
            />
            <div className="space-y-2">
              <span className="block text-xs font-medium text-slate-300">Format</span>
              <div className="grid gap-3 sm:grid-cols-3" role="radiogroup" aria-label="Format">
                {MANUAL_OPTIONS.map((opt) => (
                  <FormatCard
                    key={opt.type}
                    option={opt}
                    selected={selectedType === opt.type}
                    disabled={isCreating}
                    onSelect={() => setSelectedType(opt.type)}
                  />
                ))}
              </div>
            </div>
            <KnowledgeAuthorityField
              variant="chips"
              label="Document type"
              value={authorityLevel}
              onChange={setAuthorityLevel}
              disabled={isCreating}
            />
          </div>
        )}

        {step === "external" && (
          <div className="space-y-6">
            <FolderTargetRow
              value={effectiveFolderId}
              treeData={folderTreeData}
              onChange={setTargetFolderId}
            />
            <div className="grid gap-3 sm:grid-cols-3">
              {CONNECTOR_OPTIONS.map((opt) => (
                <ConnectorCard
                  key={opt.kind}
                  option={opt}
                  loading={opt.kind === "GITHUB" && isCheckingGithubConnection}
                  onClick={() => handleConnectorPick(opt.kind)}
                />
              ))}
            </div>
            <p className="text-xs text-slate-500">
              You can still change the folder and other settings in the next step.
            </p>
          </div>
        )}
      </div>
    </Modal>
  );
}
