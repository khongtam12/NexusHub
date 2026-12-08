"use client";

import { Button, Select } from "antd";
import { DeleteOutlined } from "@ant-design/icons";
import type { AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import type { TagResponse } from "@/services/tag.service";
import type { SegmentRule } from "@/services/segment.service";
import {
  ATTRIBUTE_COMPARATORS,
  ATTRIBUTE_RANGE_COMPARATORS,
  FIELD_COMPARATOR_LABELS,
  type SegmentFieldMeta,
} from "../../segment-field-registry";
import { AttributeValueInput, FieldValueInput, TagConditionSelect } from "./rule-value-inputs";

type LeafType = NonNullable<SegmentRule["type"]>;

interface RuleConditionEditorProps {
  fieldRegistry: SegmentFieldMeta[];
  attributeDefs: AttributeDefinitionResponse[];
  tags: TagResponse[];
  rule: SegmentRule;
  onChange: (rule: SegmentRule) => void;
  onRemove: () => void;
}

export function RuleConditionEditor({
  fieldRegistry,
  attributeDefs,
  tags,
  rule,
  onChange,
  onRemove,
}: RuleConditionEditorProps) {
  const leafType: LeafType = rule.type || "FIELD";

  const handleTypeChange = (type: LeafType) => {
    onChange({ type });
  };

  const fieldMeta = fieldRegistry.find((f) => f.key === rule.field);
  const attributeDef = attributeDefs.find((d) => d.key === rule.key);
  const attributeComparatorOptions =
    attributeDef && (attributeDef.dataType === "NUMBER" || attributeDef.dataType === "DATE")
      ? [...ATTRIBUTE_COMPARATORS, ...ATTRIBUTE_RANGE_COMPARATORS]
      : ATTRIBUTE_COMPARATORS;

  return (
    <div className="flex flex-wrap items-center gap-2 rounded-lg border border-white/8 bg-white/[0.02] p-2">
      <Select
        size="small"
        style={{ width: 110 }}
        value={leafType}
        onChange={handleTypeChange}
        options={[
          { value: "FIELD", label: "Field" },
          { value: "ATTRIBUTE", label: "Attribute" },
          { value: "TAG", label: "Tag" },
        ]}
      />

      {leafType === "FIELD" && (
        <>
          <Select
            size="small"
            style={{ width: 150 }}
            placeholder="Select field"
            value={rule.field}
            onChange={(key) => {
              const nextMeta = fieldRegistry.find((f) => f.key === key);
              // A Switch shows "off" for undefined, so store false to keep the rule and the screen in sync.
              const value = nextMeta?.valueKind === "boolean" ? false : undefined;
              onChange({ type: "FIELD", field: key, comparator: nextMeta?.comparators[0], value });
            }}
            options={fieldRegistry.map((f) => ({ value: f.key, label: f.label }))}
          />
          {fieldMeta && (
            <>
              <Select
                size="small"
                style={{ width: 100 }}
                value={rule.comparator}
                onChange={(comparator) => onChange({ ...rule, comparator })}
                options={fieldMeta.comparators.map((c) => ({ value: c, label: FIELD_COMPARATOR_LABELS[c] || c }))}
              />
              <FieldValueInput meta={fieldMeta} value={rule.value} onChange={(value) => onChange({ ...rule, value })} />
            </>
          )}
        </>
      )}

      {leafType === "ATTRIBUTE" && (
        <>
          <Select
            size="small"
            style={{ width: 150 }}
            placeholder="Select attribute"
            value={rule.key}
            onChange={(key) => {
              const nextDef = attributeDefs.find((d) => d.key === key);
              const value = nextDef?.dataType === "BOOLEAN" ? false : undefined;
              onChange({ type: "ATTRIBUTE", key, comparator: "EQUALS", value });
            }}
            options={attributeDefs.map((d) => ({ value: d.key, label: d.label }))}
          />
          {attributeDef && (
            <>
              <Select
                size="small"
                style={{ width: 130 }}
                value={rule.comparator}
                onChange={(comparator) => onChange({ ...rule, comparator })}
                options={attributeComparatorOptions}
              />
              {rule.comparator !== "IS_SET" && rule.comparator !== "IS_NOT_SET" && (
                <AttributeValueInput
                  dataType={attributeDef.dataType}
                  value={rule.value}
                  onChange={(value) => onChange({ ...rule, value })}
                />
              )}
            </>
          )}
        </>
      )}

      {leafType === "TAG" && (
        <TagConditionSelect tags={tags} value={rule.tagId} onChange={(tagId) => onChange({ type: "TAG", tagId })} />
      )}

      <Button type="text" danger size="small" icon={<DeleteOutlined />} onClick={onRemove} className="ml-auto" />
    </div>
  );
}
