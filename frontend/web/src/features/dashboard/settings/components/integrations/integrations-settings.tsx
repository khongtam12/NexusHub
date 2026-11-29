"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Button, Empty, Input, Popconfirm, Segmented, Switch, Table, Tabs, Tag, Tooltip } from "antd";
import {
  DeleteOutlined,
  EditOutlined,
  PlayCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  WarningOutlined,
  ApiOutlined,
} from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { ApiError } from "@/services/api";
import {
  integrationService,
  type DiscoverySummaryResponse,
  type SkippedToolNotice,
  type TenantIntegration,
  type TenantTool,
} from "@/services/integration.service";
import { IntegrationModal } from "./integration-modal";
import { ToolTesterModal } from "./tool-tester-modal";

function showError(err: unknown, fallback: string) {
  if (err instanceof ApiError && err.status === 403) return;
  toast.error(err instanceof ApiError && err.message ? err.message : fallback);
}

const CHANNEL_LABELS: Record<string, string> = {
  WEB_WIDGET: "Web Widget",
  FB_MESSENGER: "Facebook",
  TELEGRAM: "Telegram",
  ZALO_BOT: "Zalo Bot",
  EMAIL: "Email",
};

export function IntegrationsSettings() {
  const tenantId = useActiveWorkspace();
  const [integrations, setIntegrations] = useState<TenantIntegration[]>([]);
  const [tools, setTools] = useState<TenantTool[]>([]);
  const [toolTotal, setToolTotal] = useState(0);
  const [serverScopedCounts, setServerScopedCounts] = useState({ total: 0, enabled: 0 });
  const [loading, setLoading] = useState(true);
  const [toolsLoading, setToolsLoading] = useState(false);
  const [activeTab, setActiveTab] = useState("connections");
  const [busyId, setBusyId] = useState<string | null>(null);
  const [modalState, setModalState] = useState<{ open: boolean; editing: TenantIntegration | null }>({
    open: false,
    editing: null,
  });
  const [testingTool, setTestingTool] = useState<TenantTool | null>(null);
  const [skippedNotices, setSkippedNotices] = useState<SkippedToolNotice[]>([]);
  const [selectedServerId, setSelectedServerId] = useState<string>("ALL");
  const [toolSearch, setToolSearch] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [toolStatusFilter, setToolStatusFilter] = useState<"ALL" | "ENABLED" | "DISABLED">("ALL");
  const [toolPage, setToolPage] = useState(1);
  const [toolPageSize, setToolPageSize] = useState(10);

  const loadIntegrations = useCallback(async () => {
    try {
      setLoading(true);
      const intList = await integrationService.listIntegrations();
      setIntegrations(intList);
    } catch (err) {
      showError(err, "Failed to load integrations");
    } finally {
      setLoading(false);
    }
  }, []);

  const loadTools = useCallback(
    async (opts?: { page?: number; pageSize?: number; serverId?: string }) => {
      try {
        setToolsLoading(true);
        const targetServer = opts?.serverId ?? selectedServerId;
        const targetPage = opts?.page ?? toolPage;
        const targetPageSize = opts?.pageSize ?? toolPageSize;
        const res = await integrationService.listTools({
          integration_id: targetServer !== "ALL" ? targetServer : undefined,
          enabled:
            toolStatusFilter === "ENABLED" ? true : toolStatusFilter === "DISABLED" ? false : undefined,
          search: debouncedSearch || undefined,
          page: targetPage,
          page_size: targetPageSize,
        });
        setTools(res.items);
        setToolTotal(res.total);
        setServerScopedCounts({ total: res.total_all, enabled: res.active_count });
      } catch (err) {
        showError(err, "Failed to load tools");
      } finally {
        setToolsLoading(false);
      }
    },
    [selectedServerId, toolStatusFilter, debouncedSearch, toolPage, toolPageSize],
  );

  useEffect(() => {
    if (!tenantId) return;
    loadIntegrations();
  }, [tenantId, loadIntegrations]);

  useEffect(() => {
    const timer = setTimeout(() => {
      setDebouncedSearch(toolSearch.trim());
    }, 250);
    return () => clearTimeout(timer);
  }, [toolSearch]);

  useEffect(() => {
    if (!tenantId) return;
    loadTools();
  }, [tenantId, loadTools]);

  const integrationById = useMemo(
    () => new Map(integrations.map((item) => [item.id, item])),
    [integrations],
  );

  const totalToolCount = useMemo(
    () => integrations.reduce((sum, item) => sum + (item.discovered_tool_count ?? 0), 0),
    [integrations],
  );

  const activeToolCount = useMemo(
    () => integrations.reduce((sum, item) => sum + (item.active_tool_count ?? 0), 0),
    [integrations],
  );

  useEffect(() => {
    if (selectedServerId !== "ALL" && integrations.length > 0 && !integrationById.has(selectedServerId)) {
      setSelectedServerId("ALL");
    }
  }, [selectedServerId, integrations.length, integrationById]);

  useEffect(() => {
    setToolPage(1);
  }, [selectedServerId, debouncedSearch, toolStatusFilter]);

  const handleSaved = (summary: DiscoverySummaryResponse | null, updated?: TenantIntegration) => {
    setModalState({ open: false, editing: null });
    if (summary) {
      setIntegrations((prev) => [summary.integration, ...prev.filter((i) => i.id !== summary.integration.id)]);
      setSkippedNotices(summary.skipped ?? []);
      setSelectedServerId(summary.integration.id);
      setToolPage(1);
      setActiveTab("tools");
      loadTools({ page: 1, serverId: summary.integration.id });
    } else if (updated) {
      setIntegrations((prev) =>
        prev.map((i) =>
          i.id === updated.id
            ? { ...updated, active_tool_count: i.active_tool_count }
            : i,
        ),
      );
    }
  };

  const handleToggleIntegration = async (item: TenantIntegration, enabled: boolean) => {
    try {
      setBusyId(item.id);
      const saved = await integrationService.toggleIntegration(item.id, enabled);
      setIntegrations((prev) =>
        prev.map((i) => (i.id === saved.id ? { ...saved, active_tool_count: i.active_tool_count } : i)),
      );
      toast.success(enabled ? "Integration enabled" : "Integration paused");
    } catch (err) {
      showError(err, "Failed to update integration status");
    } finally {
      setBusyId(null);
    }
  };

  const handleSyncIntegration = async (item: TenantIntegration) => {
    try {
      setBusyId(item.id);
      const summary = await integrationService.syncIntegration(item.id);
      setIntegrations((prev) => prev.map((i) => (i.id === summary.integration.id ? summary.integration : i)));
      setSkippedNotices(summary.skipped ?? []);
      toast.success(`Synced ${summary.tools.length} read-only tool(s)`);
      await loadTools({ page: 1 });
    } catch (err) {
      showError(err, "Failed to sync tools from integration");
    } finally {
      setBusyId(null);
    }
  };

  const handleTestIntegration = async (item: TenantIntegration) => {
    try {
      setBusyId(item.id);
      const res = await integrationService.testIntegration(item.id);
      setIntegrations((prev) =>
        prev.map((i) =>
          i.id === res.integration.id
            ? { ...res.integration, active_tool_count: i.active_tool_count }
            : i,
        ),
      );
      toast.success(`Connection healthy (${res.elapsed_ms} ms, ${res.discovered_count} tools)`);
    } catch (err) {
      showError(err, "Connection test failed");
      loadIntegrations();
    } finally {
      setBusyId(null);
    }
  };

  const handleDeleteIntegration = async (item: TenantIntegration) => {
    try {
      setBusyId(item.id);
      await integrationService.deleteIntegration(item.id);
      const nextServer = selectedServerId === item.id ? "ALL" : selectedServerId;
      setIntegrations((prev) => prev.filter((i) => i.id !== item.id));
      if (selectedServerId === item.id) {
        setSelectedServerId("ALL");
      }
      toast.success("Integration removed");
      await loadTools({ page: 1, serverId: nextServer });
    } catch (err) {
      showError(err, "Failed to delete integration");
    } finally {
      setBusyId(null);
    }
  };

  const handleToggleTool = async (tool: TenantTool, enabled: boolean) => {
    try {
      setBusyId(tool.id);
      await integrationService.toggleTool(tool.id, enabled);
      toast.success(enabled ? `Enabled ${tool.code} for Fin AI` : `Disabled ${tool.code}`);
      await Promise.all([loadIntegrations(), loadTools()]);
    } catch (err) {
      showError(err, "Failed to toggle tool");
    } finally {
      setBusyId(null);
    }
  };

  const connectionColumns = [
    {
      title: "Connection",
      key: "name",
      render: (_: unknown, item: TenantIntegration) => (
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className="font-medium text-slate-100">{item.name}</span>
            <Tag color={item.kind === "MCP" ? "purple" : "cyan"}>{item.kind === "MCP" ? "MCP" : "OpenAPI"}</Tag>
          </div>
          <div className="mt-0.5 truncate font-mono text-[11px] text-slate-400">
            {item.kind === "MCP" ? item.mcp_endpoint : item.spec_url || item.base_url}
          </div>
        </div>
      ),
    },
    {
      title: "Auth",
      key: "auth",
      width: 150,
      render: (_: unknown, item: TenantIntegration) => (
        <div className="text-xs text-slate-300">
          {item.auth_type === "NONE" ? (
            <span className="text-slate-500">None</span>
          ) : (
            <div>
              <span>{item.auth_type === "BEARER" ? "Bearer" : item.auth_header_name}</span>
              {item.secret_hint && <span className="ml-1.5 font-mono text-slate-400">{item.secret_hint}</span>}
            </div>
          )}
        </div>
      ),
    },
    {
      title: "Health",
      key: "health",
      width: 130,
      render: (_: unknown, item: TenantIntegration) => {
        const color =
          item.health_status === "HEALTHY"
            ? "green"
            : item.health_status === "UNHEALTHY"
              ? "red"
              : "default";
        return (
          <Tooltip title={item.last_error_code ? `Last error: ${item.last_error_code}` : undefined}>
            <Tag color={color}>{item.health_status}</Tag>
          </Tooltip>
        );
      },
    },
    {
      title: "Tools",
      key: "tools",
      width: 130,
      render: (_: unknown, item: TenantIntegration) => {
        const enabledForInt = item.active_tool_count ?? 0;
        const totalForInt = item.discovered_tool_count ?? 0;
        return (
          <button
            type="button"
            onClick={() => {
              setSelectedServerId(item.id);
              setActiveTab("tools");
            }}
            className="cursor-pointer text-left text-xs text-indigo-300 transition hover:text-indigo-200 hover:underline"
          >
            {enabledForInt} / {totalForInt} active
          </button>
        );
      },
    },
    {
      title: "Active",
      key: "enabled",
      width: 80,
      render: (_: unknown, item: TenantIntegration) => (
        <Switch
          size="small"
          checked={item.enabled}
          loading={busyId === item.id}
          onChange={(checked) => handleToggleIntegration(item, checked)}
        />
      ),
    },
    {
      title: "",
      key: "actions",
      width: 170,
      align: "right" as const,
      render: (_: unknown, item: TenantIntegration) => (
        <div className="flex items-center justify-end gap-1">
          <Tooltip title="Sync tools">
            <Button
              size="small"
              type="text"
              icon={<ReloadOutlined />}
              loading={busyId === item.id}
              onClick={() => handleSyncIntegration(item)}
            />
          </Tooltip>
          <Tooltip title="Test connection">
            <Button
              size="small"
              type="text"
              icon={<ApiOutlined />}
              loading={busyId === item.id}
              onClick={() => handleTestIntegration(item)}
            />
          </Tooltip>
          <Tooltip title="Edit">
            <Button
              size="small"
              type="text"
              icon={<EditOutlined />}
              onClick={() => setModalState({ open: true, editing: item })}
            />
          </Tooltip>
          <Popconfirm
            title="Remove integration?"
            description="All discovered tools from this connection will also be deleted."
            okText="Remove"
            okButtonProps={{ danger: true }}
            onConfirm={() => handleDeleteIntegration(item)}
          >
            <Button size="small" type="text" danger icon={<DeleteOutlined />} />
          </Popconfirm>
        </div>
      ),
    },
  ];

  const toolColumns = [
    {
      title: "Tool",
      key: "tool",
      render: (_: unknown, tool: TenantTool) => {
        const parent = integrationById.get(tool.integration_id);
        const paramNames = Object.keys(tool.router_param_schema?.properties ?? {});
        return (
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <code className="rounded bg-slate-800/90 px-1.5 py-0.5 text-xs font-semibold text-indigo-300">
                {tool.code}
              </code>
              <Tag color={tool.source_kind === "MCP" ? "purple" : "cyan"}>{tool.source_kind}</Tag>
              {tool.read_only_verified === false && (
                <Tooltip title="MCP server did not declare annotations.readOnlyHint=true. Review this tool to ensure it is safe before enabling for Fin AI.">
                  <Tag icon={<WarningOutlined />} color="gold" className="!m-0">
                    Unverified
                  </Tag>
                </Tooltip>
              )}
              {parent && <span className="text-[11px] text-slate-500">{parent.name}</span>}
            </div>
            <p className="mt-1 text-xs text-slate-300">{tool.description}</p>
            <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px] text-slate-500">
              <span>Params: {paramNames.length > 0 ? paramNames.join(", ") : "none"}</span>
              {tool.identity_param_name && (
                <span className="text-indigo-400">• {tool.identity_param_name} injected server-side</span>
              )}
            </div>
          </div>
        );
      },
    },
    {
      title: "Access scope",
      key: "scope",
      width: 200,
      render: (_: unknown, tool: TenantTool) =>
        tool.identity_policy === "VERIFIED_CUSTOMER" ? (
          <Tooltip title="Requires verified Web Widget customer session (JWT assertion). Hidden from unauthenticated guests.">
            <Tag icon={<SafetyCertificateOutlined />} color="geekblue">
              Verified Customer
            </Tag>
          </Tooltip>
        ) : (
          <Tag color="default">Public Read</Tag>
        ),
    },
    {
      title: "Channels",
      key: "channels",
      width: 190,
      render: (_: unknown, tool: TenantTool) => (
        <div className="flex flex-wrap gap-1">
          {tool.allowed_channels.map((ch) => (
            <Tag key={ch} className="!m-0 text-[11px]">
              {CHANNEL_LABELS[ch] ?? ch}
            </Tag>
          ))}
        </div>
      ),
    },
    {
      title: "Fin AI",
      key: "enabled",
      width: 90,
      render: (_: unknown, tool: TenantTool) => {
        const parent = integrationById.get(tool.integration_id);
        const parentPaused = parent ? !parent.enabled : false;
        const needsVerifyConfirm = tool.read_only_verified === false && !tool.enabled && !parentPaused;
        const switchNode = (
          <Switch
            size="small"
            checked={tool.enabled}
            disabled={parentPaused}
            loading={busyId === tool.id}
            onChange={(checked) => {
              if (!needsVerifyConfirm) {
                handleToggleTool(tool, checked);
              }
            }}
          />
        );
        if (needsVerifyConfirm) {
          return (
            <Popconfirm
              title="Enable unverified MCP tool?"
              description="This MCP server did not declare readOnlyHint=true. Only enable if you trust Fin AI to call it automatically."
              okText="Enable"
              cancelText="Cancel"
              onConfirm={() => handleToggleTool(tool, true)}
            >
              {switchNode}
            </Popconfirm>
          );
        }
        return (
          <Tooltip title={parentPaused ? "Parent integration is paused" : "Expose this tool to Fin AI"}>
            {switchNode}
          </Tooltip>
        );
      },
    },
    {
      title: "",
      key: "actions",
      width: 95,
      align: "right" as const,
      render: (_: unknown, tool: TenantTool) => (
        <Button
          size="small"
          icon={<PlayCircleOutlined />}
          onClick={() => setTestingTool(tool)}
        >
          Test
        </Button>
      ),
    },
  ];

  return (
    <CrmAntdProvider>
      <div className="flex h-full flex-col bg-[#090a0d] text-white">
        {/* Top bar — unified 68px Settings header */}
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1e202c]/80 px-8">
          <div>
            <h1 className="text-[18px] font-semibold tracking-tight text-white">API &amp; MCP Tools</h1>
            <p className="text-xs text-slate-400">
              Auto-discover read-only tools from OpenAPI 3.x specs or MCP servers and enable them for Fin AI.
            </p>
          </div>
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => setModalState({ open: true, editing: null })}
            className="!h-9 !rounded-lg !border-0 !bg-indigo-600 !px-4 !text-[13px] !font-medium hover:!bg-indigo-500"
          >
            Connect integration
          </Button>
        </div>

        <div className="flex-1 overflow-y-auto px-8 py-6">
          <div className="mx-auto max-w-6xl space-y-5">
            {skippedNotices.length > 0 && (
              <Alert
                type="info"
                showIcon
                closable
                onClose={() => setSkippedNotices([])}
                message={`${skippedNotices.length} non-read-only operation(s) skipped during discovery`}
                description={
                  <ul className="mt-1 list-disc pl-4 text-xs text-slate-300">
                    {skippedNotices.slice(0, 6).map((item, idx) => (
                      <li key={`${item.name}-${idx}`}>
                        <strong>{item.name}</strong>: {item.reason}
                      </li>
                    ))}
                  </ul>
                }
              />
            )}

            <Tabs
              activeKey={activeTab}
              onChange={setActiveTab}
              items={[
                {
                  key: "connections",
                  label: `Connections (${integrations.length})`,
                  children: (
                    <div className="rounded-xl border border-[#1e202c] bg-[#0e1017]">
                      <Table
                        rowKey="id"
                        loading={loading}
                        dataSource={integrations}
                        columns={connectionColumns}
                        pagination={false}
                        locale={{
                          emptyText: (
                            <Empty
                              image={Empty.PRESENTED_IMAGE_SIMPLE}
                              description="No OpenAPI or MCP connections yet. Connect a spec or MCP server to auto-discover tools."
                            />
                          ),
                        }}
                      />
                    </div>
                  ),
                },
                {
                  key: "tools",
                  label: `Discovered AI Tools (${activeToolCount}/${totalToolCount} active)`,
                  children: (
                    <div className="space-y-4">
                      {/* Server selector bar */}
                      <div className="flex flex-wrap items-center gap-2">
                        <button
                          type="button"
                          onClick={() => setSelectedServerId("ALL")}
                          className={`inline-flex cursor-pointer items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-medium transition ${
                            selectedServerId === "ALL"
                              ? "border-indigo-500/70 bg-indigo-500/15 text-indigo-200"
                              : "border-[#1e202c] bg-[#0e1017] text-slate-300 hover:border-slate-700 hover:text-white"
                          }`}
                        >
                          <span>All servers</span>
                          <span className="rounded bg-slate-800/90 px-1.5 py-0.5 text-[11px] text-slate-300">
                            {activeToolCount}/{totalToolCount}
                          </span>
                        </button>
                        {integrations.map((srv) => {
                          const isSelected = selectedServerId === srv.id;
                          return (
                            <button
                              key={srv.id}
                              type="button"
                              onClick={() => setSelectedServerId(srv.id)}
                              className={`inline-flex cursor-pointer items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-medium transition ${
                                isSelected
                                  ? "border-indigo-500/70 bg-indigo-500/15 text-indigo-200"
                                  : "border-[#1e202c] bg-[#0e1017] text-slate-300 hover:border-slate-700 hover:text-white"
                              }`}
                            >
                              <span
                                className={`h-1.5 w-1.5 rounded-full ${
                                  !srv.enabled
                                    ? "bg-slate-500"
                                    : srv.health_status === "UNHEALTHY"
                                      ? "bg-rose-400"
                                      : "bg-emerald-400"
                                }`}
                              />
                              <span>{srv.name}</span>
                              <Tag
                                color={srv.kind === "MCP" ? "purple" : "cyan"}
                                className="!m-0 !px-1.5 !text-[10px] !leading-4"
                              >
                                {srv.kind === "MCP" ? "MCP" : "OpenAPI"}
                              </Tag>
                              <span className="rounded bg-slate-800/90 px-1.5 py-0.5 text-[11px] text-slate-300">
                                {srv.active_tool_count ?? 0}/{srv.discovered_tool_count}
                              </span>
                            </button>
                          );
                        })}
                      </div>

                      {/* Search & status filter bar */}
                      <div className="flex flex-wrap items-center justify-between gap-3">
                        <Input
                          allowClear
                          value={toolSearch}
                          onChange={(e) => setToolSearch(e.target.value)}
                          prefix={<SearchOutlined className="text-slate-500" />}
                          placeholder="Search by tool code, name, or description..."
                          className="!max-w-md"
                        />
                        <Segmented
                          size="small"
                          value={toolStatusFilter}
                          onChange={(val) => setToolStatusFilter(val as "ALL" | "ENABLED" | "DISABLED")}
                          options={[
                            { label: `All (${serverScopedCounts.total})`, value: "ALL" },
                            { label: `Active (${serverScopedCounts.enabled})`, value: "ENABLED" },
                            {
                              label: `Inactive (${Math.max(0, serverScopedCounts.total - serverScopedCounts.enabled)})`,
                              value: "DISABLED",
                            },
                          ]}
                        />
                      </div>

                      <div className="rounded-xl border border-[#1e202c] bg-[#0e1017]">
                        <Table
                          rowKey="id"
                          loading={loading || toolsLoading}
                          dataSource={tools}
                          columns={toolColumns}
                          rowClassName={(record) => (record.enabled ? "bg-indigo-500/[0.04]" : "")}
                          pagination={{
                            current: toolPage,
                            pageSize: toolPageSize,
                            total: toolTotal,
                            showSizeChanger: true,
                            pageSizeOptions: ["10", "20", "50", "100"],
                            showTotal: (total, range) => `${range[0]}-${range[1]} of ${total} tools`,
                            onChange: (page, size) => {
                              if (size !== toolPageSize) {
                                setToolPageSize(size);
                                setToolPage(1);
                              } else {
                                setToolPage(page);
                              }
                            },
                            className: "!px-4 !py-2",
                          }}
                          locale={{
                            emptyText: (
                              <Empty
                                image={Empty.PRESENTED_IMAGE_SIMPLE}
                                description={
                                  totalToolCount === 0
                                    ? "No tools discovered yet. Add an OpenAPI or MCP integration first."
                                    : "No tools match the current server or search filter."
                                }
                              />
                            ),
                          }}
                        />
                      </div>
                    </div>
                  ),
                },
              ]}
            />
          </div>
        </div>

        <IntegrationModal
          open={modalState.open}
          editing={modalState.editing}
          onClose={() => setModalState({ open: false, editing: null })}
          onSaved={handleSaved}
        />

        <ToolTesterModal tool={testingTool} onClose={() => setTestingTool(null)} />
      </div>
    </CrmAntdProvider>
  );
}
