"use client";

import { Input, InputNumber, Select } from "antd";
import type { TicketFieldDefinition, TicketFieldValue } from "@/services/ticket.service";
import { TICKET_LIMITS } from "../utils/ticket-labels";

interface TicketFieldInputProps {
  field: TicketFieldDefinition;
  value?: TicketFieldValue | null;
  onChange?: (value: TicketFieldValue | null) => void;
  size?: "small" | "middle";
}

/** Ô nhập giá trị cho một trường tuỳ chỉnh, theo kiểu của trường (dùng trong Form.Item). */
export function TicketFieldInput({ field, value, onChange, size = "middle" }: TicketFieldInputProps) {
  const label = field.label;
  switch (field.type) {
    case "NUMBER":
      return (
        <InputNumber
          size={size}
          className="w-full"
          value={typeof value === "number" ? value : null}
          onChange={(next) => onChange?.(typeof next === "number" ? next : null)}
          aria-label={label}
        />
      );
    case "SELECT":
      return (
        <Select
          size={size}
          allowClear
          placeholder="Chọn"
          value={typeof value === "string" ? value : undefined}
          onChange={(next?: string) => onChange?.(next ?? null)}
          options={field.options.map((option) => ({ value: option, label: option }))}
          aria-label={label}
        />
      );
    case "DATE":
      return (
        <Input
          size={size}
          type="date"
          value={typeof value === "string" ? value : ""}
          onChange={(e) => onChange?.(e.target.value || null)}
          aria-label={label}
        />
      );
    case "BOOLEAN":
      return (
        <Select
          size={size}
          allowClear
          placeholder="Chọn"
          value={typeof value === "boolean" ? String(value) : undefined}
          onChange={(next?: string) => onChange?.(next === undefined ? null : next === "true")}
          options={[
            { value: "true", label: "Có" },
            { value: "false", label: "Không" },
          ]}
          aria-label={label}
        />
      );
    default:
      return (
        <Input
          size={size}
          value={typeof value === "string" ? value : ""}
          maxLength={TICKET_LIMITS.textValue}
          onChange={(e) => onChange?.(e.target.value)}
          aria-label={label}
        />
      );
  }
}

/** Bỏ giá trị rỗng trước khi gửi (backend coi rỗng là chưa điền). */
export function cleanFieldValues(values: Record<string, TicketFieldValue | null | undefined>): Record<string, TicketFieldValue> {
  const result: Record<string, TicketFieldValue> = {};
  for (const [key, value] of Object.entries(values ?? {})) {
    if (value === null || value === undefined) continue;
    if (typeof value === "string" && value.trim() === "") continue;
    result[key] = typeof value === "string" ? value.trim() : value;
  }
  return result;
}
