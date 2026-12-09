"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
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
  const timezone = useWorkspaceTimezone();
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
  const [activeTab, setActiveTab] = useState<MacroVisibility>(() =>
    canManageShared ? "SHARED" : "PERSONAL",
  );
  const [search, setSearch] = useState("");
  const [inboxFilter, setInboxFilter] = useState<string>(ALL_INBOXES);
  const [editor, setEditor] = useState<{ open: boolean; macro: Macro | null }>({ open: false, macro: null });

  useEffect(() => {
    if (!canManageShared && canPersonal && activeTab === "SHARED") {
      setActiveTab("PERSONAL");
    } else if (canManageShared && !canPersonal && activeTab === "PERSONAL") {
      setActiveTab("SHARED");
    }
  }, [canManageShared, canPersonal, activeTab]);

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
        if (!cancelled) toast.error("Failed to load macros");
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
      toast.success("Macro deleted");
      invalidateComposerMacros();
      setMacros((prev) => prev.filter((m) => m.id !== macro.id));
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to delete macro");
      }
    }
  };

  const handleSaved = (saved: Macro) => {
    setMacros((prev) => {
      const exists = prev.some((m) => m.id === saved.id);
      const next = exists ? prev.map((m) => (m.id === saved.id ? saved : m)) : [...prev, saved];
      return next.sort((a, b) => a.name.localeCompare(b.name, "en", { sensitivity: "base" }));
    });
    invalidateComposerMacros();
    setEditor({ open: false, macro: null });
  };

  const renderScope = (macro: Macro) => {
    if (macro.inboxIds.length === 0) {
      return <span className="text-slate-400">All team inboxes</span>;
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
          ? "No matching macros"
          : activeTab === "SHARED"
            ? "No shared macros yet"
            : "No personal macros yet"
      }
    />
  );

  const tabContent = (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-2.5">
        <Input
          allowClear
          prefix={<SearchOutlined className="text-slate-500" />}
          placeholder="Search by name..."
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
              { value: ALL_INBOXES, label: "All team inboxes" },
              ...teamInboxes.map((inbox) => ({ value: inbox.id, label: inbox.name })),
            ]}
          />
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
                    <span className="rounded border border-violet-500/30 bg-violet-500/10 px-1.5 py-px text-[10px] font-medium text-violet-300">
                      +{macro.actions.length} {macro.actions.length === 1 ? "action" : "actions"}
                    </span>
                  )}
                </div>
                <div className="truncate text-xs text-slate-500">
                  {macro.body ? previewBody(macro.body, labels) : <em>Actions only</em>}
                </div>
              </div>
            ),
          },
          ...(activeTab === "SHARED"
            ? [{ title: "Scope", key: "scope", width: 220, render: (_: unknown, macro: Macro) => renderScope(macro) }]
            : []),
          {
            title: "Uses",
            dataIndex: "usageCount",
            key: "usageCount",
            width: 100,
            align: "right" as const,
          },
          {
            title: "Updated",
            dataIndex: "updatedAt",
            key: "updatedAt",
            width: 120,
            render: (value?: string) => (value ? formatWorkspaceTimestamp(value, timezone, "en-US", { year: "numeric", month: "numeric", day: "numeric" }) : "—"),
          },
          {
            title: "",
            key: "actions",
            width: 96,
            render: (_, macro) => (
              <div className="flex justify-end gap-1">
                {capabilities.canEdit && (
                  <Tooltip title="Edit">
                    <Button type="text" icon={<EditOutlined />} onClick={() => setEditor({ open: true, macro })} aria-label="Edit macro" />
                  </Tooltip>
                )}
                {capabilities.canDelete && (
                  <Popconfirm
                    title="Delete this macro?"
                    description="Agents will no longer be able to use this macro."
                    okText="Delete"
                    cancelText="Cancel"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => handleDelete(macro)}
                  >
                    <Button type="text" danger icon={<DeleteOutlined />} aria-label="Delete macro" />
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
    ...(canManageShared ? [{ key: "SHARED", label: "Shared", children: tabContent }] : []),
    ...(canPersonal ? [{ key: "PERSONAL", label: "Personal", children: tabContent }] : []),
  ];

  return (
    <CrmAntdProvider>
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        {/* Top Header Bar */}
        <div className="flex h-[68px] shrink-0 items-center justify-between gap-4 border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="min-w-0">
            <h1 className="text-lg font-bold tracking-tight text-white">Macros</h1>
            <p className="hidden truncate text-xs text-slate-400 sm:block">
              Reusable responses for common scenarios. Type <kbd className="rounded bg-white/10 px-1 font-mono text-[11px] text-slate-200">/</kbd> in the composer to insert a macro.
            </p>
          </div>

          <div className="flex shrink-0 items-center gap-2.5">
            {(returnConversationId || returnUrl) && (
              <button
                type="button"
                onClick={() => {
                  if (returnUrl) {
                    router.push(returnUrl);
                  } else if (returnConversationId) {
                    router.push(`/dashboard/inbox?conversationId=${encodeURIComponent(returnConversationId)}`);
                  } else {
                    router.push("/dashboard/inbox");
                  }
                }}
                className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white cursor-pointer"
              >
                <ArrowLeftOutlined className="text-[11px]" />
                <span>Back to conversation</span>
              </button>
            )}
            {capabilities.canCreate && (
              <button
                type="button"
                onClick={() => setEditor({ open: true, macro: null })}
                className="flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 cursor-pointer"
              >
                <PlusOutlined className="text-xs" />
                <span>New macro</span>
              </button>
            )}
          </div>
        </div>

        {/* Main Content */}
        <div className="flex-1 overflow-y-auto px-8 py-6">
          <Tabs
            activeKey={activeTab}
            onChange={(key) => {
              setActiveTab(key as MacroVisibility);
              setInboxFilter(ALL_INBOXES);
            }}
            items={tabs}
            destroyOnHidden
          />
        </div>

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
