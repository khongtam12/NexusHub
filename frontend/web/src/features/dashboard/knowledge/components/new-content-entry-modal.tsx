"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Modal, Tag } from "antd";
import {
  ArrowLeftOutlined,
  CloudUploadOutlined,
  EditOutlined,
  FilePdfOutlined,
  FileTextOutlined,
  GithubOutlined,
  GlobalOutlined,
  LockOutlined,
  SnippetsOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import type { AuthorityLevel, ContentType } from "@/services/knowledge-content.service";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import { createUntitledContent } from "../lib/create-untitled-content";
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
    description: "For Help Center / Fin AI",
    icon: <FileTextOutlined />,
  },
  {
    type: "INTERNAL_ARTICLE",
    label: "Internal article",
    description: "For agents + Fin AI",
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
  description?: string;
  icon: React.ReactNode;
  comingSoon: boolean;
}

const CONNECTOR_OPTIONS: ConnectorOption[] = [
  { kind: "WEBSITE_CRAWL", label: "Website", icon: <GlobalOutlined />, comingSoon: false },
  { kind: "PDF_UPLOAD", label: "Upload a document", icon: <FilePdfOutlined />, comingSoon: false },
  {
    kind: "GITHUB",
    label: "GitHub",
    description: "Connected: pick a repo. Not connected: connect your account or paste a public repo",
    icon: <GithubOutlined />,
    comingSoon: false,
  },
];

interface NewContentEntryModalProps {
  folderId: string | null;
  initialManualType?: ContentType;
  onClose: () => void;
}

function OptionCard({
  icon,
  label,
  description,
  disabled,
  badge,
  onClick,
}: {
  icon: React.ReactNode;
  label: string;
  description?: string;
  disabled?: boolean;
  badge?: string;
  onClick?: () => void;
}) {
  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onClick}
      className={`flex flex-col items-start gap-2 rounded-xl border border-white/8 bg-white/[0.02] p-4 text-left transition ${
        disabled ? "cursor-not-allowed opacity-50" : "cursor-pointer hover:bg-white/5"
      }`}
    >
      <span className="text-xl text-slate-300">{icon}</span>
      <span className="flex items-center gap-2 text-sm font-medium text-white">
        {label}
        {badge && <Tag className="text-[10px]">{badge}</Tag>}
      </span>
      {description && <span className="text-xs text-slate-500">{description}</span>}
    </button>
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
  const [authorityLevel, setAuthorityLevel] = useState<AuthorityLevel>();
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

  const handleManualPick = async (type: ContentType) => {
    if (!authorityLevel) return;
    setIsCreating(true);
    try {
      const content = await createUntitledContent(type, folderId, authorityLevel);
      router.push(`/dashboard/knowledge/contents/${content.id}`);
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create content");
      setIsCreating(false);
    }
  };

  const title =
    step === "root" ? "New content" : step === "manual" ? "Write content" : "Connect a source";
  const showBack = !initialManualType && canPickBranch && step !== "root";
  const manualOptions = initialManualType
    ? MANUAL_OPTIONS.filter((option) => option.type === initialManualType)
    : MANUAL_OPTIONS;

  return (
    <Modal
      title={
        <div className="flex items-center gap-2">
          {showBack && (
            <button
              type="button"
              onClick={() => setStep("root")}
              className="flex h-6 w-6 items-center justify-center rounded text-slate-400 hover:bg-white/10 hover:text-white"
            >
              <ArrowLeftOutlined className="text-[13px]" />
            </button>
          )}
          {title}
        </div>
      }
      open
      onCancel={onClose}
      footer={null}
    >
      {step === "root" && (
        <div className="grid grid-cols-2 gap-3">
          <OptionCard
            icon={<EditOutlined />}
            label="Write content"
            description="Public article, internal article, or snippet"
            onClick={() => setStep("manual")}
          />
          <OptionCard
            icon={<CloudUploadOutlined />}
            label="Connect a source"
            description="Website, document, or app"
            onClick={() => setStep("external")}
          />
        </div>
      )}

      {step === "manual" && (
        <div className="space-y-5">
          <KnowledgeAuthorityField
            variant="chips"
            label="1. Choose document type"
            value={authorityLevel}
            onChange={setAuthorityLevel}
            disabled={isCreating}
          />
          <div className="space-y-2">
            <span className="block text-xs font-medium text-slate-300">
              2. Choose format
              {!authorityLevel && (
                <span className="ml-1.5 font-normal text-slate-500">
                  (select a document type above first)
                </span>
              )}
            </span>
            <div className={initialManualType ? "grid gap-3" : "grid gap-3 sm:grid-cols-3"}>
              {manualOptions.map((opt) => (
                <OptionCard
                  key={opt.type}
                  icon={opt.icon}
                  label={initialManualType ? `Create ${opt.label.toLowerCase()}` : opt.label}
                  description={opt.description}
                  disabled={isCreating || !authorityLevel}
                  onClick={() => handleManualPick(opt.type)}
                />
              ))}
            </div>
          </div>
        </div>
      )}

      {step === "external" && (
        <div className="grid grid-cols-3 gap-3">
          {CONNECTOR_OPTIONS.map((opt) => (
            <OptionCard
              key={opt.kind}
              icon={opt.icon}
              label={opt.label}
              description={opt.description}
              disabled={opt.comingSoon || (opt.kind === "GITHUB" && isCheckingGithubConnection)}
              badge={opt.comingSoon ? "Coming soon" : undefined}
              onClick={() => handleConnectorPick(opt.kind)}
            />
          ))}
        </div>
      )}
    </Modal>
  );
}
