"use client";

import { useEffect, useRef, useState } from "react";
import { Select, Tag } from "antd";
import { tagService, type TagResponse } from "@/services/tag.service";
import type { ContactType } from "@/services/contact.service";
import type { ContactFilterBarValue } from "../contact-list-params";

interface DropdownOption {
  value: string;
  label: string;
}

function FilterDropdown({
  label,
  value,
  options,
  onChange,
  disabled = false,
  title,
}: {
  label: string;
  value: string;
  options: DropdownOption[];
  onChange: (val: string) => void;
  disabled?: boolean;
  title?: string;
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
        disabled={disabled}
        title={title}
        onClick={() => setOpen((o) => !o)}
        className={`flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition disabled:cursor-not-allowed disabled:opacity-60 ${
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

      {open && !disabled && (
        <div className="absolute left-0 top-full z-50 mt-1.5 max-h-72 min-w-[160px] overflow-y-auto rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl backdrop-blur-xl">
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

export type ContactFiltersValue = ContactFilterBarValue;

interface ContactFiltersProps {
  value: ContactFiltersValue;
  onChange: (next: ContactFiltersValue) => void;
  /** Set by a "type" sidebar filter: the Type dropdown shows it and cannot change. */
  lockedType?: ContactType;
}

const TYPE_LABELS: Record<ContactType, string> = { GUEST: "Guest", IDENTIFIED: "Identified" };

export function ContactFilters({ value, onChange, lockedType }: ContactFiltersProps) {
  const [searchInput, setSearchInput] = useState(value.search);
  const [isSearchFocused, setIsSearchFocused] = useState(false);
  const [tags, setTags] = useState<TagResponse[] | null>(null);

  useEffect(() => {
    let cancelled = false;
    tagService
      .listTags("CONTACT")
      .then((list) => {
        if (!cancelled) setTags(list);
      })
      .catch((err) => console.error("Failed to load contact tags", err));
    return () => {
      cancelled = true;
    };
  }, []);

  // Tags picked earlier (or from a ?tagId= link) may have been deleted since.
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
          placeholder="Search contacts"
          value={searchInput}
          onChange={(e) => setSearchInput(e.target.value)}
          onFocus={() => setIsSearchFocused(true)}
          onBlur={() => setIsSearchFocused(false)}
          className="h-9 w-80 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
        />

        {isSearchFocused && (
          <div className="absolute left-0 top-full z-50 mt-1.5 rounded-xl border border-white/10 bg-[#12131a] px-3 py-2 text-xs text-slate-400 shadow-2xl backdrop-blur-xl">
            Search by name, email or phone number
          </div>
        )}
      </div>

      <FilterDropdown
        label="Status"
        value={value.status}
        onChange={(status) => onChange({ ...value, status })}
        options={[
          { value: "ANY", label: "Any" },
          { value: "ACTIVE", label: "Active" },
          { value: "ARCHIVED", label: "Archived" },
          { value: "MERGED", label: "Merged" },
          { value: "BLOCKED", label: "Blocked" },
        ]}
      />

      <FilterDropdown
        label="Type"
        value={lockedType ?? value.type}
        onChange={(type) => onChange({ ...value, type })}
        disabled={lockedType !== undefined}
        title={lockedType ? `This view only shows ${TYPE_LABELS[lockedType]} contacts` : undefined}
        options={[
          { value: "ANY", label: "Any" },
          { value: "GUEST", label: TYPE_LABELS.GUEST },
          { value: "IDENTIFIED", label: TYPE_LABELS.IDENTIFIED },
        ]}
      />

      {/* Several tags match contacts carrying any of them. */}
      <Select
        mode="multiple"
        allowClear
        showSearch
        optionFilterProp="label"
        maxTagCount="responsive"
        placeholder={tags !== null && tags.length === 0 ? "No contact tags yet" : "Tag is any"}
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
        // Fills the rest of the filter row; wraps to its own line on narrow screens.
        style={{ flex: "1 1 260px", minWidth: 260, maxWidth: 640 }}
      />
    </div>
  );
}
