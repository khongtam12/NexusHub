import { useId } from "react";
import { Select } from "antd";
import type { AuthorityLevel } from "@/services/knowledge-content.service";

export const AUTHORITY_LABELS: Record<AuthorityLevel, string> = {
  PRODUCT_DOC: "Product doc",
  FAQ: "FAQ",
  OFFICIAL_POLICY: "Official policy",
  AGENT_TRANSCRIPT: "Agent transcript",
  EXTERNAL_CONTRIBUTED: "External contribution",
};

const options = Object.entries(AUTHORITY_LABELS).map(([value, label]) => ({ value: value as AuthorityLevel, label }));
const hints: Record<AuthorityLevel, string> = {
  PRODUCT_DOC: "Use headings for features, pricing, and setup. Give each table column a label.",
  FAQ: "Keep each question with its answer. Use Write FAQ pairs in the editor.",
  OFFICIAL_POLICY: "Use a heading for each rule. Keep its conditions and exceptions together.",
  AGENT_TRANSCRIPT: "Content from support conversations.",
  EXTERNAL_CONTRIBUTED: "Content from an external source.",
};

export function KnowledgeAuthorityField({
  value,
  disabled,
  variant = "select",
  label = "Document type",
  onChange,
}: {
  value?: AuthorityLevel;
  disabled?: boolean;
  variant?: "select" | "chips";
  label?: string;
  onChange: (value: AuthorityLevel) => void;
}) {
  const id = useId();

  if (variant === "chips") {
    return (
      <div className="space-y-2">
        <span className="block text-xs font-medium text-slate-300">{label}</span>
        <div className="flex flex-wrap gap-2" role="radiogroup" aria-label={label}>
          {options.map((opt) => {
            const selected = value === opt.value;
            return (
              <button
                key={opt.value}
                type="button"
                role="radio"
                aria-checked={selected}
                disabled={disabled}
                onClick={() => onChange(opt.value)}
                className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition cursor-pointer disabled:opacity-50 ${
                  selected
                    ? "border-orange-500/60 bg-orange-500/15 text-orange-300"
                    : "border-white/10 bg-white/[0.03] text-slate-300 hover:border-white/25 hover:text-white"
                }`}
              >
                {opt.label}
              </button>
            );
          })}
        </div>
        <p id={`${id}-hint`} className="text-xs text-slate-400">
          {value
            ? hints[value]
            : "Select a document type so Fin AI and Copilot know how to prioritize and structure this content."}
        </p>
      </div>
    );
  }

  return (
    <div className="flex flex-wrap items-end gap-x-4 gap-y-2">
      <div className="w-full sm:w-48">
        <label htmlFor={id} className="mb-1 block text-xs font-medium text-slate-300">
          {label}
        </label>
        <Select<AuthorityLevel>
          id={id}
          aria-describedby={`${id}-hint`}
          className="w-full"
          placeholder="Select document type"
          options={options}
          value={value}
          disabled={disabled}
          onChange={onChange}
        />
      </div>
      <p id={`${id}-hint`} className="pb-1 text-xs text-slate-400">
        {value ? hints[value] : "Choose a document type before creating your draft."}
      </p>
    </div>
  );
}
