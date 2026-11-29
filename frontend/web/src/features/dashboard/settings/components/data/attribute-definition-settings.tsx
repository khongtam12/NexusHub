"use client";

import { useCallback, useEffect, useState } from "react";
import { App, Button, Form, Input, Modal, Select, Table, Tag as AntdColorTag } from "antd";
import { PlusOutlined, DeleteOutlined, EditOutlined } from "@ant-design/icons";
import { SlidersHorizontal } from "lucide-react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import { toast } from "@/components/ui/toast";
import {
  attributeDefinitionService,
  type AttributeDataType,
  type AttributeDefinitionResponse,
  type TaxonomyEntityType,
} from "@/services/attribute-definition.service";
import { segmentService } from "@/services/segment.service";

const DATA_TYPE_COLORS: Record<AttributeDataType, string> = {
  STRING: "blue",
  NUMBER: "purple",
  BOOLEAN: "green",
  DATE: "orange",
};

const DATA_TYPE_OPTIONS: { value: AttributeDataType; label: string }[] = [
  { value: "STRING", label: "Text" },
  { value: "NUMBER", label: "Number" },
  { value: "BOOLEAN", label: "Yes/No" },
  { value: "DATE", label: "Date" },
];

const ENTITY_TABS: Array<{ key: TaxonomyEntityType; label: string }> = [
  { key: "CONTACT", label: "Contacts" },
  { key: "COMPANY", label: "Companies" },
];

