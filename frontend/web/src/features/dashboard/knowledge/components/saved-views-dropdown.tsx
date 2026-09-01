"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Dropdown, Input, Modal, type MenuProps } from "antd";
import { BookOutlined, DownOutlined, SaveOutlined } from "@ant-design/icons";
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
  // Giai đoạn E5 (knowledge-w1-master-execution-plan-v1.0.md, nối C4/N12).
  reviewStatus?: string;
  // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D2).
  connectorKind?: string;
}

// F5 (knowledge-f5-completion-plan-v0.1.md §3 D7) -- thêm copilotEnabled/
// helpcenterEnabled, đúng khuôn finEnabled đã có.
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

  const reload = useCallback(() => {
    knowledgeSavedViewService.listSavedViews().then(setViews).catch(() => setViews([]));
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  if (!canManage) return null;

  const saveCurrentView = async () => {
    if (!nameInput.trim()) return;
    setIsSaving(true);
    try {
      await knowledgeSavedViewService.createSavedView({
        name: nameInput.trim(),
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

  const items: MenuProps["items"] = [
    ...views.map((v) => ({
      key: v.id,
      label: v.name,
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
          placeholder="View name"
          value={nameInput}
          onChange={(e) => setNameInput(e.target.value)}
          onPressEnter={saveCurrentView}
        />
      </Modal>
    </>
  );
}
