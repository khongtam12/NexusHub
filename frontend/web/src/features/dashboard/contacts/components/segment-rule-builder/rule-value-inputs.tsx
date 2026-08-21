"use client";

import { DatePicker, Input, InputNumber, Select, Switch } from "antd";
import dayjs from "dayjs";
import type { AttributeDataType } from "@/services/attribute-definition.service";
import type { TagResponse } from "@/services/tag.service";
import type { SegmentFieldMeta } from "../../segment-field-registry";
import { RelativeDateInput } from "./relative-date-input";

type RuleValue = string | number | boolean | null | undefined;

export function FieldValueInput({
  meta,
  value,
  onChange,
}: {
  meta: SegmentFieldMeta;
  value: RuleValue;
  onChange: (value: RuleValue) => void;
}) {
  if (meta.valueKind === "enum") {
    return (
      <Select size="small" style={{ width: 140 }} value={value as string} onChange={onChange} options={meta.options} />
    );
  }
  if (meta.valueKind === "boolean") {
    return <Switch checked={!!value} onChange={onChange} />;
  }
  if (meta.valueKind === "number") {
    return <InputNumber size="small" value={value as number} onChange={(v) => onChange(v ?? null)} />;
  }
  if (meta.valueKind === "date") {
    return <RelativeDateInput value={value as string} onChange={onChange} />;
  }
  return (
    <Input
      size="small"
      style={{ width: 160 }}
      value={(value as string) || ""}
      onChange={(e) => onChange(e.target.value)}
    />
  );
}

export function AttributeValueInput({
  dataType,
  value,
  onChange,
}: {
  dataType: AttributeDataType;
  value: RuleValue;
  onChange: (value: RuleValue) => void;
}) {
  if (dataType === "NUMBER") {
    return <InputNumber size="small" value={value as number} onChange={(v) => onChange(v ?? null)} />;
  }
  if (dataType === "BOOLEAN") {
    return <Switch checked={!!value} onChange={onChange} />;
  }
  if (dataType === "DATE") {
    return (
      <DatePicker
        size="small"
        format="YYYY-MM-DD"
        value={value ? dayjs(value as string, "YYYY-MM-DD") : undefined}
        onChange={(d) => onChange(d ? d.format("YYYY-MM-DD") : "")}
      />
    );
  }
  return (
    <Input
      size="small"
      style={{ width: 160 }}
      value={(value as string) || ""}
      onChange={(e) => onChange(e.target.value)}
    />
  );
}

export function TagConditionSelect({
  tags,
  value,
  onChange,
}: {
  tags: TagResponse[];
  value?: string;
  onChange: (tagId: string) => void;
}) {
  return (
    <Select
      size="small"
      style={{ width: 180 }}
      placeholder="Select tag"
      value={value}
      onChange={onChange}
      options={tags.map((tag) => ({ value: tag.id, label: tag.name }))}
    />
  );
}
