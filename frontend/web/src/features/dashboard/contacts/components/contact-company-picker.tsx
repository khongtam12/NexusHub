"use client";

import { useEffect, useState } from "react";
import { Select, Spin } from "antd";
import { companyService, type CompanyResponse } from "@/services/company.service";

interface CompanyValue {
  id: string;
  name: string;
}

interface ContactCompanyPickerProps {
  value: CompanyValue | null;
  onChange: (companyId: string | null, companyName?: string) => void;
  disabled?: boolean;
}

export function ContactCompanyPicker({ value, onChange, disabled }: ContactCompanyPickerProps) {
  const [options, setOptions] = useState<CompanyResponse[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [search, setSearch] = useState("");

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    companyService
      .listCompanies({ q: search || undefined, size: 20 })
      .then((page) => {
        if (!cancelled) setOptions(page.content);
      })
      .catch((err) => console.error("Failed to search companies", err))
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [search]);

  return (
    <Select
      labelInValue
      showSearch
      allowClear
      size="small"
      placeholder="No company linked"
      className="w-full"
      value={value ? { value: value.id, label: value.name } : undefined}
      disabled={disabled}
      filterOption={false}
      loading={isLoading}
      notFoundContent={isLoading ? <Spin size="small" /> : "No results found"}
      onSearch={setSearch}
      onChange={(selected) => onChange(selected ? String(selected.value) : null, selected ? String(selected.label) : undefined)}
      options={options.map((company) => ({ value: company.id, label: company.name }))}
    />
  );
}
