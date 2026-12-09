"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useState } from "react";
import { Button, ColorPicker, Form, Input, Modal, Popconfirm, Table, Tag as AntdColorTag } from "antd";
import { PlusOutlined, DeleteOutlined } from "@ant-design/icons";
import { Tag as TagIcon } from "lucide-react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import { toast } from "@/components/ui/toast";
import { tagService, type TagResponse, type TaxonomyEntityType } from "@/services/tag.service";

const TAG_TABS: Array<{ key: TaxonomyEntityType; label: string }> = [
  { key: "CONTACT", label: "Contacts" },
  { key: "COMPANY", label: "Companies" },
  { key: "CONVERSATION", label: "Conversations" },
];

function TagSettingsContent() {
  const timezone = useWorkspaceTimezone();
  const activeTenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManageTags = can(PERMISSIONS.data.tags);

  const [entityType, setEntityType] = useState<TaxonomyEntityType>("CONTACT");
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
      toast.error("Failed to load tags.");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, entityType]);

  useEffect(() => {
    void loadTags();
  }, [loadTags]);

  const handleCreate = async (values: { name: string; color?: string }) => {
    try {
      setIsSubmitting(true);
      await tagService.createTag({
        entityType,
        name: values.name.trim(),
        color: values.color?.trim() || undefined,
      });
      toast.success("Tag created.");
      setIsModalOpen(false);
      form.resetFields();
      void loadTags();
    } catch (err) {
      console.error("Failed to create tag", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to create tag.");
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await tagService.deleteTag(id);
      toast.success("Tag deleted.");
      void loadTags();
    } catch (err) {
      console.error("Failed to delete tag", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to delete tag.");
      }
    }
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] shrink-0 items-center justify-between gap-4 border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex min-w-0 items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <TagIcon className="h-4 w-4 text-white" />
          </span>
          <div className="min-w-0">
            <h1 className="text-lg font-bold tracking-tight text-white">Tags</h1>
            <p className="hidden truncate text-xs text-slate-400 sm:block">
              Manage tags used to organize contacts, companies, and conversations across your workspace.
            </p>
          </div>
        </div>

        {canManageTags && (
          <button
            type="button"
            onClick={() => setIsModalOpen(true)}
            className="flex shrink-0 cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500"
          >
            <PlusOutlined className="text-xs" />
            <span>New tag</span>
          </button>
        )}
      </div>

      {/* Sub-Tabs */}
      <div className="shrink-0 border-b border-white/5 px-8 pt-4">
        <div className="flex gap-6 text-xs font-semibold">
          {TAG_TABS.map((tab) => {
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
            {tags.length} tag{tags.length === 1 ? "" : "s"}
          </span>
        </div>

        <Table<TagResponse>
          rowKey="id"
          loading={isLoading}
          dataSource={tags}
          pagination={false}
          locale={{ emptyText: "No tags yet." }}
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
              render: (value: string | undefined) => (value ? formatWorkspaceTimestamp(value, timezone, "en-US", { year: "numeric", month: "numeric", day: "numeric" }) : "—"),
            },
            ...(canManageTags
              ? [
                  {
                    title: "",
                    key: "actions",
                    width: 64,
                    render: (_: unknown, record: TagResponse) => (
                      <div className="flex justify-end">
                        <Popconfirm
                          title="Delete this tag?"
                          description="This tag will be removed from all assigned contacts, companies, and conversations."
                          onConfirm={() => void handleDelete(record.id)}
                          okText="Delete"
                          okButtonProps={{ danger: true }}
                          cancelText="Cancel"
                        >
                          <Button type="text" danger icon={<DeleteOutlined />} aria-label="Delete tag" />
                        </Popconfirm>
                      </div>
                    ),
                  },
                ]
              : []),
          ]}
        />

        <Modal
          title="Create new tag"
          open={isModalOpen}
          onCancel={() => setIsModalOpen(false)}
          onOk={() => form.submit()}
          confirmLoading={isSubmitting}
          okText="Create"
          cancelText="Cancel"
          destroyOnHidden
        >
          <Form form={form} layout="vertical" onFinish={handleCreate}>
            <Form.Item
              name="name"
              label="Tag name"
              rules={[
                { required: true, whitespace: true, message: "Please enter a tag name." },
                { max: 60, message: "Tag name must be at most 60 characters." },
              ]}
            >
              <Input placeholder="e.g. VIP" maxLength={60} />
            </Form.Item>
            <Form.Item name="color" label="Color (optional)" getValueFromEvent={(_, css: string) => css}>
              <ColorPicker format="hex" showText disabledAlpha />
            </Form.Item>
          </Form>
        </Modal>
      </div>
    </div>
  );
}

export function TagSettings() {
  return (
    <CrmAntdProvider>
      <TagSettingsContent />
    </CrmAntdProvider>
  );
}
