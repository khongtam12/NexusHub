"use client";

import { useCallback, useEffect, useState } from "react";
import { App, Button, Form, Input, Modal, Select, Table, Tabs, Tag as AntdColorTag } from "antd";
import { PlusOutlined, DeleteOutlined, EditOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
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

function AttributeList({ entityType }: { entityType: TaxonomyEntityType }) {
  const { modal } = App.useApp();
  const activeTenantId = useActiveWorkspace();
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
      toast.error("Không tải được danh sách attribute");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, entityType]);

  useEffect(() => {
    loadDefinitions();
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
      toast.success("Đã tạo attribute");
      setIsCreateOpen(false);
      createForm.resetFields();
      loadDefinitions();
    } catch (err) {
      console.error("Failed to create attribute definition", err);
      toast.error("Không tạo được attribute (key có thể đã tồn tại)");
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
      toast.success("Đã cập nhật tên hiển thị");
      setEditingDefinition(null);
      loadDefinitions();
    } catch (err) {
      console.error("Failed to update attribute definition", err);
      toast.error("Không cập nhật được attribute");
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await attributeDefinitionService.deleteAttributeDefinition(id);
      toast.success("Đã ngừng dùng attribute");
      loadDefinitions();
    } catch (err) {
      console.error("Failed to delete attribute definition", err);
      toast.error("Không ngừng dùng được attribute");
    }
  };

  const handleDeleteClick = async (record: AttributeDefinitionResponse) => {
    let warningText = "Giá trị đã lưu trên contact/company vẫn được giữ nguyên, nhưng key này không thể tạo lại sau khi ngừng dùng.";
    try {
      const referencingSegments = await segmentService.findReferencingAttribute(entityType, record.key);
      if (referencingSegments.length > 0) {
        const names = referencingSegments.map((s) => s.name).join(", ");
        warningText = `Đang được dùng trong ${referencingSegments.length} segment: ${names} — các segment đó sẽ không còn khớp đúng ý ban đầu sau khi ngừng dùng. ${warningText}`;
      }
    } catch (err) {
      console.error("Failed to check segment references", err);
    }
    modal.confirm({
      title: `Ngừng dùng attribute "${record.label}"?`,
      content: warningText,
      okText: "Ngừng dùng",
      okButtonProps: { danger: true },
      cancelText: "Huỷ",
      onOk: () => handleDelete(record.id),
    });
  };

  return (
    <div>
      <div className="mb-4 flex items-center justify-between">
        <span className="text-sm text-slate-400">{definitions.length} attribute</span>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => setIsCreateOpen(true)}>
          New attribute
        </Button>
      </div>

      <Table<AttributeDefinitionResponse>
        rowKey="id"
        loading={isLoading}
        dataSource={definitions}
        pagination={false}
        locale={{ emptyText: "Chưa có attribute nào" }}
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
          {
            title: "",
            key: "actions",
            width: 96,
            render: (_, record) => (
              <div className="flex items-center gap-1">
                <Button
                  type="text"
                  icon={<EditOutlined />}
                  onClick={() => {
                    setEditingDefinition(record);
                    editForm.setFieldsValue({ label: record.label });
                  }}
                />
                <Button type="text" danger icon={<DeleteOutlined />} onClick={() => handleDeleteClick(record)} />
              </div>
            ),
          },
        ]}
      />

      <Modal
        title="Tạo attribute mới"
        open={isCreateOpen}
        onCancel={() => setIsCreateOpen(false)}
        onOk={() => createForm.submit()}
        confirmLoading={isSubmitting}
        okText="Tạo"
        cancelText="Huỷ"
        destroyOnHidden
      >
        <Form form={createForm} layout="vertical" onFinish={handleCreate}>
          <Form.Item
            name="key"
            label="Key (khoá kỹ thuật, không đổi được sau khi tạo)"
            rules={[
              { required: true, message: "Nhập key" },
              { pattern: /^[a-z0-9_]+$/, message: "Chỉ chữ thường, số, dấu gạch dưới" },
            ]}
          >
            <Input placeholder="VD: utm_source" />
          </Form.Item>
          <Form.Item name="label" label="Tên hiển thị" rules={[{ required: true, message: "Nhập tên hiển thị" }]}>
            <Input placeholder="VD: UTM Source" />
          </Form.Item>
          <Form.Item
            name="dataType"
            label="Kiểu dữ liệu (không đổi được sau khi tạo)"
            rules={[{ required: true, message: "Chọn kiểu dữ liệu" }]}
          >
            <Select options={DATA_TYPE_OPTIONS} />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="Sửa tên hiển thị"
        open={!!editingDefinition}
        onCancel={() => setEditingDefinition(null)}
        onOk={() => editForm.submit()}
        confirmLoading={isSubmitting}
        okText="Lưu"
        cancelText="Huỷ"
        destroyOnHidden
      >
        <Form form={editForm} layout="vertical" onFinish={handleUpdateLabel}>
          <Form.Item name="label" label="Tên hiển thị" rules={[{ required: true, message: "Nhập tên hiển thị" }]}>
            <Input />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}

export function AttributeDefinitionSettings() {
  return (
    <CrmAntdProvider>
      <div className="p-6">
        <h2 className="mb-1 text-lg font-bold text-white">Attributes</h2>
        <p className="mb-4 text-sm text-slate-400">
          Quản lý custom attribute cho contact và company — hiển thị dưới dạng cột trong bảng, dùng được trong Segment.
        </p>
        <Tabs
          defaultActiveKey="CONTACT"
          items={[
            { key: "CONTACT", label: "Contacts", children: <AttributeList entityType="CONTACT" /> },
            { key: "COMPANY", label: "Companies", children: <AttributeList entityType="COMPANY" /> },
          ]}
        />
      </div>
    </CrmAntdProvider>
  );
}
