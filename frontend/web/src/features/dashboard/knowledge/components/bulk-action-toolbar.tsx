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
  // Record đầy đủ của các item đang chọn (khi đã tải được -- có thể thiếu
  // nếu item nằm ở trang chưa load). Chỉ dùng để quyết định hiện menu nào
  // (vd "Open" thay vì "Show on Help Center"), KHÔNG dùng để validate --
  // validate thật vẫn ở backend, đúng khuôn "best-effort per id" đã có.
  selectedContents: ContentSummaryResponse[];
  onDone: () => void;
  onClearSelection: () => void;
}

// Kết quả bulk luôn best-effort per-id (knowledge-api-contract-v0.1.md §2) —
// hiện rõ succeeded/failed thay vì gộp thành 1 toast chung chung, vì API đã
// trả đủ chi tiết lý do lỗi từng id.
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

  // F5 (knowledge-f5-completion-plan-v0.1.md §3 D6) -- cảnh báo B1.0 áp
  // dụng cho bulk enable Fin, đơn giản hoá: luôn hiện, không kiểm tra type
  // từng dòng đã chọn (selectedIds không mang type, dòng chọn có thể nằm
  // ở trang chưa tải). An toàn hơn bỏ sót.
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
    // F5 (knowledge-f5-completion-plan-v0.1.md §3 D4/D5) -- backend đã hỗ
    // trợ SET_FIN_ENABLED/SET_COPILOT_ENABLED từ B0.4, UI chưa từng nối
    // vào cho tới F5. Cùng quyền `draft_articles` đang gate 3 switch kênh
    // trong content-metadata-panel.tsx -- bulk là làm hàng loạt chính hành
    // động đó, không phải đường tắt quyền thấp hơn.
    hasPermission("knowledge:draft_articles") && {
      key: "fin",
      label: "Fin AI",
      icon: <RobotOutlined />,
      children: [
        { key: "fin-on", label: "Enable", onClick: () => runSetFinEnabled(true) },
        { key: "fin-off", label: "Disable", onClick: () => runSetFinEnabled(false) },
      ],
    },
    // Giai đoạn E5 (knowledge-w1-master-execution-plan-v1.0.md, nối C5/N11)
    // -- backend đã chặn item không phải PUBLIC_ARTICLE ở updateContent()
    // (B1.2), item sai loại chỉ lỗi lẻ qua reportResult(), không chặn cả lô.
    //
    // Bug tìm thấy khi user test E5: bật "Show on Help Center" cho 1 bài
    // đang DRAFT không báo lỗi gì (backend chỉ chặn theo TYPE, không chặn
    // theo STATUS -- cố ý, xem B1.2), nhưng bài không hề xuất hiện trên
    // trang public vì trang đó chỉ liệt kê PUBLISHED (ContentCountResponse
    // "Help Center" -- PUBLISHED + helpcenterEnabled + PUBLIC_ARTICLE).
    // Người dùng tưởng đã bật thành công mà không hiểu vì sao không thấy.
    // Khi CHỈ chọn đúng 1 item và item đó đã "Live" thật sự (PUBLISHED +
    // helpcenterEnabled), đổi hẳn qua "Open" để không còn mơ hồ; các case
    // còn lại (chưa live, hoặc chọn nhiều item) giữ nguyên 2 nút bật/tắt,
    // kèm cảnh báo nếu có item chưa publish trong lô đang chọn.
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
