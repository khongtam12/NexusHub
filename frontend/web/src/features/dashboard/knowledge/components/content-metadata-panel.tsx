"use client";

import { useWorkspaceSchedulingTimezone, useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { WorkspaceSchedulePicker } from "@/components/ui/workspace-schedule-picker";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useId, useState } from "react";
import { App, Select, Switch, Tag, Tooltip } from "antd";
import { InfoCircleOutlined } from "@ant-design/icons";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { KNOWLEDGE_LOCALE_UI_ENABLED, KNOWLEDGE_LOCALES } from "../constants/locales";
import { useTeammateNames } from "../hooks/use-teammate-names";
import { AUTHORITY_LABELS } from "./knowledge-authority-field";
import {
  knowledgeContentService,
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
  onChange: (patch: UpdateContentRequest) => void | Promise<void>;
  onSchedulePendingChange: (field: "from" | "to", pending: boolean) => void;
  disabled: boolean;
}

export function ContentMetadataPanel({
  content,
  onChange,
  onSchedulePendingChange,
  disabled,
}: ContentMetadataPanelProps) {
  const timezone = useWorkspaceTimezone();
  const schedulingTimezone = useWorkspaceSchedulingTimezone();
  const scheduleId = useId();
  const [savingSchedule, setSavingSchedule] = useState(false);
  const { folders } = useKnowledgeFolders();
  const { resolve } = useTeammateNames();
  const { modal } = App.useApp();

  async function saveSchedule(update: UpdateContentRequest) {
    setSavingSchedule(true);
    try {
      await onChange(update);
    } finally {
      setSavingSchedule(false);
    }
  }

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
        content:
          "Content from this article may be used to answer customer questions.",
        okText: "Enable",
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
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Document type</span>
          <span className="text-slate-300">
            {AUTHORITY_LABELS[content.authorityLevel]}
          </span>
        </div>
        <div className="flex items-center justify-between gap-2">
          <span className="text-slate-500">Article ID</span>
          <span className="truncate text-slate-300" title={content.id}>
            {content.id.slice(0, 8)}…
          </span>
        </div>
        {KNOWLEDGE_LOCALE_UI_ENABLED && (
          <div className="flex items-center justify-between">
            <span className="text-slate-500">Language</span>
            <span className="text-slate-300">
              {KNOWLEDGE_LOCALES.find((l) => l.value === content.locale)?.label ??
                content.locale}
            </span>
          </div>
        )}
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Created</span>
          <span className="text-slate-300">
            {formatWorkspaceTimestamp(content.createdAt, timezone)}
          </span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Created by</span>
          <span className="text-slate-300">{resolve(content.authorId)}</span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Last updated</span>
          <span className="text-slate-300">
            {formatWorkspaceTimestamp(content.updatedAt, timezone)}
          </span>
        </div>
        <div className="flex items-center justify-between">
          <span className="text-slate-500">Last updated by</span>
          <span className="text-slate-300">
            {resolve(lastEditedBy ?? content.authorId)}
          </span>
        </div>
        {}
        {content.helpcenterEnabled && (
          <>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Shown on Help Center by</span>
              <span className="text-slate-300">
                {content.helpcenterEnabledBy
                  ? resolve(content.helpcenterEnabledBy)
                  : "—"}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Shown on Help Center at</span>
              <span className="text-slate-300">
                {formatWorkspaceTimestamp(content.helpcenterEnabledAt, timezone)}
              </span>
            </div>
          </>
        )}
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">
          Folder
        </label>
        <Select
          className="w-full"
          allowClear
          placeholder="No folder"
          disabled={disabled}
          value={content.folderId ?? undefined}
          onChange={(folderId) =>
            folderId ? onChange({ folderId }) : onChange({ clearFolder: true })
          }
          options={folders.map((f) => ({
            value: f.id,
            label: `${"— ".repeat(f.depth)}${f.name}`,
          }))}
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-400">
          Visibility
        </label>
        {}
        <div className="rounded-md border border-white/8 bg-white/5 px-3 py-1.5 text-sm text-slate-300">
          {VISIBILITY_LABEL[content.visibility]}
        </div>
      </div>

      {KNOWLEDGE_LOCALE_UI_ENABLED && (
        <div>
          <label className="mb-1 block text-xs font-medium text-slate-400">
            Locale
          </label>
          <Select
            className="w-full"
            disabled={disabled}
            value={content.locale}
            onChange={(locale) => onChange({ locale })}
            options={KNOWLEDGE_LOCALES}
          />
        </div>
      )}

      <div className="border-t border-white/8 pt-3">
        <div className="mb-2 flex items-center justify-between">
          <span className="text-sm text-slate-200">Use for Fin AI</span>
          <Switch
            disabled={disabled}
            checked={content.finEnabled}
            onChange={handleFinToggle}
          />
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
              <Tooltip title="Applies to Public articles only.">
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
        <div className="mb-1 text-xs font-bold uppercase tracking-wider text-slate-500">
          Scheduling
        </div>
        <p className="mb-2 text-[11px] leading-relaxed text-slate-500">
          Applies to the entire article across all channels (Fin AI, Copilot,
          and Help Center).
        </p>
        <label htmlFor={`${scheduleId}-from`} className="mb-1 block text-xs font-medium text-slate-400">
          Effective from
        </label>
        <WorkspaceSchedulePicker
          id={`${scheduleId}-from`}
          disabled={disabled || savingSchedule}
          allowClear={false}
          timeZone={schedulingTimezone}
          value={content.effectiveFrom}
          onChange={(instant) => instant ? saveSchedule({ effectiveFrom: instant }) : undefined}
          onPendingChange={(pending) => onSchedulePendingChange("from", pending)}
        />
      </div>
      <div>
        <label htmlFor={`${scheduleId}-to`} className="mb-1 block text-xs font-medium text-slate-400">
          Effective to (optional)
        </label>
        <WorkspaceSchedulePicker
          id={`${scheduleId}-to`}
          disabled={disabled || savingSchedule}
          timeZone={schedulingTimezone}
          value={content.effectiveTo}
          onChange={(instant) => saveSchedule(instant ? { effectiveTo: instant } : { clearEffectiveTo: true })}
          onPendingChange={(pending) => onSchedulePendingChange("to", pending)}
        />
      </div>
    </div>
  );
}
