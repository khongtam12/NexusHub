"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { Button, ColorPicker, Form, Input, Modal, Select, Tag as AntdColorTag } from "antd";
import { CloseOutlined, PlusOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { tagService, type TagResponse, type TaxonomyEntityType } from "@/services/tag.service";

interface EntityTagsTabProps {
  entityType: TaxonomyEntityType;
  entityId: string;
  listAssignedTags: (id: string) => Promise<TagResponse[]>;
  assignTag: (id: string, tagId: string, createdBy?: string) => Promise<unknown>;
  unassignTag: (id: string, tagId: string) => Promise<unknown>;
  onChanged?: () => void;
}

interface CreateTagFormValues {
  name: string;
  color?: string;
}

/** Modal rieng, chi mount khi mo - tranh loi "useForm not connected" (Form.useForm
 * tao instance nhung khong co <Form> nao dung neu component cha khong render no ngay). */
function CreateTagModal({
  isSubmitting,
  onSubmit,
  onClose,
}: {
  isSubmitting: boolean;
  onSubmit: (values: CreateTagFormValues) => void;
  onClose: () => void;
}) {
  const [form] = Form.useForm<CreateTagFormValues>();

  return (
    <Modal
      title="Tạo tag mới"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Tạo & gán"
      cancelText="Huỷ"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={onSubmit}>
        <Form.Item name="name" label="Tên tag" rules={[{ required: true, message: "Nhập tên tag" }]}>
          <Input placeholder="VD: VIP" autoFocus />
        </Form.Item>
        <Form.Item name="color" label="Màu (tuỳ chọn)" getValueFromEvent={(_, css: string) => css}>
          <ColorPicker format="hex" showText disabledAlpha />
        </Form.Item>
      </Form>
    </Modal>
  );
}

/**
 * Dung chung cho ca Contact va Company - tu tai danh sach tag da gan qua
 * `listAssignedTags` (khong nhan san qua prop) vi CompanyResponse khong co
 * san field `tags` nhu ContactResponse (chi Contact duoc backend nhung kem
 * o Giai doan 4) - tu fetch giup component dung dung cho ca 2 truong hop.
 */
export function EntityTagsTab({
  entityType,
  entityId,
  listAssignedTags,
  assignTag,
  unassignTag,
  onChanged,
}: EntityTagsTabProps) {
  const currentUserId = useAuthStore((state) => state.user?.id);
  const [assignedTags, setAssignedTags] = useState<TagResponse[]>([]);
  const [allTags, setAllTags] = useState<TagResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isBusy, setIsBusy] = useState(false);
  const [showCreateModal, setShowCreateModal] = useState(false);

  const loadAssigned = useCallback(() => {
    return listAssignedTags(entityId)
      .then(setAssignedTags)
      .catch((err) => console.error("Failed to load assigned tags", err));
  }, [entityId, listAssignedTags]);

  const loadAllTags = useCallback(() => {
    return tagService
      .listTags(entityType)
      .then(setAllTags)
      .catch((err) => console.error("Failed to load tag definitions", err));
  }, [entityType]);

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    Promise.all([loadAssigned(), loadAllTags()]).finally(() => {
      if (!cancelled) setIsLoading(false);
    });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [entityId, entityType]);

  const assignedIds = new Set(assignedTags.map((tag) => tag.id));
  const availableOptions = allTags
    .filter((tag) => !assignedIds.has(tag.id))
    .map((tag) => ({ value: tag.id, label: tag.name }));

  const handleAdd = async (tagId: string) => {
    try {
      setIsBusy(true);
      await assignTag(entityId, tagId, currentUserId);
      await loadAssigned();
      onChanged?.();
    } catch (err) {
      console.error("Failed to assign tag", err);
      toast.error("Không gán được tag");
    } finally {
      setIsBusy(false);
    }
  };

  // Tao tag moi (dinh nghia dung chung tenant) roi gan luon cho entity nay trong
  // 1 thao tac - khong bat nguoi dung phai roi khoi detail panel sang Settings.
  const handleCreateAndAssign = async ({ name, color }: CreateTagFormValues) => {
    try {
      setIsBusy(true);
      const newTag = await tagService.createTag({ entityType, name: name.trim(), color });
      await assignTag(entityId, newTag.id, currentUserId);
      await Promise.all([loadAssigned(), loadAllTags()]);
      onChanged?.();
      toast.success(`Đã tạo và gán tag "${name.trim()}"`);
      setShowCreateModal(false);
    } catch (err) {
      console.error("Failed to create tag", err);
      toast.error("Không tạo được tag mới");
    } finally {
      setIsBusy(false);
    }
  };

  const handleRemove = async (tagId: string) => {
    try {
      setIsBusy(true);
      await unassignTag(entityId, tagId);
      await loadAssigned();
      onChanged?.();
    } catch (err) {
      console.error("Failed to unassign tag", err);
      toast.error("Không gỡ được tag");
    } finally {
      setIsBusy(false);
    }
  };

  if (isLoading) {
    return <div className="py-4 text-center text-sm text-slate-500">Đang tải...</div>;
  }

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-1.5">
        {assignedTags.length === 0 ? (
          <span className="text-sm text-slate-500">Chưa có tag nào</span>
        ) : (
          assignedTags.map((tag) => (
            <AntdColorTag
              key={tag.id}
              color={tag.color || undefined}
              closable
              closeIcon={<CloseOutlined className="text-[10px]" />}
              onClose={(e) => {
                e.preventDefault();
                handleRemove(tag.id);
              }}
            >
              {tag.name}
            </AntdColorTag>
          ))
        )}
      </div>

      <div className="flex items-center gap-2">
        <Select
          showSearch
          className="w-full"
          placeholder="Thêm tag đã có..."
          disabled={isBusy || availableOptions.length === 0}
          value={undefined}
          options={availableOptions}
          filterOption={(input, option) => (option?.label ?? "").toLowerCase().includes(input.toLowerCase())}
          onChange={(tagId) => {
            if (tagId) handleAdd(tagId);
          }}
        />
        <Button size="middle" icon={<PlusOutlined />} disabled={isBusy} onClick={() => setShowCreateModal(true)}>
          Tag mới
        </Button>
      </div>

      <Link
        href="/dashboard/settings?tab=tags"
        className="inline-flex items-center gap-1 text-xs font-medium text-orange-400 hover:text-orange-300"
      >
        Quản lý toàn bộ tag (đổi màu, xoá...)
      </Link>

      {showCreateModal && (
        <CreateTagModal
          isSubmitting={isBusy}
          onSubmit={handleCreateAndAssign}
          onClose={() => setShowCreateModal(false)}
        />
      )}
    </div>
  );
}
