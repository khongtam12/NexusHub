"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Empty, Form, Input, Modal, Popconfirm, Table, Tabs, Tag } from "antd";
import { PlusOutlined, DeleteOutlined, EditOutlined } from "@ant-design/icons";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useWorkspaceSettings } from "@/hooks/use-workspace-settings";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { useHiddenBuiltinSegments } from "@/hooks/use-hidden-builtin-segments";
import { ContactsNavSidebar } from "@/components/crm/contacts-nav-sidebar";
import { toast } from "@/components/ui/toast";
import {
  segmentService,
  type SegmentEntityType,
  type SegmentResponse,
  type SegmentRule,
} from "@/services/segment.service";
import { PEOPLE_BUILTIN_FILTERS, COMPANY_BUILTIN_FILTERS, type BuiltinFilter } from "./builtin-filters";
import { SegmentRuleBuilder } from "./components/segment-rule-builder";

const EMPTY_RULE: SegmentRule = { operator: "AND", conditions: [] };

const BUILTIN_DESCRIPTIONS: Record<string, string> = {
  "CONTACT:all-users": "All identified contacts with known details",
  "CONTACT:all-leads": "All guest and unidentified leads",
  "CONTACT:active": "Contacts with activity in the last 7 days",
  "CONTACT:new": "Contacts created in the last 7 days",
  "COMPANY:all-companies": "Every company in this workspace",
  "COMPANY:active": "Companies created in the last 7 days",
  "COMPANY:new": "Companies created in the last 30 days",
};

function summarizeRule(rule: SegmentRule | undefined, entityType: SegmentEntityType): string {
  const count = rule?.conditions?.length ?? 0;
  if (count === 0) {
    return entityType === "CONTACT" ? "All contacts" : "All companies";
  }
  const op = rule?.operator === "OR" ? "OR" : "AND";
  return `${count} ${count === 1 ? "condition" : "conditions"} (${op})`;
}

/**
 * The list of "default segments" (New/Active/All Users...) is just a static
 * client-side filter (builtin-filters.ts), not a row in the DB's segments
 * table - so it can only be shown/hidden here (a saved preference), not edited/deleted.
 */
function DefaultSegmentsTable({ entityType }: { entityType: SegmentEntityType }) {
  const builtins = entityType === "CONTACT" ? PEOPLE_BUILTIN_FILTERS : COMPANY_BUILTIN_FILTERS;
  const { hiddenKeys, setHidden } = useHiddenBuiltinSegments(entityType);

  const visible = builtins.filter((f) => !hiddenKeys.includes(f.key));
  const hidden = builtins.filter((f) => hiddenKeys.includes(f.key));

  const renderRow = (f: BuiltinFilter, isHidden: boolean) => (
    <div
      key={f.key}
      className="flex items-center justify-between gap-4 border-b border-white/5 px-1 py-3 last:border-b-0"
    >
      <div className="min-w-0">
        <div className="flex items-center gap-2">
          <span className="text-sm font-medium text-white">{f.label}</span>
          {f.hideable === false && (
            <span className="rounded bg-white/5 px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-slate-400">
              Pinned
            </span>
          )}
        </div>
        <div className="mt-0.5 text-xs text-slate-500">
          {BUILTIN_DESCRIPTIONS[`${entityType}:${f.key}`] ?? "Default sidebar filter"}
        </div>
      </div>
      {f.hideable !== false && (
        <button
          type="button"
          onClick={() => setHidden(f.key, !isHidden)}
          className="shrink-0 cursor-pointer text-xs font-medium text-orange-400 transition hover:text-orange-300"
        >
          {isHidden ? "Show in sidebar" : "Hide from sidebar"}
        </button>
      )}
    </div>
  );

  return (
    <div className="mt-8 border-t border-white/10 pt-6">
      <div className="mb-3">
        <div className="text-sm font-bold text-white">Default sidebar filters</div>
        <div className="text-xs text-slate-500">
          Built-in quick filters shown in the left sidebar. These are view-only and cannot be used as Outbound audiences.
        </div>
      </div>

      <div className="mb-4">
        <div className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-slate-400">Visible</div>
        <div className="rounded-xl border border-white/5 bg-white/[0.02] px-3">
          {visible.length === 0 ? (
            <div className="py-3 text-sm text-slate-500">No default filters are currently visible</div>
          ) : (
            visible.map((f) => renderRow(f, false))
          )}
        </div>
      </div>

      {hidden.length > 0 && (
        <div>
          <div className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-slate-400">Hidden</div>
          <div className="rounded-xl border border-white/5 bg-white/[0.02] px-3">
            {hidden.map((f) => renderRow(f, true))}
          </div>
        </div>
      )}
    </div>
  );
}

