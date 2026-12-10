"use client";

import { useEffect, useRef, useState } from "react";
import { Select, Tag } from "antd";
import {
  CheckOutlined,
  DownOutlined,
  FilterOutlined,
  SearchOutlined,
} from "@ant-design/icons";
import { KNOWLEDGE_LOCALE_UI_ENABLED, KNOWLEDGE_LOCALES } from "../constants/locales";
import { QUALITY_FLAGGED_FILTER } from "../lib/crawl-quality";
import { tagService, type TagResponse } from "@/services/tag.service";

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
        className={`flex h-9 items-center gap-1.5 rounded-xl border px-3 text-xs font-medium transition cursor-pointer ${
          value !== "ANY"
            ? "border-orange-500/40 bg-orange-500/10 text-orange-300"
            : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
        }`}
      >
        <span>
          {label}: {selectedLabel}
        </span>
        <DownOutlined
          className={`text-[10px] text-slate-500 transition-transform ${open ? "rotate-180" : ""}`}
        />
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
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-xs font-medium transition cursor-pointer ${
                  isSelected
                    ? "bg-white/10 text-white"
                    : "text-slate-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span>{opt.label}</span>
                {isSelected && (
                  <CheckOutlined className="text-[11px] text-orange-400" />
                )}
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
  type: string;
  status: string;
  finEnabled: string;
  copilotEnabled: string;
  helpcenterEnabled: string;
  locale: string;
  reviewStatus: string;
  connectorKind: string;
  /** Empty means any tag (no tag filter). */
  tagIds: string[];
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
  tagIds: [],
};

interface ContentFiltersProps {
  value: ContentFiltersValue;
  onChange: (next: ContentFiltersValue) => void;
  hideStatus?: boolean;
}

