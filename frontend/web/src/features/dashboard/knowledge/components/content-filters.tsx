"use client";

import { useEffect, useRef, useState } from "react";
import { KNOWLEDGE_LOCALES } from "../constants/locales";

interface DropdownOption {
  value: string;
  label: string;
}

function FilterDropdown({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: DropdownOption[];
  onChange: (val: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleOutsideClick = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  const selectedLabel = options.find((o) => o.value === value)?.label ?? "Any";

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className={`flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition ${
          value !== "ANY"
            ? "border-orange-500/40 bg-orange-500/10 text-orange-300"
            : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
        }`}
      >
        <span>
          {label} is {selectedLabel}
        </span>
        <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-500">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute left-0 top-full z-50 mt-1.5 min-w-[160px] rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl backdrop-blur-xl">
          {options.map((opt) => {
            const isSelected = value === opt.value;
            return (
              <button
                key={opt.value}
                type="button"
                onClick={() => {
                  onChange(opt.value);
                  setOpen(false);
                }}
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                  isSelected ? "bg-white/10 text-white" : "text-slate-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span>{opt.label}</span>
                {isSelected && <span className="font-bold text-orange-400">✓</span>}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

export interface ContentFiltersValue {
  search: string;
  type: string; // "ANY" | ContentType
  status: string; // "ANY" | ContentStatus
  finEnabled: string; // "ANY" | "true" | "false"
  // F5 (knowledge-f5-completion-plan-v0.1.md §3 D7) -- F2 lọc 2 field này
  // âm thầm qua URL, không phơi dropdown. F5 phơi ra thật, cùng khuôn
  // chuỗi "ANY"/"true"/"false" như finEnabled.
  copilotEnabled: string;
  helpcenterEnabled: string;
  locale: string; // "ANY" | ISO 639-1 code from KNOWLEDGE_LOCALES
  // Giai đoạn E5 (knowledge-w1-master-execution-plan-v1.0.md, nối C4/N12) --
  // "ANY" | ReviewStatus. Dựng view "Cần duyệt" cho content import từ
  // source, kể cả sau khi auto-publish (Giai đoạn G) đã đưa nó lên
  // PUBLISHED thẳng.
  reviewStatus: string;
  // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D2) -- "ANY" |
  // ConnectorKind. Chỉ áp dụng cho bucket Documents (content import) --
  // bucket Articles (viết tay) luôn connectorKind=null nên lọc theo giá trị
  // khác "ANY" ở đó sẽ ra rỗng, đúng ý nghĩa "không phải nguồn này".
  connectorKind: string;
}

export const DEFAULT_CONTENT_FILTERS: ContentFiltersValue = {
  search: "",
  type: "ANY",
  status: "ANY",
  finEnabled: "ANY",
  copilotEnabled: "ANY",
  helpcenterEnabled: "ANY",
  locale: "ANY",
  reviewStatus: "ANY",
  connectorKind: "ANY",
};

interface ContentFiltersProps {
  value: ContentFiltersValue;
  onChange: (next: ContentFiltersValue) => void;
}

export function ContentFilters({ value, onChange }: ContentFiltersProps) {
  const [searchInput, setSearchInput] = useState(value.search);

  useEffect(() => {
    setSearchInput(value.search);
  }, [value.search]);

  useEffect(() => {
    const timer = setTimeout(() => {
      if (searchInput !== value.search) {
        onChange({ ...value, search: searchInput });
      }
    }, 300);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchInput]);

  return (
    <div className="flex flex-wrap items-center gap-2">
      <div className="relative">
        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
          <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
          </svg>
        </span>
        <input
          type="text"
          placeholder="Search content"
          value={searchInput}
          onChange={(e) => setSearchInput(e.target.value)}
          className="h-9 w-72 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
        />
      </div>

      <FilterDropdown
        label="Type"
        value={value.type}
        onChange={(type) => onChange({ ...value, type })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "PUBLIC_ARTICLE", label: "Public article" },
          { value: "INTERNAL_ARTICLE", label: "Internal article" },
          { value: "SNIPPET", label: "Snippet" },
        ]}
      />

      <FilterDropdown
        label="Source"
        value={value.connectorKind}
        onChange={(connectorKind) => onChange({ ...value, connectorKind })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "WEBSITE_CRAWL", label: "Website" },
          { value: "PDF_UPLOAD", label: "PDF" },
          { value: "GITHUB", label: "GitHub" },
        ]}
      />

      <FilterDropdown
        label="Status"
        value={value.status}
        onChange={(status) => onChange({ ...value, status })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "DRAFT", label: "Draft" },
          { value: "PUBLISHED", label: "Published" },
          { value: "ARCHIVED", label: "Archived" },
        ]}
      />

      <FilterDropdown
        label="Fin AI"
        value={value.finEnabled}
        onChange={(finEnabled) => onChange({ ...value, finEnabled })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "true", label: "Enabled" },
          { value: "false", label: "Disabled" },
        ]}
      />

      <FilterDropdown
        label="Copilot"
        value={value.copilotEnabled}
        onChange={(copilotEnabled) => onChange({ ...value, copilotEnabled })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "true", label: "Enabled" },
          { value: "false", label: "Disabled" },
        ]}
      />

      <FilterDropdown
        label="Help Center"
        value={value.helpcenterEnabled}
        onChange={(helpcenterEnabled) => onChange({ ...value, helpcenterEnabled })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "true", label: "Enabled" },
          { value: "false", label: "Disabled" },
        ]}
      />

      <FilterDropdown
        label="Locale"
        value={value.locale}
        onChange={(locale) => onChange({ ...value, locale })}
        options={[{ value: "ANY", label: "Any" }, ...KNOWLEDGE_LOCALES]}
      />

      <FilterDropdown
        label="Review"
        value={value.reviewStatus}
        onChange={(reviewStatus) => onChange({ ...value, reviewStatus })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "PENDING_REVIEW", label: "Needs review" },
          { value: "APPROVED", label: "Approved" },
          { value: "NONE", label: "Not applicable" },
        ]}
      />
    </div>
  );
}
