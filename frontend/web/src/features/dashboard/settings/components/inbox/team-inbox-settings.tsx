"use client";

import React, { useState, useEffect, useCallback, useRef } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { conversationService, TeamInboxDetail } from "@/services/conversation.service";
import { TeamInboxList } from "./team-inbox-list";
import { TeamInboxFormView } from "./team-inbox-form-view";
import { DeactivateInboxModal } from "./deactivate-inbox-modal";
import { PlusOutlined, CheckCircleOutlined } from "@ant-design/icons";

const PAGE_SIZE = 6;
const SEARCH_DEBOUNCE_MS = 400;

export function TeamInboxSettings() {
  const user = useAuthStore((state) => state.user);
  const tenantId =
    user?.lastActiveTenantId ||
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");

  // View Mode: 'LIST' | 'CREATE' | 'EDIT'
  const [viewMode, setViewMode] = useState<"LIST" | "CREATE" | "EDIT">("LIST");
  const [editingInbox, setEditingInbox] = useState<TeamInboxDetail | null>(null);

  // Inboxes Data & Pagination State
  const [inboxes, setInboxes] = useState<TeamInboxDetail[]>([]);
  const [totalItems, setTotalItems] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [currentPage, setCurrentPage] = useState(0);
  const [isLoading, setIsLoading] = useState(true);

  // Status Filter: "ACTIVE" | "ARCHIVED" | "ALL"
  const [statusFilter, setStatusFilter] = useState<"ACTIVE" | "ARCHIVED" | "ALL">("ACTIVE");

  // Deactivate Modal Target
  const [deactivatingInbox, setDeactivatingInbox] = useState<TeamInboxDetail | null>(null);

  // Search State with Backend Debounce
  const [searchQuery, setSearchQuery] = useState("");
  const debounceTimerRef = useRef<NodeJS.Timeout | null>(null);

  // Toast State
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 3500);
  };

  // Fetch inboxes with Backend Pagination, Search, and Status Filter
  const loadInboxes = useCallback(
    async (page = 0, query = "", status: "ACTIVE" | "ARCHIVED" | "ALL" = statusFilter) => {
      if (!tenantId) {
        setInboxes([]);
        setTotalItems(0);
        setTotalPages(0);
        setIsLoading(false);
        return;
      }

      try {
        setIsLoading(true);
        const res = await conversationService.getDetailedInboxesByTenantPaged(tenantId, {
          query: query.trim(),
          status: status,
          page: page,
          size: PAGE_SIZE,
        });

        const items = res.items || [];
        const filteredItems =
          status === "ACTIVE"
            ? items.filter((i) => !Boolean(i.isArchived || i.archived))
            : status === "ARCHIVED"
            ? items.filter((i) => Boolean(i.isArchived || i.archived))
            : items;

        setInboxes(filteredItems);
        setTotalItems(res.totalItems !== undefined && res.totalItems > 0 ? res.totalItems : filteredItems.length);
        setTotalPages(res.totalPages || (filteredItems.length > 0 ? 1 : 0));
        setCurrentPage(res.page || 0);
      } catch (err) {
        console.error("Failed to load detailed team inboxes paged:", err);
        try {
          const fallbackData = await conversationService.getDetailedInboxesByTenant(tenantId);
          const filteredFallback =
            status === "ACTIVE"
              ? (fallbackData || []).filter((i) => !Boolean(i.isArchived || i.archived))
              : status === "ARCHIVED"
              ? (fallbackData || []).filter((i) => Boolean(i.isArchived || i.archived))
              : fallbackData || [];
          setInboxes(filteredFallback);
          setTotalItems(filteredFallback.length);
          setTotalPages(filteredFallback.length > 0 ? 1 : 0);
          setCurrentPage(0);
        } catch {
          showToast("Failed to load team inboxes list.");
        }
      } finally {
        setIsLoading(false);
      }
    },
    [tenantId, statusFilter]
  );

  // Initial load or when statusFilter changes
  useEffect(() => {
    loadInboxes(0, searchQuery, statusFilter);
  }, [loadInboxes, statusFilter]);

  // Handle Search input change with debounce
  const handleSearchChange = (val: string) => {
    setSearchQuery(val);
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    debounceTimerRef.current = setTimeout(() => {
      loadInboxes(0, val, statusFilter);
    }, SEARCH_DEBOUNCE_MS);
  };

  // Handle Page Change
  const handlePageChange = (page: number) => {
    loadInboxes(page, searchQuery, statusFilter);
  };

  // Handle Status Filter Change
  const handleStatusFilterChange = (status: "ACTIVE" | "ARCHIVED" | "ALL") => {
    setStatusFilter(status);
  };

  // Handle Reactivate Inbox directly
  const handleReactivateInbox = async (inbox: TeamInboxDetail) => {
    try {
      await conversationService.toggleInboxStatus(inbox.id, { isArchived: false });
      showToast(`Hòm thư "${inbox.name}" đã được kích hoạt lại.`);
      loadInboxes(currentPage, searchQuery, statusFilter);
    } catch (err: any) {
      console.error("Failed to reactivate inbox:", err);
      showToast(err.response?.data?.message || "Không thể kích hoạt lại hòm thư.");
    }
  };

  const handleDeactivateSuccess = () => {
    showToast("Đã vô hiệu hóa hòm thư thành công.");
    loadInboxes(currentPage, searchQuery, statusFilter);
  };

  const handleStartCreate = () => {
    setEditingInbox(null);
    setViewMode("CREATE");
  };

  const handleStartEdit = (inbox: TeamInboxDetail) => {
    setEditingInbox(inbox);
    setViewMode("EDIT");
  };

  const handleFormSuccess = (message: string) => {
    showToast(message);
    setEditingInbox(null);
    setViewMode("LIST");
    loadInboxes(0, "");
  };

  const handleBackToList = () => {
    setEditingInbox(null);
    setViewMode("LIST");
  };

  return (
    <div className="w-full flex-1 bg-[#161820] text-slate-100 p-6 md:p-8 space-y-6 max-w-[1400px] mx-auto pb-28 select-none font-sans">
      {/* Toast Notification */}
      {toastMessage && (
        <div className="fixed top-6 right-6 z-50 flex items-center gap-2.5 rounded-xl border border-emerald-500/30 bg-[#121c17] px-4 py-3 text-xs font-semibold text-emerald-300 shadow-2xl animate-fade-in">
          <CheckCircleOutlined className="text-emerald-400 text-sm" />
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Top Header Bar with Breadcrumb Navigation */}
      <div className="flex items-center justify-between border-b border-white/5 pb-4">
        {/* Breadcrumb Section: Tinh gọn, đồng bộ */}
        <div className="flex items-center gap-2 text-sm">
          {viewMode === "LIST" ? (
            <h1 className="text-base font-semibold text-white tracking-tight">Team inboxes</h1>
          ) : (
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={handleBackToList}
                className="text-slate-400 hover:text-white transition font-medium"
              >
                Team inboxes
              </button>
              <span className="text-slate-600 font-normal">›</span>
              <span className="font-semibold text-white">
                {viewMode === "CREATE" ? "New team inbox" : `Edit ${editingInbox?.name || "inbox"}`}
              </span>
            </div>
          )}
        </div>

        {/* Action Controls */}
        <div className="flex items-center gap-2">
          {viewMode === "LIST" ? (
            <>
              <button
                type="button"
                className="flex items-center rounded-lg border border-white/10 bg-[#22252e] px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/5 transition"
              >
                Learn
              </button>

              <button
                type="button"
                onClick={handleStartCreate}
                className="flex items-center gap-1.5 rounded-full bg-white px-4 py-1.5 text-xs font-semibold text-slate-900 hover:bg-slate-200 transition shadow"
              >
                <PlusOutlined className="text-xs" />
                New team inbox
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={handleBackToList}
              className="flex items-center rounded-lg border border-white/10 bg-white/5 px-3.5 py-1.5 text-xs font-medium text-slate-300 hover:border-white/20 hover:text-white transition"
            >
              Back to inboxes
            </button>
          )}
        </div>
      </div>

      {/* Main Content Render */}
      {viewMode === "LIST" ? (
        <TeamInboxList
          inboxes={inboxes}
          totalItems={totalItems}
          totalPages={totalPages}
          currentPage={currentPage}
          pageSize={PAGE_SIZE}
          searchQuery={searchQuery}
          onSearchChange={handleSearchChange}
          onPageChange={handlePageChange}
          statusFilter={statusFilter}
          onStatusFilterChange={handleStatusFilterChange}
          isLoading={isLoading}
          onCreateNew={handleStartCreate}
          onEditInbox={handleStartEdit}
          onDeactivateInbox={(inbox) => setDeactivatingInbox(inbox)}
          onReactivateInbox={handleReactivateInbox}
        />
      ) : (
        <TeamInboxFormView
          key={viewMode === "EDIT" ? `edit-${editingInbox?.id}` : "create"}
          mode={viewMode}
          initialInbox={editingInbox}
          onBack={handleBackToList}
          onSuccess={handleFormSuccess}
        />
      )}

      {/* Deactivate Inbox Confirmation & Transfer Modal */}
      <DeactivateInboxModal
        isOpen={deactivatingInbox !== null}
        inbox={deactivatingInbox}
        onClose={() => setDeactivatingInbox(null)}
        onSuccess={handleDeactivateSuccess}
      />
    </div>
  );
}