function AttributeDefinitionSettingsContent() {
  const { modal } = App.useApp();
  const activeTenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManageAttributes = can(PERMISSIONS.data.workspace);

  const [entityType, setEntityType] = useState<TaxonomyEntityType>("CONTACT");
  const [definitions, setDefinitions] = useState<AttributeDefinitionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [editingDefinition, setEditingDefinition] = useState<AttributeDefinitionResponse | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [createForm] = Form.useForm<{ key: string; label: string; dataType: AttributeDataType }>();
  const [editForm] = Form.useForm<{ label: string }>();

  const loadDefinitions = useCallback(async () => {
    if (!activeTenantId) {
      setDefinitions([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      const data = await attributeDefinitionService.listAttributeDefinitions(entityType);
      setDefinitions(data);
    } catch (err) {
      console.error("Failed to load attribute definitions", err);
      toast.error("Failed to load custom attributes.");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, entityType]);

  useEffect(() => {
    void loadDefinitions();
  }, [loadDefinitions]);

  const handleCreate = async (values: { key: string; label: string; dataType: AttributeDataType }) => {
    try {
      setIsSubmitting(true);
      await attributeDefinitionService.createAttributeDefinition({
        entityType,
        key: values.key.trim(),
        label: values.label.trim(),
        dataType: values.dataType,
      });
      toast.success("Custom attribute created.");
      setIsCreateOpen(false);
      createForm.resetFields();
      void loadDefinitions();
    } catch (err) {
      console.error("Failed to create attribute definition", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to create attribute (the key may already exist).");
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleUpdateLabel = async (values: { label: string }) => {
    if (!editingDefinition) return;
    try {
      setIsSubmitting(true);
      await attributeDefinitionService.updateAttributeDefinition(editingDefinition.id, {
        label: values.label.trim(),
      });
      toast.success("Attribute display name updated.");
      setEditingDefinition(null);
      void loadDefinitions();
    } catch (err) {
      console.error("Failed to update attribute definition", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to update attribute.");
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await attributeDefinitionService.deleteAttributeDefinition(id);
      toast.success("Attribute archived.");
      void loadDefinitions();
    } catch (err) {
      console.error("Failed to delete attribute definition", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to archive attribute.");
      }
    }
  };

  const handleDeleteClick = async (record: AttributeDefinitionResponse) => {
    let warningText =
      "Existing values stored on contacts or companies will remain preserved, but this key cannot be recreated after archiving.";
    try {
      const referencingSegments = await segmentService.findReferencingAttribute(entityType, record.key);
      if (referencingSegments.length > 0) {
        const names = referencingSegments.map((s) => s.name).join(", ");
        warningText = `Currently referenced in ${referencingSegments.length} segment(s): ${names}. Those segments may stop matching as expected. ${warningText}`;
      }
    } catch (err) {
      console.error("Failed to check segment references", err);
    }
    modal.confirm({
      title: `Archive attribute "${record.label}"?`,
      content: warningText,
      okText: "Archive",
      okButtonProps: { danger: true },
      cancelText: "Cancel",
      onOk: () => handleDelete(record.id),
    });
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] shrink-0 items-center justify-between gap-4 border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex min-w-0 items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SlidersHorizontal className="h-4 w-4 text-white" />
          </span>
          <div className="min-w-0">
            <h1 className="text-lg font-bold tracking-tight text-white">Attributes</h1>
            <p className="hidden truncate text-xs text-slate-400 sm:block">
              Manage custom attributes for contacts and companies — displayed as table columns and available in segments.
            </p>
          </div>
        </div>

        {canManageAttributes && (
          <button
            type="button"
            onClick={() => setIsCreateOpen(true)}
            className="flex shrink-0 cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500"
          >
            <PlusOutlined className="text-xs" />
            <span>New attribute</span>
          </button>
        )}
      </div>

      {/* Sub-Tabs */}
      <div className="shrink-0 border-b border-white/5 px-8 pt-4">
        <div className="flex gap-6 text-xs font-semibold">
          {ENTITY_TABS.map((tab) => {
            const isActive = entityType === tab.key;
            return (
              <button
                key={tab.key}
                type="button"
                onClick={() => setEntityType(tab.key)}
                className={`cursor-pointer border-b-2 pb-3 transition ${
                  isActive
                    ? "border-orange-500 text-white"
                    : "border-transparent text-slate-400 hover:text-slate-200"
                }`}
              >
                {tab.label}
              </button>
            );
          })}
        </div>
      </div>

      {/* Scrollable Body */}
      <div className="flex-1 overflow-y-auto px-8 py-6">
        <div className="mb-4 flex items-center justify-between">
          <span className="text-xs font-medium text-slate-400">
            {definitions.length} attribute{definitions.length === 1 ? "" : "s"}
          </span>
        </div>

        <Table<AttributeDefinitionResponse>
          rowKey="id"
          loading={isLoading}
          dataSource={definitions}
          pagination={false}
          locale={{ emptyText: "No custom attributes yet." }}
          columns={[
            { title: "Label", dataIndex: "label", key: "label" },
            {
              title: "Key",
              dataIndex: "key",
              key: "key",
              render: (value: string) => <code className="text-xs text-slate-400">{value}</code>,
            },
            {
              title: "Data type",
              dataIndex: "dataType",
              key: "dataType",
              render: (value: AttributeDataType) => (
                <AntdColorTag color={DATA_TYPE_COLORS[value]}>{value}</AntdColorTag>
              ),
            },
            ...(canManageAttributes
              ? [
                  {
                    title: "",
                    key: "actions",
                    width: 96,
                    render: (_: unknown, record: AttributeDefinitionResponse) => (
                      <div className="flex items-center justify-end gap-1">
                        <Button
                          type="text"
                          icon={<EditOutlined />}
                          aria-label="Edit attribute"
                          onClick={() => {
                            setEditingDefinition(record);
                            editForm.setFieldsValue({ label: record.label });
                          }}
                        />
                        <Button
                          type="text"
                          danger
                          icon={<DeleteOutlined />}
                          aria-label="Archive attribute"
                          onClick={() => void handleDeleteClick(record)}
                        />
                      </div>
                    ),
                  },
                ]
              : []),
          ]}
        />

        <Modal
          title="Create custom attribute"
          open={isCreateOpen}
          onCancel={() => setIsCreateOpen(false)}
          onOk={() => createForm.submit()}
          confirmLoading={isSubmitting}
          okText="Create"
          cancelText="Cancel"
          destroyOnHidden
        >
          <Form form={createForm} layout="vertical" onFinish={handleCreate}>
            <Form.Item
              name="key"
              label="Key (technical identifier, cannot be changed later)"
              rules={[
                { required: true, whitespace: true, message: "Please enter a key." },
                { max: 64, message: "Key must be at most 64 characters." },
                { pattern: /^[a-z0-9_]+$/, message: "Use lowercase letters, numbers, and underscores only." },
              ]}
            >
              <Input placeholder="e.g. utm_source" maxLength={64} />
            </Form.Item>
            <Form.Item
              name="label"
              label="Display name"
              rules={[
                { required: true, whitespace: true, message: "Please enter a display name." },
                { max: 100, message: "Display name must be at most 100 characters." },
              ]}
            >
              <Input placeholder="e.g. UTM Source" maxLength={100} />
            </Form.Item>
            <Form.Item
              name="dataType"
              label="Data type (cannot be changed later)"
              rules={[{ required: true, message: "Please select a data type." }]}
            >
              <Select options={DATA_TYPE_OPTIONS} placeholder="Select a data type" />
            </Form.Item>
          </Form>
        </Modal>

        <Modal
          title="Edit display name"
          open={!!editingDefinition}
          onCancel={() => setEditingDefinition(null)}
          onOk={() => editForm.submit()}
          confirmLoading={isSubmitting}
          okText="Save"
          cancelText="Cancel"
          destroyOnHidden
        >
          <Form form={editForm} layout="vertical" onFinish={handleUpdateLabel}>
            <Form.Item
              name="label"
              label="Display name"
              rules={[
                { required: true, whitespace: true, message: "Please enter a display name." },
                { max: 100, message: "Display name must be at most 100 characters." },
              ]}
            >
              <Input maxLength={100} />
            </Form.Item>
          </Form>
        </Modal>
      </div>
    </div>
  );
}

export function AttributeDefinitionSettings() {
  return (
    <CrmAntdProvider>
      <AttributeDefinitionSettingsContent />
    </CrmAntdProvider>
  );
}
