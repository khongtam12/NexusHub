"use client";

import { useState } from "react";
import { DatePicker, InputNumber, Segmented, Select } from "antd";
import dayjs from "dayjs";

interface RelativeDateInputProps {
  value?: string | null;
  onChange: (value: string) => void;
}

/**
 * Produces a value matching the "NOW" / "NOW-{n}d" / "NOW-{n}h" syntax that
 * SegmentQueryBuilder on the backend understands - or an absolute ISO
 * datetime string if "Specific date" is selected.
 */
export function RelativeDateInput({ value, onChange }: RelativeDateInputProps) {
  const relativeMatch = value?.match(/^NOW(?:-(\d+)([dh]))?$/);
  const [mode, setMode] = useState<"relative" | "exact">(relativeMatch ? "relative" : "exact");
  const [amount, setAmount] = useState<number>(relativeMatch?.[1] ? Number(relativeMatch[1]) : 30);
  const [unit, setUnit] = useState<"d" | "h">((relativeMatch?.[2] as "d" | "h") || "d");

  const emitRelative = (nextAmount: number, nextUnit: "d" | "h") => {
    onChange(nextAmount === 0 ? "NOW" : `NOW-${nextAmount}${nextUnit}`);
  };

  const handleModeChange = (nextMode: string) => {
    const typedMode = nextMode as "relative" | "exact";
    setMode(typedMode);
    if (typedMode === "relative") {
      emitRelative(amount, unit);
    } else {
      onChange(dayjs().format("YYYY-MM-DDTHH:mm:ss"));
    }
  };

  return (
    <div className="flex items-center gap-1.5">
      <Segmented
        size="small"
        value={mode}
        onChange={handleModeChange}
        options={[
          { label: "Relative", value: "relative" },
          { label: "Specific date", value: "exact" },
        ]}
      />
      {mode === "relative" ? (
        <>
          <InputNumber
            size="small"
            min={0}
            style={{ width: 64 }}
            value={amount}
            onChange={(v) => {
              const next = v ?? 0;
              setAmount(next);
              emitRelative(next, unit);
            }}
          />
          <Select
            size="small"
            style={{ width: 76 }}
            value={unit}
            onChange={(nextUnit) => {
              setUnit(nextUnit);
              emitRelative(amount, nextUnit);
            }}
            options={[
              { value: "d", label: "days ago" },
              { value: "h", label: "hours ago" },
            ]}
          />
        </>
      ) : (
        <DatePicker
          size="small"
          showTime
          value={value && mode === "exact" ? dayjs(value) : undefined}
          onChange={(d) => onChange(d ? d.format("YYYY-MM-DDTHH:mm:ss") : "")}
        />
      )}
    </div>
  );
}
