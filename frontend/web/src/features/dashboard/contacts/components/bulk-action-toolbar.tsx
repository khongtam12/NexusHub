"use client";

import { useEffect, useState } from "react";
import { Button, Dropdown, Popconfirm, Spin } from "antd";
import {
  CheckOutlined,
  DownOutlined,
  DownloadOutlined,
  InboxOutlined,
  MailOutlined,
  SendOutlined,
  StopOutlined,
  TagOutlined,
} from "@ant-design/icons";
import type { MenuProps } from "antd";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { contactService, type BulkTargetRequest } from "@/services/contact.service";
import { tagService, type TagResponse } from "@/services/tag.service";

interface BulkActionToolbarProps {
  selectedIds: string[];
  /** When a segment is active and every row on the current page is selected,
   * allow applying the action to the whole segment (not just the visible page). */
  segmentId?: string | null;
  segmentTotal?: number;
  allPageRowsSelected?: boolean;
  onDone: () => void;
  onClearSelection: () => void;
}

export function BulkActionToolbar({
  selectedIds,
  segmentId,
  segmentTotal,
  allPageRowsSelected,
  onDone,
  onClearSelection,
}: BulkActionToolbarProps) {
  const currentUserId = useAuthStore((state) => state.user?.id);
  const [applyToSegment, setApplyToSegment] = useState(false);
  const [isBusy, setIsBusy] = useState(false);
  const [tags, setTags] = useState<TagResponse[]>([]);

  useEffect(() => {
    tagService
      .listTags("CONTACT")
      .then(setTags)
      .catch((err) => console.error("Failed to load tags for bulk toolbar", err));
  }, []);

  useEffect(() => {
    if (!allPageRowsSelected) setApplyToSegment(false);
  }, [allPageRowsSelected]);

  const canApplyToSegment = Boolean(segmentId) && allPageRowsSelected;
  const target: BulkTargetRequest =
    applyToSegment && segmentId ? { segmentId } : { contactIds: selectedIds };
  const targetCount = applyToSegment && segmentTotal !== undefined ? segmentTotal : selectedIds.length;

  const run = async (label: string, action: () => Promise<{ affected: number }>) => {
    try {
      setIsBusy(true);
      const result = await action();
      toast.success(`${label}: applied to ${result.affected} contact(s)`);
      onClearSelection();
      onDone();
    } catch (err) {
      console.error(`Bulk action failed: ${label}`, err);
      toast.error(`Failed to run: ${label}`);
    } finally {
      setIsBusy(false);
    }
  };

  if (selectedIds.length === 0) return null;

  const menuItems: MenuProps["items"] = [
    {
      key: "archive",
      label: "Archive users",
      icon: <InboxOutlined />,
      onClick: () => run("Archive", () => contactService.bulkArchive(target)),
    },
    {
      key: "unarchive",
      label: "Unarchive users",
      icon: <CheckOutlined />,
      onClick: () => run("Unarchive", () => contactService.bulkUnarchive(target)),
    },
    {
      key: "subscribe",
      label: "Subscribe users",
      icon: <MailOutlined />,
      onClick: () => run("Subscribe", () => contactService.bulkSubscribe(target)),
    },
    {
      key: "unsubscribe",
      label: "Unsubscribe users",
      icon: <StopOutlined />,
      onClick: () => run("Unsubscribe", () => contactService.bulkUnsubscribe(target)),
    },
    { type: "divider" },
    {
      key: "add-tag",
      label: "Add tag",
      icon: <TagOutlined />,
      disabled: tags.length === 0,
      children: tags.map((tag) => ({
        key: `add-tag:${tag.id}`,
        label: tag.name,
        onClick: () => run("Assign tag", () => contactService.bulkAssignTag(tag.id, target, currentUserId)),
      })),
    },
    {
      key: "remove-tag",
      label: "Remove tag",
      icon: <TagOutlined />,
      disabled: tags.length === 0,
      children: tags.map((tag) => ({
        key: `remove-tag:${tag.id}`,
        label: tag.name,
        onClick: () => run("Unassign tag", () => contactService.bulkUnassignTag(tag.id, target)),
      })),
    },
    { type: "divider" },
    {
      key: "export",
      label: "Export users",
      icon: <DownloadOutlined />,
      onClick: () => toast.info("Use the Export button above to export by the current filters"),
    },
  ];

  return (
    <div className="mb-4 flex flex-wrap items-center gap-2 rounded-xl border border-orange-500/20 bg-orange-500/5 px-4 py-2.5">
      <span className="text-sm font-semibold text-orange-300">
        {applyToSegment ? `All ${targetCount} contacts in segment` : `${targetCount} selected`}
      </span>

      {canApplyToSegment && (
        <button
          type="button"
          onClick={() => setApplyToSegment((v) => !v)}
          className="text-xs font-medium text-slate-400 underline decoration-dotted hover:text-white"
        >
          {applyToSegment ? "Only apply to selected rows" : `Apply to the whole segment (${segmentTotal ?? "?"})`}
        </button>
      )}

      <div className="ml-auto flex items-center gap-2">
        {isBusy && <Spin size="small" />}

        <Button
          icon={<SendOutlined />}
          onClick={() => toast.info("Bulk messaging is coming soon")}
        >
          New message
        </Button>

        <Dropdown
          menu={{
            items: tags.map((tag) => ({
              key: `standalone-add-tag:${tag.id}`,
              label: tag.name,
              onClick: () => run("Assign tag", () => contactService.bulkAssignTag(tag.id, target, currentUserId)),
            })),
            disabled: tags.length === 0,
          }}
          disabled={isBusy || tags.length === 0}
          trigger={["click"]}
        >
          <Button icon={<TagOutlined />}>Add tag</Button>
        </Dropdown>

        <Dropdown menu={{ items: menuItems }} disabled={isBusy} trigger={["click"]}>
          <Button>
            More <DownOutlined className="text-[10px]" />
          </Button>
        </Dropdown>

        <Popconfirm title="Clear all selections?" onConfirm={onClearSelection} okText="Clear" cancelText="Cancel">
          <Button type="text">Clear</Button>
        </Popconfirm>
      </div>
    </div>
  );
}
