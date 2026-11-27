"use client";

import { useEffect, useState } from "react";
import { Alert, Button, Empty, Popconfirm, Select, Switch, Table, Tag, Tooltip } from "antd";
import { DeleteOutlined, EditOutlined, PlusOutlined, RobotOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { ApiError } from "@/services/api";
import {
  ticketService,
  toTicketTypePayload,
  type FinTicketDefaultResponse,
  type TicketType,
} from "@/services/ticket.service";
import { TICKET_FIELD_TYPE_LABELS } from "@/features/dashboard/tickets/utils/ticket-labels";
import { TicketTypeModal } from "./ticket-type-modal";

function showError(err: unknown, fallback: string) {
  if (err instanceof ApiError && err.status === 403) return;
  toast.error(err instanceof ApiError && err.message ? err.message : fallback);
}

function sortTypes(list: TicketType[]): TicketType[] {
  return [...list].sort((a, b) => a.name.localeCompare(b.name, "en", { sensitivity: "base" }));
}

function hasRequiredField(type: TicketType): boolean {
  return type.fields.some((field) => field.required);
}

const EMPTY_FIN_DEFAULT: FinTicketDefaultResponse = {
  typeId: null,
  typeName: null,
  eligible: false,
  warning: null,
};

export function TicketsSettings() {
  const tenantId = useActiveWorkspace();
  const [types, setTypes] = useState<TicketType[]>([]);
  const [finDefault, setFinDefault] = useState<FinTicketDefaultResponse>(EMPTY_FIN_DEFAULT);
  const [savingFinDefault, setSavingFinDefault] = useState(false);
  const [loading, setLoading] = useState(true);
  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [editor, setEditor] = useState<{ open: boolean; type: TicketType | null }>({ open: false, type: null });

  const refreshFinDefault = async () => {
    try {
      const next = await ticketService.getFinDefault();
      setFinDefault(next);
    } catch (err) {
      console.error("Failed to refresh Fin default ticket type", err);
    }
  };

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    Promise.all([
      ticketService.listTypes(),
      ticketService.getFinDefault().catch(() => EMPTY_FIN_DEFAULT),
    ])
      .then(([list, finDef]) => {
        if (!cancelled) {
          setTypes(sortTypes(list));
          setFinDefault(finDef);
        }
      })
      .catch((err) => {
        console.error("Failed to load ticket types", err);
        if (!cancelled) toast.error("Failed to load ticket types");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  const handleSaved = (saved: TicketType) => {
    setTypes((prev) => sortTypes([...prev.filter((t) => t.id !== saved.id), saved]));
    setEditor({ open: false, type: null });
    if (finDefault.typeId === saved.id) {
      void refreshFinDefault();
    }
  };

  const handleChangeFinDefault = async (nextTypeId: string) => {
    try {
      setSavingFinDefault(true);
      const saved = await ticketService.setFinDefault({
        typeId: nextTypeId === "__OFF__" ? null : nextTypeId,
      });
      setFinDefault(saved);
      toast.success(
        saved.typeId
          ? `Set “${saved.typeName}” as default ticket type for Fin AI`
          : "Disabled automatic ticket creation for Fin AI",
      );
    } catch (err) {
      showError(err, "Failed to save default ticket type for Fin AI");
    } finally {
      setSavingFinDefault(false);
    }
  };

  const handleBootstrapFinDefault = async () => {
    try {
      setSavingFinDefault(true);
      const saved = await ticketService.setFinDefault({ createDefault: true });
      const list = await ticketService.listTypes();
      setTypes(sortTypes(list));
      setFinDefault(saved);
      toast.success(`Created and set “${saved.typeName}” as default for Fin AI`);
    } catch (err) {
      showError(err, "Failed to create default ticket type for Fin AI");
    } finally {
      setSavingFinDefault(false);
    }
  };

  const handleToggle = async (type: TicketType, active: boolean) => {
    try {
      setTogglingId(type.id);
      const saved = await ticketService.updateType(type.id, toTicketTypePayload(type, { active }));
      setTypes((prev) => prev.map((t) => (t.id === saved.id ? saved : t)));
      if (finDefault.typeId === saved.id) {
        void refreshFinDefault();
      }
    } catch (err) {
      showError(err, "Failed to update ticket type");
    } finally {
      setTogglingId(null);
    }
  };

  const handleDelete = async (type: TicketType) => {
    try {
      await ticketService.deleteType(type.id);
      setTypes((prev) => prev.filter((t) => t.id !== type.id));
      if (finDefault.typeId === type.id) {
        setFinDefault(EMPTY_FIN_DEFAULT);
      }
      toast.success("Ticket type deleted");
    } catch (err) {
      showError(err, "Failed to delete ticket type");
    }
  };

  const eligibleTypes = types.filter((t) => t.active && !hasRequiredField(t));

  const renderFields = (type: TicketType) => {
    if (type.fields.length === 0) {
      return <span className="text-xs text-slate-500">None</span>;
    }
    return (
      <div className="flex flex-wrap gap-1">
        {type.fields.map((field) => (
          <Tooltip key={field.key} title={TICKET_FIELD_TYPE_LABELS[field.type]}>
            <Tag className="m-0">
              {field.label}
              {field.required && <span className="text-red-400"> *</span>}
            </Tag>
          </Tooltip>
        ))}
      </div>
    );
  };

  return (
    <CrmAntdProvider>
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        {/* Top Header Bar */}
        <div className="flex h-[68px] shrink-0 items-center justify-between gap-4 border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="min-w-0">
            <h1 className="text-lg font-bold tracking-tight text-white">Tickets</h1>
            <p className="hidden truncate text-xs text-slate-400 sm:block">
              Configure ticket types and custom fields. Agents convert conversations into tickets to track multi-step requests.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setEditor({ open: true, type: null })}
            className="flex shrink-0 items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 cursor-pointer"
          >
            <PlusOutlined className="text-xs" />
            <span>New ticket type</span>
          </button>
        </div>

        {/* Main Content */}
        <div className="flex-1 overflow-y-auto px-8 py-6">
          <div className="mb-5 rounded-xl border border-white/[0.08] bg-[#11151E] p-4">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <RobotOutlined className="text-slate-300" />
                  <span className="text-sm font-semibold text-white">Default ticket type for Fin AI</span>
                  {finDefault.typeId ? (
                    finDefault.eligible ? (
                      <Tag color="green" className="m-0">
                        Enabled
                      </Tag>
                    ) : (
                      <Tag color="warning" className="m-0">
                        Needs attention
                      </Tag>
                    )
                  ) : (
                    <Tag className="m-0">Off</Tag>
                  )}
                </div>
                <p className="mt-1 text-xs text-slate-400">
                  Used when a customer confirms creating a support ticket via Fin AI. Only active types without required fields are eligible; when off, Fin hands off to an agent.
                </p>
              </div>
              <div className="flex shrink-0 flex-wrap items-center gap-2">
                {eligibleTypes.length === 0 && (
                  <button
                    type="button"
                    disabled={savingFinDefault}
                    onClick={handleBootstrapFinDefault}
                    className="rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white disabled:opacity-50 cursor-pointer"
                  >
                    Create &amp; set default
                  </button>
                )}
                <Select
                  size="middle"
                  className="min-w-[240px]"
                  loading={loading || savingFinDefault}
                  value={finDefault.typeId ?? "__OFF__"}
                  onChange={handleChangeFinDefault}
                  options={[
                    { value: "__OFF__", label: "Off (Fin hands off to agent)" },
                    ...types.map((type) => {
                      const disabled = !type.active || hasRequiredField(type);
                      const suffix = !type.active
                        ? " (inactive)"
                        : hasRequiredField(type)
                          ? " (has required fields)"
                          : "";
                      return {
                        value: type.id,
                        label: `${type.name}${suffix}`,
                        disabled,
                      };
                    }),
                  ]}
                />
              </div>
            </div>
            {finDefault.warning && (
              <Alert
                type="warning"
                showIcon
                className="mt-3"
                title={finDefault.warning}
              />
            )}
          </div>

          <Table<TicketType>
            rowKey="id"
            loading={loading}
            dataSource={types}
            pagination={false}
            scroll={{ x: 760 }}
            locale={{
              emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No ticket types yet" />,
            }}
            columns={[
              {
                title: "Ticket type",
                key: "name",
                render: (_, type) => (
                  <div className="flex items-start gap-2">
                    <span className="text-base leading-6" aria-hidden>
                      {type.icon || "🎟️"}
                    </span>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2 font-medium text-slate-100">
                        <span>{type.name}</span>
                        {finDefault.typeId === type.id && (
                          <Tag color={finDefault.eligible ? "blue" : "warning"} className="m-0 text-[11px]">
                            Fin AI default
                          </Tag>
                        )}
                      </div>
                      {type.description && <div className="text-xs text-slate-400">{type.description}</div>}
                    </div>
                  </div>
                ),
              },
              { title: "Custom fields", key: "fields", width: 300, render: (_, type) => renderFields(type) },
              {
                title: "Active",
                key: "active",
                width: 70,
                render: (_, type) => (
                  <Switch
                    size="small"
                    checked={type.active}
                    loading={togglingId === type.id}
                    onChange={(checked) => handleToggle(type, checked)}
                    aria-label={`Enable ticket type ${type.name}`}
                  />
                ),
              },
              {
                title: "",
                key: "actions",
                width: 96,
                render: (_, type) => (
                  <div className="flex justify-end gap-1">
                    <Tooltip title="Edit">
                      <Button
                        type="text"
                        icon={<EditOutlined />}
                        onClick={() => setEditor({ open: true, type })}
                        aria-label="Edit ticket type"
                      />
                    </Tooltip>
                    <Popconfirm
                      title="Delete this ticket type?"
                      description="Types with existing tickets cannot be deleted. Disable it instead."
                      okText="Delete"
                      cancelText="Cancel"
                      okButtonProps={{ danger: true }}
                      onConfirm={() => handleDelete(type)}
                    >
                      <Button type="text" danger icon={<DeleteOutlined />} aria-label="Delete ticket type" />
                    </Popconfirm>
                  </div>
                ),
              },
            ]}
          />
        </div>

        <TicketTypeModal
          open={editor.open}
          ticketType={editor.type}
          onClose={() => setEditor({ open: false, type: null })}
          onSaved={handleSaved}
        />
      </div>
    </CrmAntdProvider>
  );
}