export function ContentFilters({ value, onChange, hideStatus = false }: ContentFiltersProps) {
  const [searchInput, setSearchInput] = useState(value.search);
  const [moreOpen, setMoreOpen] = useState(false);
  const moreRef = useRef<HTMLDivElement>(null);
  const [tags, setTags] = useState<TagResponse[] | null>(null);

  useEffect(() => {
    let cancelled = false;
    tagService
      .listTags("KNOWLEDGE_CONTENT")
      .then((list) => {
        if (!cancelled) setTags(list);
      })
      .catch((err) => console.error("Failed to load knowledge tags", err));
    return () => {
      cancelled = true;
    };
  }, []);

  // Tags picked earlier (or kept in a saved view / ?tagId= link) may have been deleted since.
  useEffect(() => {
    if (!tags) return;
    const known = value.tagIds.filter((id) => tags.some((t) => t.id === id));
    if (known.length !== value.tagIds.length) {
      onChange({ ...value, tagIds: known });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tags, value.tagIds]);

  const tagColor = (id: string) => tags?.find((t) => t.id === id)?.color || undefined;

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
  }, [searchInput]);

  useEffect(() => {
    const handleOutsideClick = (e: MouseEvent) => {
      if (moreRef.current && !moreRef.current.contains(e.target as Node)) {
        setMoreOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  const secondaryCount = [
    value.finEnabled,
    value.copilotEnabled,
    value.helpcenterEnabled,
    KNOWLEDGE_LOCALE_UI_ENABLED ? value.locale : "ANY",
    value.reviewStatus,
  ].filter((v) => v !== "ANY").length;

  const clearSecondary = () => {
    onChange({
      ...value,
      finEnabled: "ANY",
      copilotEnabled: "ANY",
      helpcenterEnabled: "ANY",
      locale: "ANY",
      reviewStatus: "ANY",
    });
  };

  return (
    <div className="flex flex-wrap items-center gap-2">
      <div className="relative">
        <SearchOutlined className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-[13px] text-slate-500" />
        <input
          type="text"
          placeholder="Search content..."
          value={searchInput}
          onChange={(e) => setSearchInput(e.target.value)}
          className="h-9 w-64 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-xs text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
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

      {!hideStatus && (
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
      )}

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

      {/* Several tags match content carrying any of them. */}
      <Select
        mode="multiple"
        allowClear
        showSearch
        optionFilterProp="label"
        maxTagCount="responsive"
        placeholder={tags !== null && tags.length === 0 ? "No content tags yet" : "Tag: Any"}
        disabled={tags !== null && tags.length === 0}
        loading={tags === null}
        value={value.tagIds}
        onChange={(tagIds: string[]) => onChange({ ...value, tagIds })}
        options={(tags ?? []).map((t) => ({ value: t.id, label: t.name }))}
        tagRender={({ label, value: tagId, closable, onClose }) => (
          <Tag color={tagColor(tagId)} closable={closable} onClose={onClose} className="me-1">
            {label}
          </Tag>
        )}
        notFoundContent="No matching tags"
        style={{ flex: "1 1 220px", minWidth: 220, maxWidth: 420 }}
      />

      <div ref={moreRef} className="relative">
        <button
          type="button"
          onClick={() => setMoreOpen((open) => !open)}
          className={`flex h-9 items-center gap-1.5 rounded-xl border px-3 text-xs font-medium transition cursor-pointer ${
            secondaryCount > 0
              ? "border-orange-500/40 bg-orange-500/10 text-orange-300"
              : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
          }`}
        >
          <FilterOutlined className="text-[12px]" />
          <span>More filters</span>
          {secondaryCount > 0 && (
            <span className="ml-0.5 inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-orange-500/25 px-1 text-[10px] font-bold text-orange-300">
              {secondaryCount}
            </span>
          )}
        </button>

        {moreOpen && (
          <div className="absolute left-0 top-full z-50 mt-1.5 w-72 rounded-xl border border-white/10 bg-[#12131a] p-3.5 shadow-2xl backdrop-blur-xl space-y-3">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-white">
                Additional filters
              </span>
              {secondaryCount > 0 && (
                <button
                  type="button"
                  onClick={clearSecondary}
                  className="text-[11px] font-medium text-orange-400 hover:text-orange-300 cursor-pointer"
                >
                  Reset
                </button>
              )}
            </div>

            <div className="grid grid-cols-1 gap-2.5">
              <label className="block space-y-1">
                <span className="text-[11px] text-slate-400">Fin AI</span>
                <select
                  value={value.finEnabled}
                  onChange={(e) =>
                    onChange({ ...value, finEnabled: e.target.value })
                  }
                  className="w-full h-8 rounded-lg border border-slate-800 bg-[#090a0d] px-2.5 text-xs text-white outline-none focus:border-orange-500/50 cursor-pointer"
                >
                  <option value="ANY">Any</option>
                  <option value="true">Enabled</option>
                  <option value="false">Disabled</option>
                </select>
              </label>

              <label className="block space-y-1">
                <span className="text-[11px] text-slate-400">Copilot</span>
                <select
                  value={value.copilotEnabled}
                  onChange={(e) =>
                    onChange({ ...value, copilotEnabled: e.target.value })
                  }
                  className="w-full h-8 rounded-lg border border-slate-800 bg-[#090a0d] px-2.5 text-xs text-white outline-none focus:border-orange-500/50 cursor-pointer"
                >
                  <option value="ANY">Any</option>
                  <option value="true">Enabled</option>
                  <option value="false">Disabled</option>
                </select>
              </label>

              <label className="block space-y-1">
                <span className="text-[11px] text-slate-400">Help Center</span>
                <select
                  value={value.helpcenterEnabled}
                  onChange={(e) =>
                    onChange({ ...value, helpcenterEnabled: e.target.value })
                  }
                  className="w-full h-8 rounded-lg border border-slate-800 bg-[#090a0d] px-2.5 text-xs text-white outline-none focus:border-orange-500/50 cursor-pointer"
                >
                  <option value="ANY">Any</option>
                  <option value="true">Enabled</option>
                  <option value="false">Disabled</option>
                </select>
              </label>

              {KNOWLEDGE_LOCALE_UI_ENABLED && (
                <label className="block space-y-1">
                  <span className="text-[11px] text-slate-400">Locale</span>
                  <select
                    value={value.locale}
                    onChange={(e) =>
                      onChange({ ...value, locale: e.target.value })
                    }
                    className="w-full h-8 rounded-lg border border-slate-800 bg-[#090a0d] px-2.5 text-xs text-white outline-none focus:border-orange-500/50 cursor-pointer"
                  >
                    <option value="ANY">Any</option>
                    {KNOWLEDGE_LOCALES.map((loc) => (
                      <option key={loc.value} value={loc.value}>
                        {loc.label}
                      </option>
                    ))}
                  </select>
                </label>
              )}

              <label className="block space-y-1">
                <span className="text-[11px] text-slate-400">
                  Review status
                </span>
                <select
                  value={value.reviewStatus}
                  onChange={(e) =>
                    onChange({ ...value, reviewStatus: e.target.value })
                  }
                  className="w-full h-8 rounded-lg border border-slate-800 bg-[#090a0d] px-2.5 text-xs text-white outline-none focus:border-orange-500/50 cursor-pointer"
                >
                  <option value="ANY">Any</option>
                  <option value="PENDING_REVIEW">Needs review</option>
                  <option value={QUALITY_FLAGGED_FILTER}>
                    Possible low-quality page
                  </option>
                  <option value="APPROVED">Approved</option>
                  <option value="NONE">Not applicable</option>
                </select>
              </label>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