function CustomSegmentList({ entityType }: { entityType: SegmentEntityType }) {
  const activeTenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManageSegments = can(PERMISSIONS.data.workspace);
  const [segments, setSegments] = useState<SegmentResponse[]>([]);
  const [counts, setCounts] = useState<Record<string, number>>({});
  const [isLoading, setIsLoading] = useState(true);

  const [editingSegment, setEditingSegment] = useState<SegmentResponse | "new" | null>(null);
  const [formName, setFormName] = useState("");
  const [formRule, setFormRule] = useState<SegmentRule>(EMPTY_RULE);
  const [isSaving, setIsSaving] = useState(false);

  const loadSegments = useCallback(async () => {
    if (!activeTenantId) {
      setSegments([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      const data = await segmentService.listSegments(entityType);
      setSegments(data);
      const countEntries = await Promise.all(
        data.map(async (segment) => [segment.id, await segmentService.getCount(segment.id).catch(() => 0)] as const)
      );
      setCounts(Object.fromEntries(countEntries));
    } catch (err) {
      console.error("Failed to load segments", err);
      toast.error("Failed to load segments");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, entityType]);

  useEffect(() => {
    loadSegments();
  }, [loadSegments]);

  const notifySidebarChanged = () => {
    window.dispatchEvent(new Event("crm:segments-changed"));
  };

  const openCreate = () => {
    setFormName("");
    setFormRule(EMPTY_RULE);
    setEditingSegment("new");
  };

  const openEdit = (segment: SegmentResponse) => {
    setFormName(segment.name);
    setFormRule(segment.rule);
    setEditingSegment(segment);
  };

  const handleSave = async () => {
    if (!formName.trim()) {
      toast.error("Enter a segment name");
      return;
    }
    const unaryComparators = new Set(["IS_KNOWN", "IS_UNKNOWN"]);
    const hasIncompleteCondition = (formRule.conditions || []).some(
      (cond) =>
        !cond.field ||
        !cond.comparator ||
        (!unaryComparators.has(cond.comparator) &&
          (cond.value === undefined || cond.value === null || String(cond.value).trim() === "")),
    );
    if (hasIncompleteCondition) {
      toast.error("Please fill in all segment condition values");
      return;
    }
    try {
      setIsSaving(true);
      if (editingSegment === "new") {
        await segmentService.createSegment({ name: formName.trim(), entityType, rule: formRule });
        toast.success("Segment created");
      } else if (editingSegment) {
        await segmentService.updateSegment(editingSegment.id, { name: formName.trim(), rule: formRule });
        toast.success("Segment updated");
      }
      setEditingSegment(null);
      loadSegments();
      notifySidebarChanged();
    } catch (err) {
      console.error("Failed to save segment", err);
      toast.error("Failed to save segment — check the conditions (field/comparator)");
    } finally {
      setIsSaving(false);
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await segmentService.deleteSegment(id);
      toast.success("Segment deleted");
      loadSegments();
      notifySidebarChanged();
    } catch (err) {
      console.error("Failed to delete segment", err);
      toast.error("Failed to delete segment");
    }
  };

  return (
    <div>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <span className="text-sm font-bold text-white">Custom segments</span>
            <span className="rounded-full bg-white/5 px-2 py-0.5 text-xs text-slate-400">{segments.length}</span>
          </div>
          <div className="mt-0.5 text-xs text-slate-500">
            {entityType === "CONTACT"
              ? "Dynamic contact groups used to filter people, run bulk actions, and target Outbound campaigns."
              : "Dynamic company groups used to filter and organize accounts."}
          </div>
        </div>
        {canManageSegments && (
          <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
            New segment
          </Button>
        )}
      </div>

      <Table<SegmentResponse>
        rowKey="id"
        loading={isLoading}
        dataSource={segments}
        pagination={false}
        locale={{
          emptyText: (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={
                <div className="space-y-1">
                  <div className="text-sm font-medium text-slate-300">No custom segments yet</div>
                  <div className="text-xs text-slate-500">
                    {entityType === "CONTACT"
                      ? "Create a segment to group contacts by rules and use them in Outbound campaigns."
                      : "Create a segment to group companies by rules."}
                  </div>
                </div>
              }
            >
              {canManageSegments && (
                <Button type="primary" size="small" icon={<PlusOutlined />} onClick={openCreate}>
                  Create your first segment
                </Button>
              )}
            </Empty>
          ),
        }}
        columns={[
          {
            title: "Name",
            dataIndex: "name",
            key: "name",
            render: (value: string) => <span className="font-medium text-white">{value}</span>,
          },
          {
            title: "Conditions",
            key: "conditions",
            render: (_, record) => (
              <Tag className="m-0">{summarizeRule(record.rule, entityType)}</Tag>
            ),
          },
          {
            title: "Count",
            key: "count",
            width: 100,
            render: (_, record) => counts[record.id] ?? "—",
          },
          {
            title: "Created",
            dataIndex: "createdAt",
            key: "createdAt",
            width: 130,
            render: (value: string) => new Date(value).toLocaleDateString("en-US"),
          },
          {
            title: "",
            key: "actions",
            width: 210,
            render: (_, record) => (
              <div className="flex items-center justify-end gap-1">
                <Link
                  href={
                    entityType === "CONTACT"
                      ? `/dashboard/contacts?segmentId=${record.id}`
                      : `/dashboard/companies?segmentId=${record.id}`
                  }
                >
                  <Button size="small">View results</Button>
                </Link>
                {canManageSegments && (
                  <>
                    <Button type="text" icon={<EditOutlined />} onClick={() => openEdit(record)} />
                    <Popconfirm
                      title="Delete this segment?"
                      onConfirm={() => handleDelete(record.id)}
                      okText="Delete"
                      cancelText="Cancel"
                    >
                      <Button type="text" danger icon={<DeleteOutlined />} />
                    </Popconfirm>
                  </>
                )}
              </div>
            ),
          },
        ]}
      />

      <Modal
        title={editingSegment === "new" ? "Create new segment" : "Edit segment"}
        open={editingSegment !== null}
        onCancel={() => setEditingSegment(null)}
        onOk={handleSave}
        confirmLoading={isSaving}
        okText="Save"
        cancelText="Cancel"
        width={760}
        destroyOnHidden
      >
        <div className="space-y-4">
          <Form layout="vertical">
            <Form.Item label="Segment name" required>
              <Input
                value={formName}
                onChange={(e) => setFormName(e.target.value)}
                maxLength={120}
                placeholder={entityType === "CONTACT" ? "e.g. Active users, VIP customers" : "e.g. Enterprise accounts"}
              />
            </Form.Item>
          </Form>
          <div>
            <div className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-slate-400">Conditions</div>
            {editingSegment !== null && (
              <SegmentRuleBuilder entityType={entityType} value={formRule} onChange={setFormRule} />
            )}
            <div className="mt-2 text-xs text-slate-500">
              Leave conditions empty to match all {entityType === "CONTACT" ? "contacts" : "companies"}.
            </div>
          </div>
        </div>
      </Modal>
    </div>
  );
}

function SegmentTabContent({ entityType }: { entityType: SegmentEntityType }) {
  return (
    <div>
      <CustomSegmentList entityType={entityType} />
      <DefaultSegmentsTable entityType={entityType} />
    </div>
  );
}

export function SegmentsPage() {
  const { enableCompanies } = useWorkspaceSettings();
  const searchParams = useSearchParams();
  const entityTypeParam = searchParams.get("entityType");
  const defaultTab = enableCompanies && entityTypeParam === "COMPANY" ? "COMPANY" : "CONTACT";

  const tabItems = [
    { key: "CONTACT", label: "People segments", children: <SegmentTabContent entityType="CONTACT" /> },
    ...(enableCompanies
      ? [{ key: "COMPANY", label: "Company segments", children: <SegmentTabContent entityType="COMPANY" /> }]
      : []),
  ];

  return (
    <div className="flex h-full overflow-hidden bg-[#090a0d]">
      <ContactsNavSidebar />

      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 text-white">
                <path d="M3 4h18l-7 8v6l-4 2v-8L3 4z" />
              </svg>
            </span>
            <div>
              <h1 className="text-lg font-bold tracking-tight text-white">Segments</h1>
              <p className="text-xs text-slate-400">
                {enableCompanies
                  ? "Group contacts and companies dynamically by rules, or customize sidebar filters."
                  : "Group contacts dynamically by rules, or customize sidebar filters."}
              </p>
            </div>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-6 lg:px-8">
          <Tabs
            key={enableCompanies ? "with-companies" : "people-only"}
            defaultActiveKey={defaultTab}
            items={tabItems}
          />
        </div>
      </div>
    </div>
  );
}
