"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Modal, Tag } from "antd";
import {
  ArrowLeftOutlined,
  CloudUploadOutlined,
  EditOutlined,
  FileTextOutlined,
  LockOutlined,
  SnippetsOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import type { ContentType } from "@/services/knowledge-content.service";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import { createUntitledContent } from "../lib/create-untitled-content";
import { CreateSourceModal } from "./create-source-modal";

// F3 (knowledge-f3-unified-new-content-plan-v0.1.md) -- điểm vào duy nhất
// hợp nhất "tạo thủ công" và "kết nối nguồn ngoài" (v0.2 §6.3). KHÔNG có
// ảnh 4 thật để đối chiếu trong phiên dựng component này -- danh sách 6
// connector lấy nguyên từ CreateSourceModal đã có (chắc chắn đúng nội
// dung), chỉ đổi cách trình bày dropdown -> lưới thẻ (suy luận bố cục, xem
// §7 R1 của tài liệu trên).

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
  comingSoon: boolean;
}

const CONNECTOR_OPTIONS: ConnectorOption[] = [
  { kind: "WEBSITE_CRAWL", label: "Website", comingSoon: false },
  { kind: "PDF_UPLOAD", label: "Upload a document", comingSoon: false },
  { kind: "CONFLUENCE", label: "Confluence", comingSoon: true },
  { kind: "NOTION", label: "Notion", comingSoon: true },
  { kind: "GURU", label: "Guru", comingSoon: true },
  { kind: "ZENDESK", label: "Zendesk", comingSoon: true },
];

interface NewContentEntryModalProps {
  folderId: string | null;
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

export function NewContentEntryModal({ folderId, onClose }: NewContentEntryModalProps) {
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const canManual = hasPermission("knowledge:manage_content");
  const canExternal = hasPermission("knowledge:manage_sources");
  const canPickBranch = canManual && canExternal;

  const [step, setStep] = useState<Step>(() => {
    if (canPickBranch) return "root";
    if (canManual) return "manual";
    return "external";
  });
  const [pickedConnector, setPickedConnector] = useState<ConnectorKind | null>(null);
  const [isCreating, setIsCreating] = useState(false);

  // Đã chọn connector thật -- bàn giao hoàn toàn sang CreateSourceModal đã
  // có (D5), không lồng 2 Modal.
  if (pickedConnector) {
    return (
      <CreateSourceModal
        initialConnectorKind={pickedConnector}
        lockConnectorKind
        onClose={onClose}
        onCreated={() => {
          router.push(`/dashboard/knowledge/sources/manage?connectorKind=${pickedConnector}`);
          onClose();
        }}
      />
    );
  }

  const handleManualPick = async (type: ContentType) => {
    setIsCreating(true);
    try {
      const content = await createUntitledContent(type, folderId);
      router.push(`/dashboard/knowledge/contents/${content.id}`);
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create content");
      setIsCreating(false);
    }
  };

  const title =
    step === "root" ? "New content" : step === "manual" ? "Write content" : "Connect a source";
  const showBack = canPickBranch && step !== "root";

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
        <div className="grid grid-cols-3 gap-3">
          {MANUAL_OPTIONS.map((opt) => (
            <OptionCard
              key={opt.type}
              icon={opt.icon}
              label={opt.label}
              description={opt.description}
              disabled={isCreating}
              onClick={() => handleManualPick(opt.type)}
            />
          ))}
        </div>
      )}

      {step === "external" && (
        <div className="grid grid-cols-3 gap-3">
          {CONNECTOR_OPTIONS.map((opt) => (
            <OptionCard
              key={opt.kind}
              icon={<CloudUploadOutlined />}
              label={opt.label}
              disabled={opt.comingSoon}
              badge={opt.comingSoon ? "Coming soon" : undefined}
              onClick={() => setPickedConnector(opt.kind)}
            />
          ))}
        </div>
      )}
    </Modal>
  );
}
