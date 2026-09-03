"use client";

import { useEffect, useState } from "react";
import { App, DatePicker, Select, Switch, Tag, Tooltip } from "antd";
import { InfoCircleOutlined } from "@ant-design/icons";
import dayjs from "dayjs";
import { formatServerTime } from "@/lib/datetime";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { KNOWLEDGE_LOCALES } from "../constants/locales";
import { useTeammateNames } from "../hooks/use-teammate-names";
import {
  knowledgeContentService,
  type AuthorityLevel,
  type ContentResponse,
  type UpdateContentRequest,
} from "@/services/knowledge-content.service";

const VISIBILITY_LABEL: Record<ContentResponse["visibility"], string> = {
  PUBLIC: "Public",
  INTERNAL: "Internal",
  AGENT_ONLY: "Agent only",
};

interface ContentMetadataPanelProps {
  content: ContentResponse;
  onChange: (patch: UpdateContentRequest) => void;
  disabled: boolean;
}

// F4 (knowledge-f4-editor-plan-v0.1.md) -- Khối Data ở đầu (D1), ma trận
// kênh × loại phản ánh vào switch Help Center (D5), cảnh báo bắt buộc bật
// Fin AI trên Internal/Snippet (D6), Scheduling gắn nhãn rõ (§2.3).
export function ContentMetadataPanel({ content, onChange, disabled }: ContentMetadataPanelProps) {
  const { folders } = useKnowledgeFolders();
  const { resolve } = useTeammateNames();
  const { modal } = App.useApp();

  // "Last updated by" không có trong ContentResponse (đính chính §1.2 tài
  // liệu trên) -- lấy từ bản version mới nhất, fallback về authorId nếu
  // content chưa từng publish (D3).
  const [lastEditedBy, setLastEditedBy] = useState<string | null>(null);
  useEffect(() => {
    let cancelled = false;
    knowledgeContentService
      .listVersions(content.id)
      .then((versions) => {
        if (!cancelled) setLastEditedBy(versions[0]?.editedBy ?? null);
      })
      .catch(() => {
        if (!cancelled) setLastEditedBy(null);
      });
    return () => {
      cancelled = true;
    };
  }, [content.id]);

  const helpcenterApplicable = content.type === "PUBLIC_ARTICLE";

  const handleFinToggle = (checked: boolean) => {
    if (checked && content.type !== "PUBLIC_ARTICLE") {
      modal.confirm({
        title: "Use for Fin AI?",
        content: "Kiến thức trong nội dung này có thể được dùng để trả lời khách hàng.",
        okText: "Bật",
        onOk: () => onChange({ finEnabled: true }),
      });
      return;
    }
    onChange({ finEnabled: checked });
  };

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1.5 rounded-md border border-white/8 bg-white/5 p-3 text-xs">
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Type</span>
          <Tag>{content.type}</Tag>
        </div>
        <div className="flex items-center justify-between gap-2">
          <span className="text-slate-500">Article ID</span>
          <span className="truncate text-slate-300" title={content.id}>
            {content.id.slice(0, 8)}…
          </span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Language</span>
          <span className="text-slate-300">
            {KNOWLEDGE_LOCALES.find((l) => l.value === content.locale)?.label ?? content.locale}
          </span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Created</span>
          <span className="text-slate-300">{formatServerTime(content.createdAt)}</span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Created by</span>
          <span className="text-slate-300">{resolve(content.authorId)}</span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Last updated</span>
          <span className="text-slate-300">{formatServerTime(content.updatedAt)}</span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Last updated by</span>
          <span className="text-slate-300">{resolve(lastEditedBy ?? content.authorId)}</span>
        </div>
        {/* knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D24/D26 -- chỉ hiện
            khi bài ĐANG bật Help Center. Bài bật từ trước thay đổi này có
            helpcenterEnabledBy/At = null -> hiện "—", không ẩn dòng. */}
        {content.helpcenterEnabled && (
          <>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Shown on Help Center by</span>
              <span className="text-slate-300">
                {content.helpcenterEnabledBy ? resolve(content.helpcenterEnabledBy) : "—"}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Shown on Help Center at</span>
              <span className="text-slate-300">{formatServerTime(content.helpcenterEnabledAt)}</span>
            </div>
          </>
        )}
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">Folder</label>
        <Select
          className="w-full"
          allowClear
          placeholder="No folder"
          disabled={disabled}
          value={content.folderId ?? undefined}
          onChange={(folderId) => (folderId ? onChange({ folderId }) : onChange({ clearFolder: true }))}
          options={folders.map((f) => ({ value: f.id, label: `${"— ".repeat(f.depth)}${f.name}` }))}
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">Visibility</label>
        {/* B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.4/§11.5) -- không
            còn sửa được: nó tự suy từ Type lúc tạo (Public article -> Public,
            còn lại -> Internal) và không phải cổng chặn Fin nữa -- cổng thật
            là "Use for Fin AI" bên dưới. Hiện thị để mô tả, không phải chọn. */}
        <div className="rounded-md border border-white/8 bg-white/5 px-3 py-1.5 text-sm text-slate-300">
          {VISIBILITY_LABEL[content.visibility]}
        </div>
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">Authority level</label>
        <Select<AuthorityLevel>
          className="w-full"
          disabled={disabled}
          value={content.authorityLevel}
          onChange={(authorityLevel) => onChange({ authorityLevel })}
          options={[
            { value: "OFFICIAL_POLICY", label: "Official policy" },
            { value: "PRODUCT_DOC", label: "Product doc" },
            { value: "FAQ", label: "FAQ" },
            { value: "AGENT_TRANSCRIPT", label: "Agent transcript" },
            { value: "EXTERNAL_CONTRIBUTED", label: "External contributed" },
          ]}
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">Locale</label>
        <Select
          className="w-full"
          disabled={disabled}
          value={content.locale}
          onChange={(locale) => onChange({ locale })}
          options={KNOWLEDGE_LOCALES}
        />
      </div>

      <div className="border-t border-white/8 pt-3">
        <div className="mb-2 flex items-center justify-between">
          <span className="text-sm text-slate-200">Use for Fin AI</span>
          <Switch disabled={disabled} checked={content.finEnabled} onChange={handleFinToggle} />
        </div>
        <div className="mb-2 flex items-center justify-between">
          <span className="text-sm text-slate-200">Use for Copilot</span>
          <Switch
            disabled={disabled}
            checked={content.copilotEnabled}
            onChange={(copilotEnabled) => onChange({ copilotEnabled })}
          />
        </div>
        <div className="flex items-center justify-between">
          <span className="flex items-center gap-1.5 text-sm text-slate-200">
            Show on Help Center
            {!helpcenterApplicable && (
              <Tooltip title="Chỉ áp dụng cho Public article — ma trận kênh × loại không cho phép bật ở loại này">
                <InfoCircleOutlined className="text-slate-500" />
              </Tooltip>
            )}
          </span>
          <Switch
            disabled={disabled || !helpcenterApplicable}
            checked={content.helpcenterEnabled}
            onChange={(helpcenterEnabled) => onChange({ helpcenterEnabled })}
          />
        </div>
      </div>

      <div className="border-t border-white/8 pt-3">
        <div className="mb-1 text-xs font-bold uppercase tracking-wider text-slate-500">Scheduling</div>
        <p className="mb-2 text-[11px] leading-relaxed text-slate-500">
          Áp dụng cho toàn bộ nội dung, không tách riêng theo từng kênh (Fin AI / Copilot / Help Center).
        </p>
        <label className="mb-1 block text-xs font-medium text-slate-400">Effective from</label>
        <DatePicker
          className="w-full"
          disabled={disabled}
          showTime
          value={content.effectiveFrom ? dayjs(content.effectiveFrom) : undefined}
          onChange={(date) => onChange({ effectiveFrom: date ? date.toISOString() : undefined })}
        />
      </div>
      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">Effective to (optional)</label>
        <DatePicker
          className="w-full"
          disabled={disabled}
          showTime
          allowClear
          value={content.effectiveTo ? dayjs(content.effectiveTo) : undefined}
          onChange={(date) => (date ? onChange({ effectiveTo: date.toISOString() }) : onChange({ clearEffectiveTo: true }))}
        />
      </div>
    </div>
  );
}
