"use client";

import { Button, Checkbox, Popover } from "antd";
import { DownOutlined, MenuOutlined } from "@ant-design/icons";

export interface ColumnOption {
  key: string;
  label: string;
}

interface ColumnPickerProps {
  options: ColumnOption[];
  visibleKeys: string[];
  onChange: (keys: string[]) => void;
}

export function ColumnPicker({ options, visibleKeys, onChange }: ColumnPickerProps) {
  const toggle = (key: string) => {
    if (visibleKeys.includes(key)) onChange(visibleKeys.filter((k) => k !== key));
    else onChange([...visibleKeys, key]);
  };

  return (
    <Popover
      trigger="click"
      placement="bottomRight"
      content={
        <div className="w-64">
          <div className="mb-1 px-2 text-xs font-bold uppercase tracking-wider text-slate-500">
            Displayed columns
          </div>
          <div className="max-h-80 overflow-y-auto">
            {options.map((opt) => (
              <label
                key={opt.key}
                className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm text-slate-200 hover:bg-white/5"
              >
                <Checkbox checked={visibleKeys.includes(opt.key)} onChange={() => toggle(opt.key)} />
                {opt.label}
              </label>
            ))}
          </div>
        </div>
      }
    >
      <Button icon={<MenuOutlined />}>
        Columns <DownOutlined className="text-[10px]" />
      </Button>
    </Popover>
  );
}
