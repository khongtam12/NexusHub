"use client";

import { Button, Dropdown, Select } from "antd";
import { DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import type { MacroAction, MacroActionType } from "@/services/macro.service";
import { teammateAgentId, useMacroLookups } from "@/features/dashboard/macros/hooks/use-macro-lookups";
import { teamInboxOptions } from "../team-inbox-options";

/** Khớp với MacroService (conversation-service). */
export const MAX_MACRO_ACTIONS = 10;

const ACTION_LABELS: Record<MacroActionType, string> = {
  ADD_TAG: "Add tag",
  ASSIGN_TEAM_INBOX: "Move to team inbox",
  ASSIGN_TEAMMATE: "Assign to teammate",
  SET_STATUS: "Resolve conversation",
};

const SINGLE_USE: MacroActionType[] = ["ASSIGN_TEAM_INBOX", "ASSIGN_TEAMMATE", "SET_STATUS"];
const UNASSIGN = "__unassign__";

function defaultParams(type: MacroActionType): Record<string, string> {
  return type === "SET_STATUS" ? { status: "RESOLVED" } : {};
}

/** Action thiếu giá trị bắt buộc (dùng để chặn lưu). */
export function isIncompleteAction(action: MacroAction): boolean {
  if (action.type === "ADD_TAG") return !action.params.tagId;
  if (action.type === "ASSIGN_TEAM_INBOX") return !action.params.inboxId;
  return false;
}

interface MacroActionEditorProps {
  value: MacroAction[];
  onChange: (actions: MacroAction[]) => void;
  /** Hiện lỗi ở các action còn thiếu giá trị. */
  showErrors?: boolean;
}

/** Danh sách action chạy sau khi agent gửi tin có dùng macro. */
export function MacroActionEditor({ value, onChange, showErrors = false }: MacroActionEditorProps) {
  const { teammates, teamInboxes, tags, loaded } = useMacroLookups();

  const usedSingle = new Set(value.filter((a) => SINGLE_USE.includes(a.type)).map((a) => a.type));
  const addable = (Object.keys(ACTION_LABELS) as MacroActionType[]).filter(
    (type) => type === "ADD_TAG" || !usedSingle.has(type),
  );
  const usedTagIds = new Set(value.filter((a) => a.type === "ADD_TAG").map((a) => a.params.tagId));

  const update = (index: number, params: Record<string, string>) =>
    onChange(value.map((action, i) => (i === index ? { ...action, params } : action)));
  const remove = (index: number) => onChange(value.filter((_, i) => i !== index));
  const add = (type: MacroActionType) => onChange([...value, { type, params: defaultParams(type) }]);

  const renderParam = (action: MacroAction, index: number) => {
    const status = showErrors && isIncompleteAction(action) ? "error" : undefined;
    switch (action.type) {
      case "ADD_TAG":
        return (
          <Select
            className="flex-1"
            status={status}
            showSearch
            loading={!loaded}
            placeholder="Select tag"
            optionFilterProp="label"
            value={action.params.tagId || undefined}
            onChange={(tagId: string) => update(index, { tagId })}
            options={tags.map((tag) => ({
              value: tag.id,
              label: tag.name,
              disabled: usedTagIds.has(tag.id) && tag.id !== action.params.tagId,
            }))}
          />
        );
      case "ASSIGN_TEAM_INBOX":
        return (
          <Select
            className="flex-1"
            status={status}
            showSearch
            loading={!loaded}
            placeholder="Select team inbox"
            optionFilterProp="label"
            value={action.params.inboxId || undefined}
            onChange={(inboxId: string) => update(index, { inboxId })}
            options={teamInboxOptions(teamInboxes, loaded ? [action.params.inboxId] : [])}
          />
        );
      case "ASSIGN_TEAMMATE":
        return (
          <Select
            className="flex-1"
            showSearch
            loading={!loaded}
            optionFilterProp="label"
            value={action.params.agentId || UNASSIGN}
            onChange={(agentId: string) => update(index, agentId === UNASSIGN ? {} : { agentId })}
            options={[
              { value: UNASSIGN, label: "Unassign" },
              ...teammates.map((t) => ({ value: teammateAgentId(t), label: t.name || t.email })),
            ]}
          />
        );
      case "SET_STATUS":
        return <span className="flex-1 text-sm text-slate-400">Set conversation status to Resolved</span>;
    }
  };

  return (
    <div className="space-y-2">
      {value.length === 0 && (
        <div className="text-xs text-slate-500">No actions added. This macro will only insert the reply text.</div>
      )}

      {value.map((action, index) => (
        <div key={`${action.type}-${index}`} className="flex items-center gap-2">
          <span className="w-40 shrink-0 text-sm text-slate-300">{ACTION_LABELS[action.type]}</span>
          {renderParam(action, index)}
          <Button type="text" danger icon={<DeleteOutlined />} onClick={() => remove(index)} aria-label="Remove action" />
        </div>
      ))}

      <Dropdown
        trigger={["click"]}
        disabled={value.length >= MAX_MACRO_ACTIONS || addable.length === 0}
        menu={{
          items: addable.map((type) => ({ key: type, label: ACTION_LABELS[type] })),
          onClick: ({ key }) => add(key as MacroActionType),
        }}
      >
        <Button size="small" icon={<PlusOutlined />}>
          Add action
        </Button>
      </Dropdown>
    </div>
  );
}
