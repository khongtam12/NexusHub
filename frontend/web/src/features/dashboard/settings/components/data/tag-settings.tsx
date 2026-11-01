"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, ColorPicker, Form, Input, Modal, Popconfirm, Table, Tabs, Tag as AntdColorTag } from "antd";
import { PlusOutlined, DeleteOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { toast } from "@/components/ui/toast";
import { tagService, type TagResponse, type TaxonomyEntityType } from "@/services/tag.service";

function TagList({ entityType }: { entityType: TaxonomyEntityType }) {
  const activeTenantId = useActiveWorkspace();
  const [tags, setTags] = useState<TagResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [form] = Form.useForm<{ name: string; color?: string }>();

  const loadTags = useCallback(async () => {
    if (!activeTenantId) {
      setTags([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      const data = await tagService.listTags(entityType);
      setTags(data);
    } catch (err) {
      console.error("Failed to load tags", err);
      toast.error("Không tải được danh sách tag");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, entityType]);

  useEffect(() => {
    loadTags();
  }, [loadTags]);

  const handleCreate = async (values: { name: string; color?: string }) => {
    try {
      setIsSubmitting(true);
      await tagService.createTag({
        entityType,
        name: values.name.trim(),
        color: values.color?.trim() || undefined,
      });
      toast.success("Đã tạo tag");
      setIsModalOpen(false);
      form.resetFields();
      loadTags();
    } catch (err) {
      console.error("Failed to create tag", err);
      toast.error("Không tạo được tag");
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await tagService.deleteTag(id);
      toast.success("Đã xoá tag");
      loadTags();
    } catch (err) {
      console.error("Failed to delete tag", err);
      toast.error("Không xoá được tag");
    }
  };

  return (
    <div>
      <div className="mb-4 flex items-center justify-between">
        <span className="text-sm text-slate-400">{tags.length} tag</span>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => setIsModalOpen(true)}>
          New tag
        </Button>
      </div>

      <Table<TagResponse>
        rowKey="id"
        loading={isLoading}
        dataSource={tags}
        pagination={false}
        locale={{ emptyText: "Chưa có tag nào" }}
        columns={[
          {
            title: "Name",
            dataIndex: "name",
            key: "name",
            render: (_, record) => <AntdColorTag color={record.color || undefined}>{record.name}</AntdColorTag>,
          },
          {
            title: "Created",
            dataIndex: "createdAt",
            key: "createdAt",
            render: (value: string | undefined) => (value ? new Date(value).toLocaleDateString("vi-VN") : "-"),
          },
          {
            title: "",
            key: "actions",
            width: 64,
            render: (_, record) => (
              <Popconfirm
                title="Xoá tag này?"
                description="Tag sẽ bị gỡ khỏi mọi contact/company đang gán."
                onConfirm={() => handleDelete(record.id)}
                okText="Xoá"
                cancelText="Huỷ"
              >
                <Button type="text" danger icon={<DeleteOutlined />} />
              </Popconfirm>
            ),
          },
        ]}
      />

      <Modal
        title="Tạo tag mới"
        open={isModalOpen}
        onCancel={() => setIsModalOpen(false)}
        onOk={() => form.submit()}
        confirmLoading={isSubmitting}
        okText="Tạo"
        cancelText="Huỷ"
        destroyOnHidden
      >
        <Form form={form} layout="vertical" onFinish={handleCreate}>
          <Form.Item name="name" label="Tên tag" rules={[{ required: true, message: "Nhập tên tag" }]}>
            <Input placeholder="VD: VIP" />
          </Form.Item>
          <Form.Item name="color" label="Màu (tuỳ chọn)" getValueFromEvent={(_, css: string) => css}>
            <ColorPicker format="hex" showText disabledAlpha />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}

export function TagSettings() {
  return (
    <CrmAntdProvider>
      <div className="p-6">
        <h2 className="mb-1 text-lg font-bold text-white">Tags</h2>
        <p className="mb-4 text-sm text-slate-400">Quản lý tag dùng để gắn nhãn contact, company và hội thoại.</p>
        <Tabs
          defaultActiveKey="CONTACT"
          items={[
            { key: "CONTACT", label: "Contacts", children: <TagList entityType="CONTACT" /> },
            { key: "COMPANY", label: "Companies", children: <TagList entityType="COMPANY" /> },
            { key: "CONVERSATION", label: "Conversations", children: <TagList entityType="CONVERSATION" /> },
          ]}
        />
      </div>
    </CrmAntdProvider>
  );
}
