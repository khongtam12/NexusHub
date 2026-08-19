"use client";

import { useEffect, useState } from "react";

export interface CompanyFiltersValue {
  search: string;
}

interface CompanyFiltersProps {
  value: CompanyFiltersValue;
  onChange: (next: CompanyFiltersValue) => void;
}

export function CompanyFilters({ value, onChange }: CompanyFiltersProps) {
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
    <div className="relative w-80">
      <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
        <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
        </svg>
      </span>
      <input
        type="text"
        placeholder="Search companies"
        value={searchInput}
        onChange={(e) => setSearchInput(e.target.value)}
        className="h-9 w-full rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
      />
    </div>
  );
}
