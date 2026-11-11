"use client";

import { useEffect, useMemo, useState } from "react";
import { Alert, Button, Empty, Popconfirm, Switch, Table, Tag, Tooltip } from "antd";
import { DeleteOutlined, EditOutlined, PlusOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { ApiError } from "@/services/api";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { slaService, toSlaPayload, type SlaPolicy } from "@/services/sla.service";
import { formatMinutes } from "@/features/dashboard/slas/utils/sla-duration";
import { SlaPolicyModal } from "./sla-policy-modal";
import { ARCHIVED_INBOX_LABEL } from "../team-inbox-options";

function showError(err: unknown, fallback: string) {
  // 403 đã được api client hiện thông báo.
  if (err instanceof ApiError && err.status === 403) return;
  toast.error(err instanceof ApiError && err.message ? err.message : fallback);
}

/** Policy mặc định lên đầu, rồi theo tên (khớp thứ tự backend trả về). */
function sortPolicies(list: SlaPolicy[]): SlaPolicy[] {
  return [...list].sort(
    (a, b) => Number(b.defaultPolicy) - Number(a.defaultPolicy) || a.name.localeCompare(b.name, "vi", { sensitivity: "base" }),
  );
}

export function SlasSettings() {
  const tenantId = useActiveWorkspace();
  const [policies, setPolicies] = useState<SlaPolicy[]>([]);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [editor, setEditor] = useState<{ open: boolean; policy: SlaPolicy | null }>({ open: false, policy: null });

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    Promise.all([slaService.listPolicies(), conversationService.getInboxesByTenant(tenantId).catch(() => [])])
      .then(([policyList, inboxes]) => {
        if (cancelled) return;
        setPolicies(sortPolicies(policyList));
        setTeamInboxes(inboxes);
      })
      .catch((err) => {
        console.error("Failed to load SLA policies", err);
        if (!cancelled) toast.error("Không tải được danh sách SLA policy");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  const inboxNames = useMemo(() => new Map(teamInboxes.map((inbox) => [inbox.id, inbox.name])), [teamInboxes]);
  const hasActiveDefault = policies.some((p) => p.defaultPolicy && p.active);

  const handleSaved = (saved: SlaPolicy) => {
    setPolicies((prev) => {
      // Policy mới là mặc định thì policy mặc định cũ không còn là mặc định (backend đã đổi).
      const others = prev
        .filter((p) => p.id !== saved.id)
        .map((p) => (saved.defaultPolicy && p.defaultPolicy ? { ...p, defaultPolicy: false } : p));
      return sortPolicies([...others, saved]);
    });
    setEditor({ open: false, policy: null });
  };

  const handleToggle = async (policy: SlaPolicy, active: boolean) => {
    try {
      setTogglingId(policy.id);
      const saved = await slaService.updatePolicy(policy.id, toSlaPayload(policy, { active }));
      setPolicies((prev) => prev.map((p) => (p.id === saved.id ? saved : p)));
    } catch (err) {
      showError(err, "Không cập nhật được SLA policy");
    } finally {
      setTogglingId(null);
    }
  };

  const handleDelete = async (policy: SlaPolicy) => {
    try {
      await slaService.deletePolicy(policy.id);
      setPolicies((prev) => prev.filter((p) => p.id !== policy.id));
      toast.success("Đã xoá SLA policy");
    } catch (err) {
      showError(err, "Không xoá được SLA policy");
    }
  };

  const renderTargets = (policy: SlaPolicy) => {
    const items: Array<[string, number | null]> = [
      ["Phản hồi đầu", policy.firstResponseMinutes],
      ["Phản hồi tiếp", policy.nextResponseMinutes],
      ["Xử lý", policy.resolutionMinutes],
    ];
    return (
      <div className="space-y-0.5 text-xs">
        {items
          .filter(([, minutes]) => minutes)
          .map(([label, minutes]) => (
            <div key={label}>
              <span className="text-slate-500">{label}:</span>{" "}
              <span className="text-slate-200">{formatMinutes(minutes as number)}</span>
            </div>
          ))}
      </div>
    );
  };

  const renderScope = (policy: SlaPolicy) => {
    if (policy.defaultPolicy) {
      return <span className="text-xs text-slate-400">Team inbox không có policy riêng</span>;
    }
    return (
      <div className="flex flex-wrap gap-1">
        {policy.inboxIds.map((id) => (
          <Tag key={id} className="m-0">
            {inboxNames.get(id) ?? ARCHIVED_INBOX_LABEL}
          </Tag>
        ))}
      </div>
    );
  };

  return (
    <CrmAntdProvider>
      <div className="p-6">
        <h2 className="mb-1 text-lg font-bold text-white">SLAs</h2>
        <p className="mb-4 max-w-2xl text-sm text-slate-400">
          Cam kết thời gian phản hồi và xử lý hội thoại. SLA được gắn khi hội thoại lần đầu cần người xử lý, theo policy của
          team inbox, nếu không có thì theo policy mặc định.
        </p>

        {!loading && policies.length > 0 && !hasActiveDefault && (
          <Alert
            className="mb-4"
            type="warning"
            showIcon
            message="Chưa có policy mặc định đang bật: hội thoại ở team inbox không có policy riêng sẽ không có SLA."
          />
        )}

        <div className="mb-4 flex justify-end">
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditor({ open: true, policy: null })}>
            Tạo policy
          </Button>
        </div>

        <Table<SlaPolicy>
          rowKey="id"
          loading={loading}
          dataSource={policies}
          pagination={false}
          scroll={{ x: 760 }}
          locale={{
            emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có SLA policy nào" />,
          }}
          columns={[
            {
              title: "Policy",
              key: "name",
              render: (_, policy) => (
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-medium text-slate-100">{policy.name}</span>
                  {policy.defaultPolicy && <Tag color="blue" className="m-0">Mặc định</Tag>}
                  {policy.businessHoursOnly && (
                    <Tooltip title="Chỉ tính trong giờ làm việc của team inbox">
                      <Tag className="m-0">Giờ làm việc</Tag>
                    </Tooltip>
                  )}
                </div>
              ),
            },
            { title: "Áp dụng cho", key: "scope", width: 240, render: (_, policy) => renderScope(policy) },
            { title: "Mục tiêu", key: "targets", width: 200, render: (_, policy) => renderTargets(policy) },
            {
              title: "Bật",
              key: "active",
              width: 70,
              render: (_, policy) => (
                <Switch
                  size="small"
                  checked={policy.active}
                  loading={togglingId === policy.id}
                  onChange={(checked) => handleToggle(policy, checked)}
                  aria-label={`Bật policy ${policy.name}`}
                />
              ),
            },
            {
              title: "",
              key: "actions",
              width: 96,
              render: (_, policy) => (
                <div className="flex justify-end gap-1">
                  <Tooltip title="Sửa">
                    <Button type="text" icon={<EditOutlined />} onClick={() => setEditor({ open: true, policy })} aria-label="Sửa policy" />
                  </Tooltip>
                  <Popconfirm
                    title="Xoá SLA policy này?"
                    description="Hội thoại đã được gắn SLA vẫn giữ mục tiêu cũ."
                    okText="Xoá"
                    cancelText="Huỷ"
                    okButtonProps={{ danger: true }}
                    onConfirm={() => handleDelete(policy)}
                  >
                    <Button type="text" danger icon={<DeleteOutlined />} aria-label="Xoá policy" />
                  </Popconfirm>
                </div>
              ),
            },
          ]}
        />

        <SlaPolicyModal
          open={editor.open}
          policy={editor.policy}
          policies={policies}
          teamInboxes={teamInboxes}
          onClose={() => setEditor({ open: false, policy: null })}
          onSaved={handleSaved}
        />
      </div>
    </CrmAntdProvider>
  );
}
