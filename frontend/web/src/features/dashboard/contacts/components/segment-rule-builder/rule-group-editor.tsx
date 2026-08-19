"use client";

import { Button, Radio } from "antd";
import { DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import type { AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import type { TagResponse } from "@/services/tag.service";
import type { SegmentRule } from "@/services/segment.service";
import type { SegmentFieldMeta } from "../../segment-field-registry";
import { RuleConditionEditor } from "./rule-condition-editor";

const MAX_NESTED_DEPTH = 2;

function isGroup(rule: SegmentRule): boolean {
  return rule.conditions !== undefined;
}

function emptyCondition(): SegmentRule {
  return { type: "FIELD" };
}

interface RuleGroupEditorProps {
  fieldRegistry: SegmentFieldMeta[];
  attributeDefs: AttributeDefinitionResponse[];
  tags: TagResponse[];
  rule: SegmentRule;
  onChange: (rule: SegmentRule) => void;
  depth: number;
}

export function RuleGroupEditor({
  fieldRegistry,
  attributeDefs,
  tags,
  rule,
  onChange,
  depth,
}: RuleGroupEditorProps) {
  const conditions = rule.conditions || [];

  const updateChild = (index: number, child: SegmentRule) => {
    const next = [...conditions];
    next[index] = child;
    onChange({ ...rule, conditions: next });
  };

  const removeChild = (index: number) => {
    onChange({ ...rule, conditions: conditions.filter((_, i) => i !== index) });
  };

  const addCondition = () => {
    onChange({ ...rule, conditions: [...conditions, emptyCondition()] });
  };

  const addGroup = () => {
    onChange({ ...rule, conditions: [...conditions, { operator: "AND", conditions: [emptyCondition()] }] });
  };

  return (
    <div className={depth > 0 ? "rounded-lg border border-white/10 bg-white/[0.03] p-3" : ""}>
      <div className="mb-2 flex items-center gap-2">
        <span className="text-xs text-slate-500">Khớp</span>
        <Radio.Group
          size="small"
          value={rule.operator || "AND"}
          onChange={(e) => onChange({ ...rule, operator: e.target.value })}
          optionType="button"
          options={[
            { label: "TẤT CẢ (AND)", value: "AND" },
            { label: "BẤT KỲ (OR)", value: "OR" },
          ]}
        />
      </div>

      <div className="space-y-2">
        {conditions.map((child, index) =>
          isGroup(child) ? (
            <div key={index} className="flex items-start gap-2">
              <div className="flex-1">
                <RuleGroupEditor
                  fieldRegistry={fieldRegistry}
                  attributeDefs={attributeDefs}
                  tags={tags}
                  rule={child}
                  onChange={(next) => updateChild(index, next)}
                  depth={depth + 1}
                />
              </div>
              <Button type="text" danger size="small" icon={<DeleteOutlined />} onClick={() => removeChild(index)} />
            </div>
          ) : (
            <RuleConditionEditor
              key={index}
              fieldRegistry={fieldRegistry}
              attributeDefs={attributeDefs}
              tags={tags}
              rule={child}
              onChange={(next) => updateChild(index, next)}
              onRemove={() => removeChild(index)}
            />
          )
        )}
        {conditions.length === 0 && <p className="text-xs text-slate-500">Chưa có điều kiện nào.</p>}
      </div>

      <div className="mt-2 flex gap-2">
        <Button size="small" icon={<PlusOutlined />} onClick={addCondition}>
          Thêm điều kiện
        </Button>
        {depth < MAX_NESTED_DEPTH && (
          <Button size="small" icon={<PlusOutlined />} onClick={addGroup}>
            Thêm nhóm con
          </Button>
        )}
      </div>
    </div>
  );
}
