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
  return [...list].sort((a, b) => a.name.localeCompare(b.name, "vi", { sensitivity: "base" }));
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
        if (!cancelled) toast.error("Không tải được danh sách loại ticket");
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
          ? `Đã chọn “${saved.typeName}” làm loại ticket mặc định cho Fin AI`
          : "Đã tắt tự động tạo ticket của Fin AI",
      );
    } catch (err) {
      showError(err, "Không lưu được loại ticket mặc định cho Fin AI");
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
      toast.success(`Đã tạo và chọn “${saved.typeName}” làm mặc định cho Fin AI`);
    } catch (err) {
      showError(err, "Không tạo được loại ticket mặc định cho Fin AI");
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
      showError(err, "Không cập nhật được loại ticket");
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
      toast.success("Đã xoá loại ticket");
    } catch (err) {
      showError(err, "Không xoá được loại ticket");
    }
  };

  const eligibleTypes = types.filter((t) => t.active && !hasRequiredField(t));

  const renderFields = (type: TicketType) => {
    if (type.fields.length === 0) {
      return <span className="text-xs text-slate-500">Không có</span>;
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
      <div className="p-6">
        <h2 className="mb-1 text-lg font-bold text-white">Tickets</h2>
        <p className="mb-4 max-w-2xl text-sm text-slate-400">
          Loại ticket và thông tin cần thu thập cho từng loại. Agent chuyển hội thoại thành ticket để theo dõi yêu cầu cần
          nhiều bước xử lý; email cũng có thể tự thành ticket (Settings › Email).
        </p>

        <div className="mb-5 rounded-xl border border-white/10 bg-[#141820] p-4">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <RobotOutlined className="text-slate-300" />
                <span className="text-sm font-semibold text-white">Loại ticket mặc định cho Fin AI</span>
                {finDefault.typeId ? (
                  finDefault.eligible ? (
                    <Tag color="green" className="m-0">
                      Đang bật
                    </Tag>
                  ) : (
                    <Tag color="warning" className="m-0">
                      Cần chú ý
                    </Tag>
                  )
                ) : (
                  <Tag className="m-0">Đang tắt</Tag>
                )}
              </div>
              <p className="mt-1 text-xs text-slate-400">
                Chọn loại ticket dùng khi khách xác nhận tạo yêu cầu hỗ trợ qua Fin AI. Chỉ hỗ trợ loại đang bật và không
                có trường bắt buộc; nếu tắt, Fin sẽ chuyển hội thoại cho nhân viên.
              </p>
            </div>
            <div className="flex shrink-0 flex-wrap items-center gap-2">
              {eligibleTypes.length === 0 && (
                <Button
                  size="small"
                  loading={savingFinDefault}
                  onClick={handleBootstrapFinDefault}
                >
                  Tạo &amp; chọn mặc định
                </Button>
              )}
              <Select
                size="middle"
                className="min-w-[240px]"
                loading={loading || savingFinDefault}
                value={finDefault.typeId ?? "__OFF__"}
                onChange={handleChangeFinDefault}
                options={[
                  { value: "__OFF__", label: "Tắt (Fin chuyển nhân viên)" },
                  ...types.map((type) => {
                    const disabled = !type.active || hasRequiredField(type);
                    const suffix = !type.active
                      ? " (đang tắt)"
                      : hasRequiredField(type)
                        ? " (có trường bắt buộc)"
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

        <div className="mb-4 flex justify-end">
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditor({ open: true, type: null })}>
            Tạo loại ticket
          </Button>
        </div>

        <Table<TicketType>
          rowKey="id"
          loading={loading}
          dataSource={types}
          pagination={false}
          scroll={{ x: 760 }}
          locale={{
            emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có loại ticket nào" />,
          }}
          columns={[
            {
              title: "Loại ticket",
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
                          Mặc định Fin AI
                        </Tag>
                      )}
                    </div>
                    {type.description && <div className="text-xs text-slate-400">{type.description}</div>}
                  </div>
                </div>
              ),
            },
            { title: "Trường tuỳ chỉnh", key: "fields", width: 300, render: (_, type) => renderFields(type) },
            {
              title: "Bật",
              key: "active",
              width: 70,
              render: (_, type) => (
                <Switch
                  size="small"
                  checked={type.active}
                  loading={togglingId === type.id}
                  onChange={(checked) => handleToggle(type, checked)}
                  aria-label={`Bật loại ticket ${type.name}`}
                />
              ),
            },
            {
              title: "",
              key: "actions",
              width: 96,
              render: (_, type) => (
                <div className="flex justify-end gap-1">
                  <Tooltip title="Sửa">
                    <Button
                      type="text"
                      icon={<EditOutlined />}
                      onClick={() => setEditor({ open: true, type })}
                      aria-label="Sửa loại ticket"
                    />
                  </Tooltip>
                  <Popconfirm
                    title="Xoá loại ticket này?"
                    description="Loại đã có ticket thì không xoá được, hãy tắt thay vì xoá."
                    okText="Xoá"
                    cancelText="Huỷ"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => handleDelete(type)}
                  >
                    <Button type="text" danger icon={<DeleteOutlined />} aria-label="Xoá loại ticket" />
                  </Popconfirm>
                </div>
              ),
            },
          ]}
        />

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
