"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Form, Input, Modal, Popconfirm, Table, Tabs } from "antd";
import { PlusOutlined, DeleteOutlined, EditOutlined } from "@ant-design/icons";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useHiddenBuiltinSegments } from "@/hooks/use-hidden-builtin-segments";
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
      className="flex items-center justify-between border-b border-white/5 px-1 py-3 last:border-b-0"
    >
      <div>
        <div className="text-sm font-medium text-white">{f.label}</div>
        <div className="text-xs text-slate-500">Default Segment</div>
      </div>
      {f.hideable !== false && (
        <button
          type="button"
          onClick={() => setHidden(f.key, !isHidden)}
          className="text-sm font-medium text-orange-400 hover:text-orange-300"
        >
          {isHidden ? "Make visible" : "Make hidden"}
        </button>
      )}
    </div>
  );

  return (
    <div className="mb-8">
      <div className="mb-2 text-sm font-bold text-white">Visible</div>
      <div className="rounded-lg border border-white/5 bg-white/[0.02] px-3">
        {visible.length === 0 ? (
          <div className="py-3 text-sm text-slate-500">No segments are currently visible</div>
        ) : (
          visible.map((f) => renderRow(f, false))
        )}
      </div>

      {hidden.length > 0 && (
        <>
          <div className="mb-2 mt-6 text-sm font-bold text-white">Hidden</div>
          <div className="rounded-lg border border-white/5 bg-white/[0.02] px-3">
            {hidden.map((f) => renderRow(f, true))}
          </div>
        </>
      )}
    </div>
  );
}

function CustomSegmentList({ entityType }: { entityType: SegmentEntityType }) {
  const activeTenantId = useActiveWorkspace();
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
    } catch (err) {
      console.error("Failed to delete segment", err);
      toast.error("Failed to delete segment");
    }
  };

  return (
    <div>
      <div className="mb-2 flex items-center justify-between">
        <div>
          <div className="text-sm font-bold text-white">Custom segments</div>
          <div className="text-xs text-slate-500">{segments.length} segment(s)</div>
        </div>
        <Button type="primary" icon={<PlusOutlined />} onClick={openCreate}>
          New segment
        </Button>
      </div>

      <Table<SegmentResponse>
        rowKey="id"
        loading={isLoading}
        dataSource={segments}
        pagination={false}
        locale={{ emptyText: "No custom segments yet" }}
        columns={[
          { title: "Name", dataIndex: "name", key: "name" },
          { title: "Count", key: "count", width: 100, render: (_, record) => counts[record.id] ?? "-" },
          {
            title: "Created",
            dataIndex: "createdAt",
            key: "createdAt",
            render: (value: string) => new Date(value).toLocaleDateString("en-US"),
          },
          {
            title: "",
            key: "actions",
            width: 200,
            render: (_, record) => (
              <div className="flex items-center gap-1">
                <Link
                  href={
                    entityType === "CONTACT"
                      ? `/dashboard/contacts?segmentId=${record.id}`
                      : `/dashboard/companies?segmentId=${record.id}`
                  }
                >
                  <Button size="small">View results</Button>
                </Link>
                <Button type="text" icon={<EditOutlined />} onClick={() => openEdit(record)} />
                <Popconfirm
                  title="Delete this segment?"
                  onConfirm={() => handleDelete(record.id)}
                  okText="Delete"
                  cancelText="Cancel"
                >
                  <Button type="text" danger icon={<DeleteOutlined />} />
                </Popconfirm>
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
              <Input value={formName} onChange={(e) => setFormName(e.target.value)} placeholder="e.g. Active users" />
            </Form.Item>
          </Form>
          <div>
            <div className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-slate-500">Conditions</div>
            {editingSegment !== null && (
              <SegmentRuleBuilder entityType={entityType} value={formRule} onChange={setFormRule} />
            )}
          </div>
        </div>
      </Modal>
    </div>
  );
}

function SegmentTabContent({ entityType }: { entityType: SegmentEntityType }) {
  return (
    <div>
      <DefaultSegmentsTable entityType={entityType} />
      <CustomSegmentList entityType={entityType} />
    </div>
  );
}

export function SegmentsPage() {
  const searchParams = useSearchParams();
  const entityTypeParam = searchParams.get("entityType");
  const defaultTab = entityTypeParam === "COMPANY" ? "COMPANY" : "CONTACT";

  return (
    <div className="p-6">
      <h2 className="mb-1 text-lg font-bold text-white">Segments</h2>
      <p className="mb-4 text-sm text-slate-400">
        Show/hide default segments in the nav sidebar, or create custom segments with conditions to filter and bulk-act on records.
      </p>
      <Tabs
        defaultActiveKey={defaultTab}
        items={[
          { key: "CONTACT", label: "People segments", children: <SegmentTabContent entityType="CONTACT" /> },
          { key: "COMPANY", label: "Company segments", children: <SegmentTabContent entityType="COMPANY" /> },
        ]}
      />
    </div>
  );
}
