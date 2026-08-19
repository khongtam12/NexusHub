"use client";

import { useEffect, useState } from "react";
import { Button, DatePicker, Empty, Form, Input, InputNumber, Switch } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import { toast } from "@/components/ui/toast";
import type { AttributeValue } from "@/services/contact.service";
import {
  attributeDefinitionService,
  type AttributeDefinitionResponse,
  type TaxonomyEntityType,
} from "@/services/attribute-definition.service";

interface EntityAttributesTabProps {
  entityType: TaxonomyEntityType;
  entityId: string;
  values: Record<string, AttributeValue>;
  updateAttributes: (id: string, attributes: Record<string, AttributeValue>) => Promise<unknown>;
  onSaved: () => void;
}

/**
 * Dung chung cho ca Contact va Company - logic validate/render theo dataType
 * hoan toan giong nhau, chi khac nguon dinh nghia (entityType) va API ghi
 * gia tri (updateAttributes truyen vao). Khop dung tinh than "tag/attribute
 * dung chung, khong phu thuoc rieng contact-service" da ap dung o backend.
 */
export function EntityAttributesTab({
  entityType,
  entityId,
  values,
  updateAttributes,
  onSaved,
}: EntityAttributesTabProps) {
  const [definitions, setDefinitions] = useState<AttributeDefinitionResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [form] = Form.useForm();

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    attributeDefinitionService
      .listAttributeDefinitions(entityType)
      .then((data) => {
        if (cancelled) return;
        setDefinitions(data);
        const initial: Record<string, unknown> = {};
        for (const def of data) {
          const raw = values[def.key];
          if (def.dataType === "DATE" && typeof raw === "string" && raw) {
            initial[def.key] = dayjs(raw, "YYYY-MM-DD");
          } else {
            initial[def.key] = raw ?? undefined;
          }
        }
        form.setFieldsValue(initial);
      })
      .catch((err) => {
        console.error("Failed to load attribute definitions", err);
        toast.error("Không tải được danh sách attribute");
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [entityType, entityId]);

  const handleSave = async (formValues: Record<string, unknown>) => {
    const payload: Record<string, AttributeValue> = {};
    for (const def of definitions) {
      const raw = formValues[def.key];
      if (def.dataType === "DATE") {
        payload[def.key] = raw ? (raw as Dayjs).format("YYYY-MM-DD") : null;
      } else {
        payload[def.key] = (raw === undefined ? null : raw) as AttributeValue;
      }
    }
    try {
      setIsSaving(true);
      await updateAttributes(entityId, payload);
      toast.success("Đã lưu attribute");
      onSaved();
    } catch (err) {
      console.error("Failed to save attributes", err);
      toast.error("Không lưu được attribute");
    } finally {
      setIsSaving(false);
    }
  };

  // Luon mount <Form> (khong early-return truoc no) du dang loading/rong -
  // useForm() da tao instance ngay tu dau, early-return truoc Form se khien
  // antd canh bao "Instance created by useForm is not connected to any Form element".
  return (
    <Form form={form} layout="vertical" onFinish={handleSave}>
      {isLoading ? (
        <div className="py-8 text-center text-sm text-slate-500">Đang tải...</div>
      ) : definitions.length === 0 ? (
        <Empty
          description={`Chưa có attribute nào cho ${entityType === "CONTACT" ? "Contact" : "Company"}`}
          image={Empty.PRESENTED_IMAGE_SIMPLE}
        />
      ) : (
        <>
          {definitions.map((def) => (
            <Form.Item
              key={def.key}
              name={def.key}
              label={def.label}
              valuePropName={def.dataType === "BOOLEAN" ? "checked" : "value"}
            >
              {def.dataType === "STRING" && <Input />}
              {def.dataType === "NUMBER" && <InputNumber className="w-full" />}
              {def.dataType === "BOOLEAN" && <Switch />}
              {def.dataType === "DATE" && <DatePicker className="w-full" format="YYYY-MM-DD" />}
            </Form.Item>
          ))}
          <Button type="primary" htmlType="submit" loading={isSaving}>
            Lưu attribute
          </Button>
        </>
      )}
    </Form>
  );
}
