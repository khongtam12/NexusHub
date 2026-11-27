"use client";

import { Checkbox, InputNumber, Select } from "antd";
import { type DurationInput, type DurationUnit } from "@/features/dashboard/slas/utils/sla-duration";

export interface SlaTargetValue {
  enabled: boolean;
  input: DurationInput;
}

interface SlaTargetFieldProps {
  label: string;
  description: string;
  value: SlaTargetValue;
  onChange: (value: SlaTargetValue) => void;
  error?: boolean;
}

const UNIT_OPTIONS: Array<{ value: DurationUnit; label: string }> = [
  { value: "minutes", label: "minutes" },
  { value: "hours", label: "hours" },
  { value: "days", label: "days" },
];

/** Một mục tiêu SLA: bật/tắt và thời lượng (giá trị + đơn vị). */
export function SlaTargetField({ label, description, value, onChange, error = false }: SlaTargetFieldProps) {
  return (
    <div className="flex flex-col gap-2 rounded-lg border border-white/10 px-3 py-2.5 sm:flex-row sm:items-center sm:justify-between">
      <Checkbox checked={value.enabled} onChange={(e) => onChange({ ...value, enabled: e.target.checked })}>
        <div className="leading-tight">
          <div className="text-sm text-slate-100">{label}</div>
          <div className="text-xs text-slate-500">{description}</div>
        </div>
      </Checkbox>
      <div className="flex shrink-0 items-center gap-2">
        <InputNumber
          min={1}
          precision={0}
          disabled={!value.enabled}
          status={error ? "error" : undefined}
          value={value.input.value}
          onChange={(next) => onChange({ ...value, input: { ...value.input, value: typeof next === "number" ? next : 0 } })}
          className="w-24"
          aria-label={`${label}: duration`}
        />
        <Select
          disabled={!value.enabled}
          value={value.input.unit}
          onChange={(unit: DurationUnit) => onChange({ ...value, input: { ...value.input, unit } })}
          options={UNIT_OPTIONS}
          className="w-24"
          aria-label={`${label}: unit`}
        />
      </div>
    </div>
  );
}
