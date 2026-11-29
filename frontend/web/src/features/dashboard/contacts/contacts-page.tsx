"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button } from "antd";
import { DownloadOutlined, PlusOutlined, UploadOutlined } from "@ant-design/icons";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { toast } from "@/components/ui/toast";
import { contactService, type ContactResponse, type ContactStatus, type ContactType } from "@/services/contact.service";
import { segmentService, type SegmentResponse } from "@/services/segment.service";
import { attributeDefinitionService, type AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import { ContactsNavSidebar } from "@/components/crm/contacts-nav-sidebar";
import { ColumnPicker } from "@/components/crm/column-picker";
import { useColumnPreferences } from "@/hooks/use-column-preferences";
import { PEOPLE_BUILTIN_FILTERS } from "./builtin-filters";
import { CONTACT_BASE_COLUMNS, DEFAULT_CONTACT_VISIBLE_COLUMNS } from "./column-definitions";
import { ContactFilters, type ContactFiltersValue } from "./components/contact-filters";
import { ContactTable } from "./components/contact-table";
import { ContactDetailPanel } from "./components/contact-detail-panel";
import { BulkActionToolbar } from "./components/bulk-action-toolbar";
import { CreateContactModal } from "./components/create-contact-modal";

const PAGE_SIZE = 20;

export function ContactsPage() {

  const activeTenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canImportContacts = can(PERMISSIONS.data.import);
  const canExportContacts = can(PERMISSIONS.data.export);
  const router = useRouter();
  const searchParams = useSearchParams();
  const segmentId = searchParams.get("segmentId");
  const builtinKey = searchParams.get("builtin");
  const contactIdParam = searchParams.get("contactId");
  const qParam = searchParams.get("q") || searchParams.get("search");
  const builtinFilter = PEOPLE_BUILTIN_FILTERS.find((f) => f.key === builtinKey) ?? null;

  const [filters, setFilters] = useState<ContactFiltersValue>({
    search: qParam || "",
    status: qParam ? "ANY" : "ACTIVE",
    type: "ANY",
  });
  const [page, setPage] = useState(0);
  const [contacts, setContacts] = useState<ContactResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [selectedContactId, setSelectedContactId] = useState<string | null>(contactIdParam);

  useEffect(() => {
    if (contactIdParam) {
      setSelectedContactId(contactIdParam);
    }
  }, [contactIdParam]);

  useEffect(() => {
    if (qParam !== null && qParam !== undefined) {
      setFilters((prev) => ({ ...prev, search: qParam, status: "ANY" }));
    }
  }, [qParam]);
  const [activeSegment, setActiveSegment] = useState<SegmentResponse | null>(null);
  const [selectedRowKeys, setSelectedRowKeys] = useState<string[]>([]);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [isExporting, setIsExporting] = useState(false);
  const [attributeDefs, setAttributeDefs] = useState<AttributeDefinitionResponse[]>([]);
  const openContactId = selectedContactId ?? contactIdParam;

  const handleCloseContact = useCallback(() => {
    setSelectedContactId(null);
    if (contactIdParam) {
      const params = new URLSearchParams(searchParams.toString());
      params.delete("contactId");
      const query = params.toString();
      router.replace(query ? `/dashboard/contacts?${query}` : "/dashboard/contacts", { scroll: false });
    }
  }, [contactIdParam, searchParams, router]);
  const { visibleKeys, setVisibleKeys } = useColumnPreferences(
    "contacts.visibleColumns",
    DEFAULT_CONTACT_VISIBLE_COLUMNS
  );

  useEffect(() => {
    attributeDefinitionService
      .listAttributeDefinitions("CONTACT")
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
        if (!cancelled) toast.error("Failed to load segment");
      });
    return () => {
      cancelled = true;
    };
  }, [segmentId]);

  const loadContacts = useCallback(async () => {
    if (!activeTenantId) {
      setContacts([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      if (segmentId) {
        // A segment fully replaces the regular filter bar - use the rule
        // engine's preview/results API directly, don't re-filter on the client.
        const result = await segmentService.getResults<ContactResponse>(segmentId, { page, size: PAGE_SIZE });
        setContacts(result.content);
        setTotalElements(result.totalElements);
      } else if (builtinFilter) {
        if (builtinFilter.kind === "type") {
          const result = await contactService.listContacts({
            tenantId: activeTenantId,
            type: builtinFilter.value,
            page,
            size: PAGE_SIZE,
          });
          setContacts(result.content);
          setTotalElements(result.totalElements);
        } else if (builtinFilter.kind === "rule") {
          const result = await segmentService.previewRule<ContactResponse>(
            { entityType: "CONTACT", rule: builtinFilter.rule },
            { page, size: PAGE_SIZE }
          );
          setContacts(result.content);
          setTotalElements(result.totalElements);
        } else {
          const result = await contactService.listContacts({ tenantId: activeTenantId, page, size: PAGE_SIZE });
          setContacts(result.content);
          setTotalElements(result.totalElements);
        }
      } else {
        const result = await contactService.listContacts({
          tenantId: activeTenantId,
          status: filters.status !== "ANY" ? (filters.status as ContactStatus) : undefined,
          type: filters.type !== "ANY" ? (filters.type as ContactType) : undefined,
          q: filters.search.trim() || undefined,
          page,
          size: PAGE_SIZE,
        });
        // "Any" means show exactly what the backend returns, no extra client-side
        // filtering - the page defaults to "Active" (not "Any") on load so MERGED
        // contacts are naturally hidden without misrepresenting what "Any" means.
        setContacts(result.content);
        setTotalElements(result.totalElements);
      }
    } catch (err) {
      console.error("Failed to load contacts", err);
      toast.error("Failed to load contacts");
      setContacts([]);
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, filters.status, filters.type, filters.search, page, segmentId, builtinFilter]);

  useEffect(() => {
    loadContacts();
  }, [loadContacts]);

  useEffect(() => {
    setPage(0);
    setSelectedRowKeys([]);
  }, [filters.status, filters.type, filters.search, segmentId, builtinKey]);

  const handleExport = async () => {
    try {
      setIsExporting(true);
      const blob = await contactService.exportContacts({
        status: !segmentId && !builtinFilter && filters.status !== "ANY" ? (filters.status as ContactStatus) : undefined,
        type: !segmentId && !builtinFilter && filters.type !== "ANY" ? (filters.type as ContactType) : undefined,
        q: !segmentId && !builtinFilter ? filters.search.trim() || undefined : undefined,
        segmentId: segmentId || undefined,
      });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "contacts-export.csv";
      link.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      console.error("Failed to export contacts", err);
      toast.error("Failed to export contacts");
    } finally {
      setIsExporting(false);
    }
  };

  const showBasicFilters = !segmentId;
  const columnOptions = [...CONTACT_BASE_COLUMNS, ...attributeDefs.map((a) => ({ key: a.key, label: a.label }))];

  return (
    <div className="flex h-full overflow-hidden bg-[#090a0d]">
      <ContactsNavSidebar />

      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 text-white">
                <path d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87" />
                <circle cx="12" cy="7" r="4" />
                <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
            </span>
            <h1 className="text-lg font-bold tracking-tight text-white">
              {activeSegment ? activeSegment.name : builtinFilter ? builtinFilter.label : "All contacts"}
            </h1>
          </div>
          <div className="flex items-center gap-2">
            {canImportContacts && (
              <>
                <button
                  type="button"
                  onClick={() => setShowCreateModal(true)}
                  className="flex cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500"
                >
                  <PlusOutlined className="text-xs" />
                  <span>New contact</span>
                </button>
                <button
                  type="button"
                  onClick={() => router.push("/dashboard/contacts/import")}
                  className="flex cursor-pointer items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white"
                >
                  <UploadOutlined className="text-xs" />
                  <span>Import</span>
                </button>
              </>
            )}
            {canExportContacts && (
              <button
                type="button"
                disabled={isExporting}
                onClick={handleExport}
                className="flex cursor-pointer items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white disabled:cursor-not-allowed disabled:opacity-50"
              >
                <DownloadOutlined className="text-xs" />
                <span>{isExporting ? "Exporting..." : "Export"}</span>
              </button>
            )}
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-6">
          <div className="mb-4 flex items-center justify-between">
            <span className="text-sm font-bold text-white">
              {totalElements} contact{totalElements !== 1 ? "s" : ""}
            </span>
            <ColumnPicker options={columnOptions} visibleKeys={visibleKeys} onChange={setVisibleKeys} />
          </div>

          {showBasicFilters && (
            <div className="mb-4">
              <ContactFilters value={filters} onChange={setFilters} />
            </div>
          )}

          <BulkActionToolbar
            selectedIds={selectedRowKeys}
            segmentId={segmentId}
            segmentTotal={segmentId ? totalElements : undefined}
            allPageRowsSelected={
              contacts.length > 0 && contacts.every((c) => selectedRowKeys.includes(c.id))
            }
            onDone={loadContacts}
            onClearSelection={() => setSelectedRowKeys([])}
          />

          <ContactTable
            contacts={contacts}
            isLoading={isLoading}
            onSelectContact={setSelectedContactId}
            page={page}
            pageSize={PAGE_SIZE}
            totalElements={totalElements}
            onPageChange={setPage}
            selectedRowKeys={selectedRowKeys}
            onSelectionChange={setSelectedRowKeys}
            visibleKeys={visibleKeys}
            attributeColumns={attributeDefs}
          />
        </div>
      </div>

      {showCreateModal && (
        <CreateContactModal onClose={() => setShowCreateModal(false)} onCreated={loadContacts} />
      )}

      {openContactId && (
        <ContactDetailPanel
          contactId={openContactId}
          onClose={handleCloseContact}
          onChanged={loadContacts}
          onSwitchContact={setSelectedContactId}
        />
      )}
    </div>
  );
}
