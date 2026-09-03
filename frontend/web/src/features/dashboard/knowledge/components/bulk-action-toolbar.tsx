"use client";

import { useState } from "react";
import { App, Button, Dropdown, Modal, Popconfirm, Select, Spin, type MenuProps } from "antd";
import {
  CheckOutlined,
  DownOutlined,
  ExportOutlined,
  FolderOutlined,
  InboxOutlined,
  DeleteOutlined,
  RobotOutlined,
  CustomerServiceOutlined,
  QuestionCircleOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import {
  knowledgeContentService,
  type BulkActionType,
  type ContentSummaryResponse,
} from "@/services/knowledge-content.service";

interface BulkActionToolbarProps {
  selectedIds: string[];
  selectedContents: ContentSummaryResponse[];
  onDone: () => void;
  onClearSelection: () => void;
}

function reportResult(label: string, result: { succeeded: string[]; failed: { id: string; reason: string }[] }) {
  if (result.failed.length === 0) {
    toast.success(`${label}: applied to ${result.succeeded.length} item(s)`);
    return;
  }
  if (result.succeeded.length === 0) {
    toast.error(`${label} failed for all ${result.failed.length} item(s): ${result.failed[0].reason}`);
    return;
  }
  toast.warning(
    `${label}: ${result.succeeded.length} succeeded, ${result.failed.length} failed (${result.failed[0].reason}${
      result.failed.length > 1 ? ", ..." : ""
    })`
  );
}

export function BulkActionToolbar({
  selectedIds,
  selectedContents,
  onDone,
  onClearSelection,
}: BulkActionToolbarProps) {
  const { hasPermission } = usePermissions();
  const { modal } = App.useApp();
  const { folders } = useKnowledgeFolders();
  const activeWorkspaceId = useActiveWorkspace();
  const [isBusy, setIsBusy] = useState(false);
  const [moveModalOpen, setMoveModalOpen] = useState(false);
  const [targetFolderId, setTargetFolderId] = useState<string | undefined>(undefined);

  if (selectedIds.length === 0) return null;

  const run = async (
    label: string,
    action: BulkActionType,
    targetFolderIdArg?: string,
    channelValue?: boolean
  ) => {
    try {
      setIsBusy(true);
      const result = await knowledgeContentService.bulkAction({
        ids: selectedIds,
        action,
        targetFolderId: targetFolderIdArg,
        channelValue,
      });
      reportResult(label, result);
      onClearSelection();
      onDone();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : `Failed to run: ${label}`);
    } finally {
      setIsBusy(false);
    }
  };

  const runSetFinEnabled = (checked: boolean) => {
    if (checked) {
      modal.confirm({
        title: "Use for Fin AI?",
        content:
          "Một số nội dung đã chọn có thể là Internal article/Snippet — kiến thức trong đó có thể được dùng để trả lời khách hàng.",
        okText: "Bật",
        onOk: () => run("Enable Fin AI", "SET_FIN_ENABLED", undefined, true),
      });
      return;
    }
    run("Disable Fin AI", "SET_FIN_ENABLED", undefined, false);
  };

  const menuItems: MenuProps["items"] = [
    hasPermission("knowledge:publish_articles") && {
      key: "publish",
      label: "Publish",
      icon: <CheckOutlined />,
      onClick: () => run("Publish", "PUBLISH"),
    },
    {
      key: "archive",
      label: "Archive",
      icon: <InboxOutlined />,
      onClick: () => run("Archive", "ARCHIVE"),
    },
    {
      key: "move",
      label: "Move to folder…",
      icon: <FolderOutlined />,
      onClick: () => setMoveModalOpen(true),
    },
    hasPermission("knowledge:draft_articles") && {
      key: "fin",
      label: "Fin AI",
      icon: <RobotOutlined />,
      children: [
        { key: "fin-on", label: "Enable", onClick: () => runSetFinEnabled(true) },
        { key: "fin-off", label: "Disable", onClick: () => runSetFinEnabled(false) },
      ],
    },
    hasPermission("knowledge:draft_articles") &&
      (() => {
        const singleLive =
          selectedContents.length === 1 &&
          selectedContents[0].type === "PUBLIC_ARTICLE" &&
          selectedContents[0].helpcenterEnabled &&
          selectedContents[0].status === "PUBLISHED"
            ? selectedContents[0]
            : null;

        if (singleLive) {
          return {
            key: "helpcenter",
            label: "Help Center",
            icon: <QuestionCircleOutlined />,
            children: [
              {
                key: "helpcenter-open",
                label: "Open",
                icon: <ExportOutlined />,
                onClick: () => window.open(`/help/${activeWorkspaceId}/${singleLive.id}`, "_blank", "noopener"),
              },
              {
                key: "helpcenter-off",
                label: "Hide from Help Center",
                onClick: () => run("Hide from Help Center", "SET_HELPCENTER_ENABLED", undefined, false),
              },
            ],
          };
        }

        const hasUnpublished = selectedContents.some((c) => c.status !== "PUBLISHED");
        return {
          key: "helpcenter",
          label: "Help Center",
          icon: <QuestionCircleOutlined />,
          children: [
            {
              key: "helpcenter-on",
              label: "Show on Help Center",
              onClick: () =>
                modal.confirm({
                  title: "Show on Help Center?",
                  content: hasUnpublished
                    ? "Nội dung sẽ hiển thị công khai cho khách hàng trên trang Help Center. Lưu ý: một số item đã chọn còn DRAFT/ARCHIVED — bật cờ này KHÔNG tự publish, bài đó sẽ vẫn ẩn cho tới khi được Publish riêng."
                    : "Nội dung sẽ hiển thị công khai cho khách hàng trên trang Help Center.",
                  okText: "Bật",
                  onOk: () => run("Show on Help Center", "SET_HELPCENTER_ENABLED", undefined, true),
                }),
            },
            {
              key: "helpcenter-off",
              label: "Hide from Help Center",
              onClick: () => run("Hide from Help Center", "SET_HELPCENTER_ENABLED", undefined, false),
            },
          ],
        };
      })(),
    hasPermission("knowledge:draft_articles") && {
      key: "copilot",
      label: "Copilot",
      icon: <CustomerServiceOutlined />,
      children: [
        {
          key: "copilot-on",
          label: "Enable",
          onClick: () => run("Enable Copilot", "SET_COPILOT_ENABLED", undefined, true),
        },
        {
          key: "copilot-off",
          label: "Disable",
          onClick: () => run("Disable Copilot", "SET_COPILOT_ENABLED", undefined, false),
        },
      ],
    },
    hasPermission("knowledge:delete_content") && { type: "divider" as const },
    hasPermission("knowledge:delete_content") && {
      key: "delete",
      label: "Delete",
      icon: <DeleteOutlined />,
      danger: true,
      onClick: () =>
        modal.confirm({
          title: `Delete ${selectedIds.length} item(s)?`,
          content: "This cannot be undone.",
          okText: "Delete",
          okButtonProps: { danger: true },
          onOk: () => run("Delete", "DELETE"),
        }),
    },
  ].filter(Boolean) as MenuProps["items"];

  return (
    <div className="mb-4 flex flex-wrap items-center gap-2 rounded-xl border border-orange-500/20 bg-orange-500/5 px-4 py-2.5">
      <span className="text-sm font-semibold text-orange-300">{selectedIds.length} selected</span>

      <div className="ml-auto flex items-center gap-2">
        {isBusy && <Spin size="small" />}

        <Dropdown menu={{ items: menuItems }} disabled={isBusy} trigger={["click"]}>
          <Button>
            Actions <DownOutlined className="text-[10px]" />
          </Button>
        </Dropdown>

        <Popconfirm title="Clear all selections?" onConfirm={onClearSelection} okText="Clear" cancelText="Cancel">
          <Button type="text">Clear</Button>
        </Popconfirm>
      </div>

      <Modal
        title="Move to folder"
        open={moveModalOpen}
        onCancel={() => setMoveModalOpen(false)}
        onOk={async () => {
          await run("Move", "MOVE", targetFolderId);
          setMoveModalOpen(false);
        }}
        okButtonProps={{ disabled: !targetFolderId }}
      >
        <Select
          className="w-full"
          placeholder="Select destination folder"
          value={targetFolderId}
          onChange={setTargetFolderId}
          options={folders.map((f) => ({ value: f.id, label: `${"— ".repeat(f.depth)}${f.name}` }))}
        />
      </Modal>
    </div>
  );
}
