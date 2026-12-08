"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Dropdown, Input, Modal, type MenuProps } from "antd";
import { BookOutlined, DeleteOutlined, DownOutlined, SaveOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { knowledgeSavedViewService, type SavedViewResponse } from "@/services/knowledge-saved-view.service";
import { DEFAULT_CONTENT_FILTERS, type ContentFiltersValue } from "./content-filters";

interface SavedFilterJson {
  q?: string;
  type?: string;
  status?: string;
  finEnabled?: boolean;
  copilotEnabled?: boolean;
  helpcenterEnabled?: boolean;
  locale?: string;
  reviewStatus?: string;
  connectorKind?: string;
  tagIds?: string[];
  /** Views saved before several tags could be picked. */
  tagId?: string;
}

function toFilterJson(value: ContentFiltersValue): string {
  const payload: SavedFilterJson = {};
  if (value.search) payload.q = value.search;
  if (value.type !== "ANY") payload.type = value.type;
  if (value.status !== "ANY") payload.status = value.status;
  if (value.finEnabled !== "ANY") payload.finEnabled = value.finEnabled === "true";
  if (value.copilotEnabled !== "ANY") payload.copilotEnabled = value.copilotEnabled === "true";
  if (value.helpcenterEnabled !== "ANY") payload.helpcenterEnabled = value.helpcenterEnabled === "true";
  if (value.locale !== "ANY") payload.locale = value.locale;
  if (value.reviewStatus !== "ANY") payload.reviewStatus = value.reviewStatus;
  if (value.connectorKind !== "ANY") payload.connectorKind = value.connectorKind;
  if (value.tagIds.length > 0) payload.tagIds = value.tagIds;
  return JSON.stringify(payload);
}

function fromFilterJson(raw: string): ContentFiltersValue {
  try {
    const parsed: SavedFilterJson = JSON.parse(raw);
    return {
      search: parsed.q ?? "",
      type: parsed.type ?? "ANY",
      status: parsed.status ?? "ANY",
      finEnabled: parsed.finEnabled === undefined ? "ANY" : String(parsed.finEnabled),
      copilotEnabled: parsed.copilotEnabled === undefined ? "ANY" : String(parsed.copilotEnabled),
      helpcenterEnabled: parsed.helpcenterEnabled === undefined ? "ANY" : String(parsed.helpcenterEnabled),
      locale: parsed.locale ?? "ANY",
      reviewStatus: parsed.reviewStatus ?? "ANY",
      connectorKind: parsed.connectorKind ?? "ANY",
      tagIds: parsed.tagIds ?? (parsed.tagId ? [parsed.tagId] : []),
    };
  } catch {
    return DEFAULT_CONTENT_FILTERS;
  }
}

interface SavedViewsDropdownProps {
  currentFilters: ContentFiltersValue;
  onApply: (filters: ContentFiltersValue) => void;
}

export function SavedViewsDropdown({ currentFilters, onApply }: SavedViewsDropdownProps) {
  const { hasPermission } = usePermissions();
  const canManage = hasPermission("knowledge:saved_views");
  const [views, setViews] = useState<SavedViewResponse[]>([]);
  const [showSaveModal, setShowSaveModal] = useState(false);
  const [nameInput, setNameInput] = useState("");
  const [isSaving, setIsSaving] = useState(false);
  const [deletingId, setDeletingId] = useState<string | null>(null);

  const reload = useCallback(() => {
    knowledgeSavedViewService.listSavedViews().then(setViews).catch(() => setViews([]));
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  if (!canManage) return null;

  const saveCurrentView = async () => {
    const trimmed = nameInput.trim();
    if (!trimmed) {
      toast.error("View name cannot be empty");
      return;
    }
    setIsSaving(true);
    try {
      await knowledgeSavedViewService.createSavedView({
        name: trimmed,
        filterJson: toFilterJson(currentFilters),
      });
      toast.success("Saved view created");
      setShowSaveModal(false);
      setNameInput("");
      reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to save view");
    } finally {
      setIsSaving(false);
    }
  };

  const deleteView = async (view: SavedViewResponse) => {
    setDeletingId(view.id);
    try {
      await knowledgeSavedViewService.deleteSavedView(view.id);
      toast.success(`Deleted saved view "${view.name}"`);
      reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to delete saved view");
    } finally {
      setDeletingId(null);
    }
  };

  const items: MenuProps["items"] = [
    ...views.map((v) => ({
      key: v.id,
      label: (
        <div className="flex items-center justify-between gap-3 min-w-[180px]">
          <span className="truncate">{v.name}</span>
          <button
            type="button"
            disabled={deletingId === v.id}
            onClick={(e) => {
              e.stopPropagation();
              void deleteView(v);
            }}
            title="Delete saved view"
            aria-label={`Delete saved view ${v.name}`}
            className="shrink-0 rounded p-0.5 text-slate-400 transition hover:bg-rose-500/15 hover:text-rose-400 disabled:opacity-40 cursor-pointer"
          >
            <DeleteOutlined className="text-xs" />
          </button>
        </div>
      ),
      onClick: () => onApply(fromFilterJson(v.filterJson)),
    })),
    views.length > 0 ? { type: "divider" as const } : null,
    {
      key: "__save__",
      label: "Save current filters as view",
      icon: <SaveOutlined />,
      onClick: () => setShowSaveModal(true),
    },
  ].filter(Boolean) as MenuProps["items"];

  return (
    <>
      <Dropdown menu={{ items }} trigger={["click"]}>
        <Button icon={<BookOutlined />}>
          Saved views <DownOutlined className="text-[10px]" />
        </Button>
      </Dropdown>

      <Modal
        title="Save current filters"
        open={showSaveModal}
        onCancel={() => setShowSaveModal(false)}
        onOk={saveCurrentView}
        confirmLoading={isSaving}
        okButtonProps={{ disabled: !nameInput.trim() }}
      >
        <Input
          autoFocus
          maxLength={100}
          placeholder="View name"
          value={nameInput}
          onChange={(e) => setNameInput(e.target.value)}
          onPressEnter={saveCurrentView}
        />
      </Modal>
    </>
  );
}
