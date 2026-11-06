"use client";

import { useEffect, useState } from "react";
import { Button, Empty, Popconfirm, Switch, Table, Tag, Tooltip } from "antd";
import { DeleteOutlined, EditOutlined, PlusOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { ApiError } from "@/services/api";
import { ticketService, toTicketTypePayload, type TicketType } from "@/services/ticket.service";
import { TICKET_FIELD_TYPE_LABELS } from "@/features/dashboard/tickets/utils/ticket-labels";
import { TicketTypeModal } from "./ticket-type-modal";

function showError(err: unknown, fallback: string) {
  // 403 đã được api client hiện thông báo.
  if (err instanceof ApiError && err.status === 403) return;
  toast.error(err instanceof ApiError && err.message ? err.message : fallback);
}

function sortTypes(list: TicketType[]): TicketType[] {
  return [...list].sort((a, b) => a.name.localeCompare(b.name, "vi", { sensitivity: "base" }));
}

export function TicketsSettings() {
  const tenantId = useActiveWorkspace();
  const [types, setTypes] = useState<TicketType[]>([]);
  const [loading, setLoading] = useState(true);
  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [editor, setEditor] = useState<{ open: boolean; type: TicketType | null }>({ open: false, type: null });

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    ticketService
      .listTypes()
      .then((list) => {
        if (!cancelled) setTypes(sortTypes(list));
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
  };

  const handleToggle = async (type: TicketType, active: boolean) => {
    try {
      setTogglingId(type.id);
      const saved = await ticketService.updateType(type.id, toTicketTypePayload(type, { active }));
      setTypes((prev) => prev.map((t) => (t.id === saved.id ? saved : t)));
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
      toast.success("Đã xoá loại ticket");
    } catch (err) {
      showError(err, "Không xoá được loại ticket");
    }
  };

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
                    <div className="font-medium text-slate-100">{type.name}</div>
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
