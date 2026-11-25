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
    (a, b) => Number(b.defaultPolicy) - Number(a.defaultPolicy) || a.name.localeCompare(b.name, "en", { sensitivity: "base" }),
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
        if (!cancelled) toast.error("Failed to load SLA policies");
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
      showError(err, "Failed to update SLA policy");
    } finally {
      setTogglingId(null);
    }
  };

  const handleDelete = async (policy: SlaPolicy) => {
    try {
      await slaService.deletePolicy(policy.id);
      setPolicies((prev) => prev.filter((p) => p.id !== policy.id));
      toast.success("SLA policy deleted");
    } catch (err) {
      showError(err, "Failed to delete SLA policy");
    }
  };

  const renderTargets = (policy: SlaPolicy) => {
    const items: Array<[string, number | null]> = [
      ["First response", policy.firstResponseMinutes],
      ["Next response", policy.nextResponseMinutes],
      ["Resolution", policy.resolutionMinutes],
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
      return <span className="text-xs text-slate-400">Team inboxes without a dedicated policy</span>;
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
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        {/* Top Header Bar */}
        <div className="flex h-[68px] shrink-0 items-center justify-between gap-4 border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="min-w-0">
            <h1 className="text-lg font-bold tracking-tight text-white">SLAs</h1>
            <p className="hidden truncate text-xs text-slate-400 sm:block">
              Response and resolution time commitments applied by team inbox or workspace default policy.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setEditor({ open: true, policy: null })}
            className="flex shrink-0 items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 cursor-pointer"
          >
            <PlusOutlined className="text-xs" />
            <span>New policy</span>
          </button>
        </div>

        {/* Main Content */}
        <div className="flex-1 overflow-y-auto px-8 py-6">
          {!loading && policies.length > 0 && !hasActiveDefault && (
            <Alert
              className="mb-4"
              type="warning"
              showIcon
              message="No active default policy: conversations in team inboxes without a dedicated policy will not have an SLA."
            />
          )}

          <Table<SlaPolicy>
            rowKey="id"
            loading={loading}
            dataSource={policies}
            pagination={false}
            scroll={{ x: 760 }}
            locale={{
              emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No SLA policies yet" />,
            }}
            columns={[
              {
                title: "Policy",
                key: "name",
                render: (_, policy) => (
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium text-slate-100">{policy.name}</span>
                    {policy.defaultPolicy && <Tag color="blue" className="m-0">Default</Tag>}
                    {policy.businessHoursOnly && (
                      <Tooltip title="Count only during the team inbox's business hours">
                        <Tag className="m-0">Business hours</Tag>
                      </Tooltip>
                    )}
                  </div>
                ),
              },
              { title: "Applies to", key: "scope", width: 240, render: (_, policy) => renderScope(policy) },
              { title: "Targets", key: "targets", width: 200, render: (_, policy) => renderTargets(policy) },
              {
                title: "Active",
                key: "active",
                width: 70,
                render: (_, policy) => (
                  <Switch
                    size="small"
                    checked={policy.active}
                    loading={togglingId === policy.id}
                    onChange={(checked) => handleToggle(policy, checked)}
                    aria-label={`Enable policy ${policy.name}`}
                  />
                ),
              },
              {
                title: "",
                key: "actions",
                width: 96,
                render: (_, policy) => (
                  <div className="flex justify-end gap-1">
                    <Tooltip title="Edit">
                      <Button type="text" icon={<EditOutlined />} onClick={() => setEditor({ open: true, policy })} aria-label="Edit policy" />
                    </Tooltip>
                    <Popconfirm
                      title="Delete this SLA policy?"
                      description="Conversations already assigned an SLA will keep their existing targets."
                      okText="Delete"
                      cancelText="Cancel"
                      okButtonProps={{ danger: true }}
                      onConfirm={() => handleDelete(policy)}
                    >
                      <Button type="text" danger icon={<DeleteOutlined />} aria-label="Delete policy" />
                    </Popconfirm>
                  </div>
                ),
              },
            ]}
          />
        </div>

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
