"use client";

import type { SelectOption } from "./types";

interface RadioCardProps<T extends string> {
  option: SelectOption<T>;
  selected: T;
  onSelect: (v: T) => void;
}

/**
 * Generic radio-style selection card.
 * Works with any string union type — Scope, Trigger, SendPolicy, etc.
 */
export function RadioCard<T extends string>({
  option,
  selected,
  onSelect,
}: RadioCardProps<T>) {
  const active = selected === option.value;

  return (
    <button
      type="button"
      onClick={() => onSelect(option.value)}
      className={[
        "w-full flex items-start gap-3 rounded-xl border px-4 py-3 text-left transition-all duration-150",
        active
          ? "border-[#F48A5B]/50 bg-[#F48A5B]/8 shadow-[0_0_0_1px_rgba(244,138,91,0.25)]"
          : "border-[#2E3140] bg-[#1A1D28] hover:border-[#3E4255] hover:bg-[#1E2130]",
      ].join(" ")}
    >
      {/* Radio indicator dot */}
      <span
        className={[
          "mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full border-2 transition-colors",
          active
            ? "border-[#F48A5B] bg-[#F48A5B]"
            : "border-[#3E4255] bg-transparent",
        ].join(" ")}
      >
        {active && <span className="h-1.5 w-1.5 rounded-full bg-white" />}
      </span>

      {/* Label + description */}
      <div className="min-w-0">
        <p
          className={`text-[13px] font-semibold leading-tight ${
            active ? "text-white" : "text-[#C8CAD4]"
          }`}
        >
          {option.label}
        </p>
        <p className="text-[11px] text-[#7A7D8E] leading-snug mt-0.5">
          {option.desc}
        </p>
      </div>
    </button>
  );
}
