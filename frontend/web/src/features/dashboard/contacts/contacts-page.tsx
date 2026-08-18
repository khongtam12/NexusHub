"use client";

import { useCallback, useEffect, useState } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { contactService, type ContactResponse, type ContactStatus, type ContactType } from "@/services/contact.service";
import { ContactFilters, type ContactFiltersValue } from "./components/contact-filters";
import { ContactTable } from "./components/contact-table";
import { ContactDetailPanel } from "./components/contact-detail-panel";

const PAGE_SIZE = 20;

export function ContactsPage() {
  const lastActiveTenantId = useAuthStore((state) => state.user?.lastActiveTenantId);
  const [activeTenantId, setActiveTenantId] = useState<string>(() => {
    if (typeof window !== "undefined") {
      return localStorage.getItem("activeWorkspaceId") || lastActiveTenantId || "";
    }
    return lastActiveTenantId || "";
  });

  useEffect(() => {
    const syncWorkspace = () => {
      const storedId = localStorage.getItem("activeWorkspaceId") || useAuthStore.getState().user?.lastActiveTenantId;
      if (storedId) {
        setActiveTenantId(storedId);
      }
    };
    syncWorkspace();
    window.addEventListener("workspace-changed", syncWorkspace);
    window.addEventListener("storage", syncWorkspace);
    return () => {
      window.removeEventListener("workspace-changed", syncWorkspace);
      window.removeEventListener("storage", syncWorkspace);
    };
  }, [lastActiveTenantId]);

  const [filters, setFilters] = useState<ContactFiltersValue>({ search: "", status: "ACTIVE", type: "ANY" });
  const [page, setPage] = useState(0);
  const [contacts, setContacts] = useState<ContactResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [selectedContactId, setSelectedContactId] = useState<string | null>(null);

  const loadContacts = useCallback(async () => {
    if (!activeTenantId) {
      setContacts([]);
      setIsLoading(false);
      return;
    }
    try {
      setIsLoading(true);
      const result = await contactService.listContacts({
        tenantId: activeTenantId,
        status: filters.status !== "ANY" ? (filters.status as ContactStatus) : undefined,
        type: filters.type !== "ANY" ? (filters.type as ContactType) : undefined,
        q: filters.search.trim() || undefined,
        page,
        size: PAGE_SIZE,
      });
      // "Any" nghĩa là hiện đúng những gì backend trả về, không lọc thêm gì ở client —
      // mặc định lúc vào trang là "Active" (không phải "Any") để tự nhiên ẩn bớt contact
      // đã MERGED mà không cần nói dối ý nghĩa của filter "Any".
      setContacts(result.content);
      setTotalElements(result.totalElements);
      setTotalPages(result.totalPages);
    } catch (err) {
      console.error("Failed to load contacts", err);
      toast.error("Không tải được danh sách contact");
      setContacts([]);
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, filters.status, filters.type, filters.search, page]);

  useEffect(() => {
    loadContacts();
  }, [loadContacts]);

  useEffect(() => {
    setPage(0);
  }, [filters.status, filters.type, filters.search]);

  return (
    <div className="flex h-full overflow-hidden bg-[#090a0d]">
      <div className="w-56 shrink-0 overflow-y-auto border-r border-white/5 bg-[#0c0d11] p-4">
        <div className="mb-3 flex items-center gap-2 px-1 text-xs font-bold uppercase tracking-wider text-slate-500">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
            <path strokeLinecap="round" strokeLinejoin="round" d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z" />
          </svg>
          People
        </div>
        <nav className="space-y-1">
          <div className="flex w-full items-center justify-between rounded-lg bg-orange-500/10 px-3 py-2 text-sm font-medium text-orange-300">
            All contacts
          </div>
        </nav>
      </div>

      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500/10 text-indigo-400">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4.5 w-4.5">
                <path d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87" />
                <circle cx="12" cy="7" r="4" />
                <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
            </span>
            <h1 className="text-lg font-bold tracking-tight text-white">All contacts</h1>
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-6">
          <div className="mb-4 flex items-center justify-between">
            <span className="text-sm font-bold text-white">
              {totalElements} contact{totalElements !== 1 ? "s" : ""}
            </span>
          </div>

          <div className="mb-4">
            <ContactFilters value={filters} onChange={setFilters} />
          </div>

          <ContactTable
            contacts={contacts}
            isLoading={isLoading}
            onSelectContact={setSelectedContactId}
            page={page}
            totalPages={totalPages}
            totalElements={totalElements}
            onPageChange={setPage}
          />
        </div>
      </div>

      {selectedContactId && (
        <ContactDetailPanel
          contactId={selectedContactId}
          onClose={() => setSelectedContactId(null)}
          onChanged={loadContacts}
          onSwitchContact={setSelectedContactId}
        />
      )}
    </div>
  );
}
