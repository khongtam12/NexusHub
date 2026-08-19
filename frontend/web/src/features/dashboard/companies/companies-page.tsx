"use client";

import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Button } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { toast } from "@/components/ui/toast";
import { companyService, type CompanyResponse } from "@/services/company.service";
import { segmentService, type SegmentResponse } from "@/services/segment.service";
import { attributeDefinitionService, type AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import { ContactsNavSidebar } from "@/components/crm/contacts-nav-sidebar";
import { ColumnPicker } from "@/components/crm/column-picker";
import { useColumnPreferences } from "@/hooks/use-column-preferences";
import { COMPANY_BUILTIN_FILTERS } from "../contacts/builtin-filters";
import { COMPANY_BASE_COLUMNS, DEFAULT_COMPANY_VISIBLE_COLUMNS } from "../contacts/column-definitions";
import { CompanyFilters, type CompanyFiltersValue } from "./components/company-filters";
import { CompanyTable } from "./components/company-table";
import { CompanyDetailPanel } from "./components/company-detail-panel";
import { CompanyFormModal, type CompanyFormValues } from "./components/company-form-modal";

const PAGE_SIZE = 20;

export function CompaniesPage() {
  const activeTenantId = useActiveWorkspace();
  const searchParams = useSearchParams();
  const segmentId = searchParams.get("segmentId");
  const builtinKey = searchParams.get("builtin");
  const builtinFilter = COMPANY_BUILTIN_FILTERS.find((f) => f.key === builtinKey) ?? null;

  const [filters, setFilters] = useState<CompanyFiltersValue>({ search: "" });
  const [page, setPage] = useState(0);
  const [companies, setCompanies] = useState<CompanyResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [selectedCompanyId, setSelectedCompanyId] = useState<string | null>(null);
  const [activeSegment, setActiveSegment] = useState<SegmentResponse | null>(null);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [isCreating, setIsCreating] = useState(false);
  const [attributeDefs, setAttributeDefs] = useState<AttributeDefinitionResponse[]>([]);
  const { visibleKeys, setVisibleKeys } = useColumnPreferences(
    "companies.visibleColumns",
    DEFAULT_COMPANY_VISIBLE_COLUMNS
  );

  useEffect(() => {
    attributeDefinitionService
      .listAttributeDefinitions("COMPANY")
      .then(setAttributeDefs)
      .catch((err) => console.error("Failed to load attribute definitions", err));
  }, []);

  useEffect(() => {
    if (!segmentId) {
      setActiveSegment(null);
      return;
    }
    let cancelled = false;
    segmentService
      .getSegmentById(segmentId)
      .then((data) => {
        if (!cancelled) setActiveSegment(data);
      })
      .catch((err) => {
        console.error("Failed to load segment", err);
        if (!cancelled) toast.error("Không tải được segment");
      });
    return () => {
      cancelled = true;
    };
  }, [segmentId]);

  const loadCompanies = useCallback(async () => {
    if (!activeTenantId) {
      setCompanies([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      if (segmentId) {
        const result = await segmentService.getResults<CompanyResponse>(segmentId, { page, size: PAGE_SIZE });
        setCompanies(result.content);
        setTotalElements(result.totalElements);
      } else if (builtinFilter && builtinFilter.kind === "rule") {
        const result = await segmentService.previewRule<CompanyResponse>(
          { entityType: "COMPANY", rule: builtinFilter.rule },
          { page, size: PAGE_SIZE }
        );
        setCompanies(result.content);
        setTotalElements(result.totalElements);
      } else {
        const result = await companyService.listCompanies({
          q: filters.search.trim() || undefined,
          page,
          size: PAGE_SIZE,
        });
        setCompanies(result.content);
        setTotalElements(result.totalElements);
      }
    } catch (err) {
      console.error("Failed to load companies", err);
      toast.error("Không tải được danh sách company");
      setCompanies([]);
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, filters.search, page, segmentId, builtinFilter]);

  useEffect(() => {
    loadCompanies();
  }, [loadCompanies]);

  useEffect(() => {
    setPage(0);
  }, [filters.search, segmentId, builtinKey]);

  const handleCreate = async (values: CompanyFormValues) => {
    try {
      setIsCreating(true);
      await companyService.createCompany(values);
      toast.success("Đã tạo company");
      setShowCreateModal(false);
      loadCompanies();
    } catch (err) {
      console.error("Failed to create company", err);
      toast.error("Không tạo được company");
    } finally {
      setIsCreating(false);
    }
  };

  const showBasicFilters = !segmentId;
  const columnOptions = [...COMPANY_BASE_COLUMNS, ...attributeDefs.map((a) => ({ key: a.key, label: a.label }))];

  return (
    <div className="flex h-full overflow-hidden bg-[#090a0d]">
      <ContactsNavSidebar />

      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500/10 text-indigo-400">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4.5 w-4.5">
                <path d="M3 21h18M5 21V7l7-4 7 4v14M9 9h1m-1 4h1m4-4h1m-1 4h1m-5 8v-4h4v4" />
              </svg>
            </span>
            <h1 className="text-lg font-bold tracking-tight text-white">
              {activeSegment ? activeSegment.name : builtinFilter ? builtinFilter.label : "All companies"}
            </h1>
          </div>
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setShowCreateModal(true)}>
            New company
          </Button>
        </div>

        <div className="flex-1 overflow-y-auto p-6">
          <div className="mb-4 flex items-center justify-between">
            <span className="text-sm font-bold text-white">
              {totalElements} compan{totalElements !== 1 ? "ies" : "y"}
            </span>
            <ColumnPicker options={columnOptions} visibleKeys={visibleKeys} onChange={setVisibleKeys} />
          </div>

          {showBasicFilters && (
            <div className="mb-4">
              <CompanyFilters value={filters} onChange={setFilters} />
            </div>
          )}

          <CompanyTable
            companies={companies}
            isLoading={isLoading}
            onSelectCompany={setSelectedCompanyId}
            page={page}
            pageSize={PAGE_SIZE}
            totalElements={totalElements}
            onPageChange={setPage}
            visibleKeys={visibleKeys}
            attributeColumns={attributeDefs}
          />
        </div>
      </div>

      {showCreateModal && (
        <CompanyFormModal isSubmitting={isCreating} onSubmit={handleCreate} onClose={() => setShowCreateModal(false)} />
      )}

      {selectedCompanyId && (
        <CompanyDetailPanel
          companyId={selectedCompanyId}
          onClose={() => setSelectedCompanyId(null)}
          onChanged={loadCompanies}
        />
      )}
    </div>
  );
}
