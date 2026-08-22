"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Form, Input, Modal, Select, Tag } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { knowledgeContentService, type ContentResponse } from "@/services/knowledge-content.service";

interface ContentTranslationsPanelProps {
  content: ContentResponse;
  disabled: boolean;
}

interface FormValues {
  locale: string;
  title: string;
  body: string;
}

const STATUS_COLORS: Record<string, string> = { DRAFT: "default", PUBLISHED: "green", ARCHIVED: "red" };

export function ContentTranslationsPanel({ content, disabled }: ContentTranslationsPanelProps) {
  const router = useRouter();
  const [translations, setTranslations] = useState<ContentResponse[]>([]);
  const [showAddModal, setShowAddModal] = useState(false);
  const [form] = Form.useForm<FormValues>();
  const [isSubmitting, setIsSubmitting] = useState(false);

  const reload = useCallback(async () => {
    const list = await knowledgeContentService.listTranslations(content.id).catch(() => []);
    setTranslations(list);
  }, [content.id]);

  useEffect(() => {
    reload();
  }, [reload]);

  const handleFinish = async (values: FormValues) => {
    try {
      setIsSubmitting(true);
      const translation = await knowledgeContentService.createTranslation(content.id, values);
      toast.success("Translation created");
      setShowAddModal(false);
      form.resetFields();
      router.push(`/dashboard/knowledge/contents/${translation.id}`);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create translation");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="flex flex-col gap-3">
      {translations.length === 0 && (
        <span className="text-sm text-slate-500">No translations yet — this article only exists in {content.locale}.</span>
      )}
      {translations
        .filter((t) => t.id !== content.id)
        .map((t) => (
          <button
            key={t.id}
            type="button"
            onClick={() => router.push(`/dashboard/knowledge/contents/${t.id}`)}
            className="flex items-center justify-between rounded-lg border border-white/8 bg-white/5 px-3 py-2 text-left hover:bg-white/10"
          >
            <span className="text-sm text-slate-200">
              [{t.locale}] {t.title}
            </span>
            <Tag color={STATUS_COLORS[t.status]}>{t.status}</Tag>
          </button>
        ))}

      {!disabled && (
        <Button icon={<PlusOutlined />} onClick={() => setShowAddModal(true)}>
          Add translation
        </Button>
      )}

      <Modal
        title="Add translation"
        open={showAddModal}
        onCancel={() => setShowAddModal(false)}
        onOk={() => form.submit()}
        confirmLoading={isSubmitting}
      >
        <Form form={form} layout="vertical" onFinish={handleFinish}>
          <Form.Item name="locale" label="Locale" rules={[{ required: true }]}>
            <Select
              options={[
                { value: "en", label: "English (en)" },
                { value: "vi", label: "Tiếng Việt (vi)" },
              ]}
            />
          </Form.Item>
          <Form.Item name="title" label="Title" rules={[{ required: true }]}>
            <Input autoFocus />
          </Form.Item>
          <Form.Item name="body" label="Body" rules={[{ required: true }]}>
            <Input.TextArea rows={4} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
