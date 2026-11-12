"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Empty, Input, Popconfirm, Select, Table, Tabs, Tag, Tooltip } from "antd";
import { ArrowLeftOutlined, DeleteOutlined, EditOutlined, PlusOutlined, SearchOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { macroService, type Macro, type MacroVisibility } from "@/services/macro.service";
import { previewBody } from "@/features/dashboard/macros/utils/macro-tokens";
import { useMacroVariables } from "@/features/dashboard/macros/hooks/use-macro-variables";
import { invalidateComposerMacros } from "@/features/dashboard/macros/hooks/use-composer-macros";
import { MacroEditorModal } from "./macro-editor-modal";
import { ARCHIVED_INBOX_LABEL } from "../team-inbox-options";

const ALL_INBOXES = "__all__";

interface MacroCapabilities {
  canCreate: boolean;
  canEdit: boolean;
  canDelete: boolean;
}

export function MacrosSettings() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const returnConversationId = searchParams?.get("returnConversationId");
  const returnUrl =
    searchParams?.get("returnUrl") ||
    (returnConversationId ? `/dashboard/inbox?conversationId=${encodeURIComponent(returnConversationId)}` : null);

  const tenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const { variables } = useMacroVariables();

  // Quyền con chỉ có hiệu lực khi có quyền cha (khớp với backend).
  const canManageShared = can(PERMISSIONS.inbox.manageSharedMacros);
  const shared: MacroCapabilities = {
    canCreate: canManageShared && can(PERMISSIONS.inbox.createMacros),
    canEdit: canManageShared && can(PERMISSIONS.inbox.editMacros),
    canDelete: canManageShared && can(PERMISSIONS.inbox.deleteMacros),
  };
  const canPersonal = can(PERMISSIONS.inbox.personalMacros);
  const personal: MacroCapabilities = { canCreate: canPersonal, canEdit: canPersonal, canDelete: canPersonal };

  const [macros, setMacros] = useState<Macro[]>([]);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState<MacroVisibility>("SHARED");
  const [search, setSearch] = useState("");
  const [inboxFilter, setInboxFilter] = useState<string>(ALL_INBOXES);
  const [editor, setEditor] = useState<{ open: boolean; macro: Macro | null }>({ open: false, macro: null });

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    macroService
      .list()
      .then((result) => {
        if (!cancelled) setMacros(result);
      })
      .catch((err) => {
        console.error("Failed to load macros", err);
        if (!cancelled) toast.error("Không tải được danh sách macro");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId) return;
    conversationService
      .getInboxesByTenant(tenantId)
      .then(setTeamInboxes)
      .catch((err) => console.error("Failed to load team inboxes", err));
  }, [tenantId]);

  const labels = useMemo(() => Object.fromEntries(variables.map((v) => [v.key, v.label])), [variables]);
  const inboxNames = useMemo(() => new Map(teamInboxes.map((inbox) => [inbox.id, inbox.name])), [teamInboxes]);

  const visibleMacros = useMemo(() => {
    const keyword = search.trim().toLowerCase();
    return macros.filter((macro) => {
      if (macro.visibility !== activeTab) return false;
      if (keyword && !macro.name.toLowerCase().includes(keyword)) return false;
      if (activeTab === "SHARED" && inboxFilter !== ALL_INBOXES) {
        // Lọc theo inbox: macro dùng được ở inbox đó (không giới hạn, hoặc có chứa inbox).
        return macro.inboxIds.length === 0 || macro.inboxIds.includes(inboxFilter);
      }
      return true;
    });
  }, [macros, activeTab, search, inboxFilter]);

  const capabilities = activeTab === "SHARED" ? shared : personal;

  const handleDelete = async (macro: Macro) => {
    try {
      await macroService.remove(macro.visibility, macro.id);
      toast.success("Đã xoá macro");
      invalidateComposerMacros();
      setMacros((prev) => prev.filter((m) => m.id !== macro.id));
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không xoá được macro");
      }
    }
  };

  const handleSaved = (saved: Macro) => {
    setMacros((prev) => {
      const exists = prev.some((m) => m.id === saved.id);
      const next = exists ? prev.map((m) => (m.id === saved.id ? saved : m)) : [...prev, saved];
      return next.sort((a, b) => a.name.localeCompare(b.name, "vi", { sensitivity: "base" }));
    });
    invalidateComposerMacros();
    setEditor({ open: false, macro: null });
  };

  const renderScope = (macro: Macro) => {
    if (macro.inboxIds.length === 0) {
      return <span className="text-slate-400">Mọi team inbox</span>;
    }
    return (
      <div className="flex flex-wrap gap-1">
        {macro.inboxIds.map((id) => (
          <Tag key={id} className="m-0" color={inboxNames.has(id) ? undefined : "default"}>
            {inboxNames.get(id) ?? ARCHIVED_INBOX_LABEL}
          </Tag>
        ))}
      </div>
    );
  };

  const emptyText = (
    <Empty
      image={Empty.PRESENTED_IMAGE_SIMPLE}
      description={
        search || inboxFilter !== ALL_INBOXES
          ? "Không có macro phù hợp"
          : activeTab === "SHARED"
            ? "Chưa có macro dùng chung nào"
            : "Bạn chưa có macro cá nhân nào"
      }
    />
  );

  const tabContent = (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Input
          allowClear
          prefix={<SearchOutlined className="text-slate-500" />}
          placeholder="Tìm theo tên"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          className="w-full sm:w-64"
        />
        {activeTab === "SHARED" && (
          <Select
            value={inboxFilter}
            onChange={setInboxFilter}
            className="w-full sm:w-56"
            options={[
              { value: ALL_INBOXES, label: "Tất cả team inbox" },
              ...teamInboxes.map((inbox) => ({ value: inbox.id, label: inbox.name })),
            ]}
          />
        )}
        <div className="flex-1" />
        {capabilities.canCreate && (
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditor({ open: true, macro: null })}>
            Tạo macro
          </Button>
        )}
      </div>

      <Table<Macro>
        rowKey="id"
        loading={loading}
        dataSource={visibleMacros}
        pagination={visibleMacros.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
        locale={{ emptyText }}
        scroll={{ x: 720 }}
        columns={[
          {
            title: "Macro",
            key: "name",
            render: (_, macro) => (
              <div className="min-w-0 max-w-[420px]">
                <div className="flex items-center gap-2 font-medium text-slate-100">
                  {macro.name}
                  {macro.actions.length > 0 && (
                    <span className="rounded border border-violet-500/30 px-1 text-[10px] font-normal text-violet-300">
                      +{macro.actions.length} action
                    </span>
                  )}
                </div>
                <div className="truncate text-xs text-slate-500">
                  {macro.body ? previewBody(macro.body, labels) : <em>Chỉ có action</em>}
                </div>
              </div>
            ),
          },
          ...(activeTab === "SHARED"
            ? [{ title: "Phạm vi", key: "scope", width: 220, render: (_: unknown, macro: Macro) => renderScope(macro) }]
            : []),
          {
            title: "Lượt dùng",
            dataIndex: "usageCount",
            key: "usageCount",
            width: 100,
            align: "right" as const,
          },
          {
            title: "Cập nhật",
            dataIndex: "updatedAt",
            key: "updatedAt",
            width: 120,
            render: (value?: string) => (value ? new Date(value).toLocaleDateString("vi-VN") : "-"),
          },
          {
            title: "",
            key: "actions",
            width: 96,
            render: (_, macro) => (
              <div className="flex justify-end gap-1">
                {capabilities.canEdit && (
                  <Tooltip title="Sửa">
                    <Button type="text" icon={<EditOutlined />} onClick={() => setEditor({ open: true, macro })} />
                  </Tooltip>
                )}
                {capabilities.canDelete && (
                  <Popconfirm
                    title="Xoá macro này?"
                    description="Agent sẽ không dùng được macro này nữa."
                    okText="Xoá"
                    cancelText="Huỷ"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => handleDelete(macro)}
                  >
                    <Button type="text" danger icon={<DeleteOutlined />} />
                  </Popconfirm>
                )}
              </div>
            ),
          },
        ]}
      />
    </div>
  );

  const tabs = [
    { key: "SHARED", label: "Dùng chung", children: tabContent },
    ...(canPersonal ? [{ key: "PERSONAL", label: "Cá nhân", children: tabContent }] : []),
  ];

  return (
    <CrmAntdProvider>
      <div className="p-6">
        {/* Chỉ để nút quay lại cuộc trò chuyện */}
        {(returnConversationId || returnUrl) && (
          <div className="mb-4">
            <Button
              type="default"
              icon={<ArrowLeftOutlined />}
              onClick={() => {
                if (returnUrl) {
                  router.push(returnUrl);
                } else if (returnConversationId) {
                  router.push(`/dashboard/inbox?conversationId=${encodeURIComponent(returnConversationId)}`);
                } else {
                  router.push("/dashboard/inbox");
                }
              }}
              className="border-white/15 bg-white/5 text-slate-200 hover:!border-sky-500/50 hover:!text-sky-400 hover:!bg-white/10"
            >
              Quay lại cuộc trò chuyện
            </Button>
          </div>
        )}

        <h2 className="mb-1 text-lg font-bold text-white">Macros</h2>
        <p className="mb-4 max-w-2xl text-sm text-slate-400">
          Câu trả lời soạn sẵn cho các tình huống lặp lại. Agent gõ <kbd className="rounded bg-white/10 px-1">/</kbd>{" "}
          trong ô soạn tin để chèn macro.
          {!canManageShared && " Bạn chỉ có quyền xem macro dùng chung."}
        </p>
        <Tabs
          activeKey={activeTab}
          onChange={(key) => {
            setActiveTab(key as MacroVisibility);
            setInboxFilter(ALL_INBOXES);
          }}
          items={tabs}
          destroyOnHidden
        />
        <MacroEditorModal
          open={editor.open}
          visibility={editor.macro?.visibility ?? activeTab}
          macro={editor.macro}
          teamInboxes={teamInboxes}
          onClose={() => setEditor({ open: false, macro: null })}
          onSaved={handleSaved}
        />
      </div>
    </CrmAntdProvider>
  );
}
